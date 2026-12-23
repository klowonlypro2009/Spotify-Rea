package dev.spotifyrea.core.playback

/**
 * Deterministic orchestration state used by the service-owned two-player crossfade coordinator.
 *
 * The machine emits commands but never touches Android, Media3, a clock, or a Player.
 * A service-owned coordinator is responsible for executing commands on the players'
 * application looper and feeding position/readiness/pause events back into this machine.
 */
class CrossfadeTransitionMachine {

    enum class Phase {
        IDLE,
        PREPARING,
        READY,
        SEEKING,
        FADING,
        PAUSED,
        COMPLETED
    }

    data class Snapshot(
        val phase: Phase,
        val transitionId: Long?,
        val currentMediaId: String?,
        val nextMediaId: String?,
        val progress: Float
    )

    sealed interface Command {
        data class PrepareIncoming(
            val transitionId: Long,
            val mediaId: String,
            val queueIndex: Int
        ) : Command

        data class SeekIncoming(
            val transitionId: Long,
            val seekRequestId: Long,
            val positionMs: Long
        ) : Command

        /**
         * Holds the outgoing ExoPlayer at its current media-item boundary while the incoming
         * source overlaps it, preventing the outgoing playlist from auto-advancing underneath
         * the logical handoff.
         */
        data class SetOutgoingPauseAtEnd(
            val transitionId: Long,
            val enabled: Boolean
        ) : Command

        data class StartIncoming(val transitionId: Long) : Command

        data class SetGains(
            val transitionId: Long,
            val outgoing: Float,
            val incoming: Float,
            val progress: Float
        ) : Command

        data class PromoteIncoming(
            val transitionId: Long,
            val mediaId: String,
            val queueIndex: Int
        ) : Command

        data class ReleaseOutgoing(val transitionId: Long) : Command

        data class CancelIncoming(
            val transitionId: Long,
            val mediaId: String
        ) : Command

        data class PauseBoth(val transitionId: Long) : Command

        data class ResumeBoth(val transitionId: Long) : Command
    }

    private data class Plan(
        val transitionId: Long,
        val queueRevision: Long,
        val currentMediaId: String,
        val nextMediaId: String,
        val nextIndex: Int,
        val window: CrossfadePolicy.Window
    )

    private var nextTransitionId = 1L
    private var nextSeekRequestId = 1L
    private var pendingSeekRequestId: Long? = null
    private var pendingSeekAttemptCount = 0
    private var latestActivePositionMs: Long? = null
    private var plan: Plan? = null
    private var phase = Phase.IDLE
    private var progress = 0f

    val snapshot: Snapshot
        get() = Snapshot(
            phase = phase,
            transitionId = plan?.transitionId,
            currentMediaId = plan?.currentMediaId,
            nextMediaId = plan?.nextMediaId,
            progress = progress
        )

    /**
     * Arms one transition and requests preparation of the queue-traversal-selected next item.
     *
     * [queueRevision] must change whenever the queue's identity/order changes. A readiness
     * callback or position update carrying a different revision cannot advance this plan.
     * The caller must supply the active Player's actual next traversal index, not index + 1.
     */
    fun arm(
        request: CrossfadePolicy.Request,
        queueRevision: Long,
        currentMediaId: String,
        nextMediaId: String
    ): List<Command> {
        require(queueRevision >= 0L) { "queueRevision must not be negative" }
        require(currentMediaId.isNotBlank()) { "currentMediaId must not be blank" }
        require(nextMediaId.isNotBlank()) { "nextMediaId must not be blank" }
        require(currentMediaId != nextMediaId) { "current and next media IDs must differ" }

        val cleanup = cancel()
        val window = CrossfadePolicy.window(request) ?: return cleanup

        val id = nextTransitionId
        nextTransitionId = if (nextTransitionId == Long.MAX_VALUE) 1L else nextTransitionId + 1L

        val newPlan = Plan(
            transitionId = id,
            queueRevision = queueRevision,
            currentMediaId = currentMediaId,
            nextMediaId = nextMediaId,
            nextIndex = request.nextIndex,
            window = window
        )
        plan = newPlan
        phase = Phase.PREPARING
        pendingSeekRequestId = null
        pendingSeekAttemptCount = 0
        latestActivePositionMs = null
        progress = 0f

        return cleanup + Command.PrepareIncoming(
            transitionId = id,
            mediaId = nextMediaId,
            queueIndex = request.nextIndex
        )
    }


    /**
     * Arms a transition when the standby player has already been prepared and reached READY.
     *
     * This path is intended for local media whose duration is not present in library metadata:
     * the coordinator mirrors and prepares the actual next item first, reads its measured duration,
     * then builds [CrossfadePolicy.Request] and arms the fade with both durations known.
     *
     * Unlike [arm], this method does not emit [Command.PrepareIncoming]. It requires any prior
     * transition to have been cancelled or completed, so its plan cannot accidentally cancel a
     * newly prepared standby source. Returns the new transition ID, or null when the measured
     * durations/queue boundary are not crossfade-eligible. When null is returned, the coordinator
     * must leave normal playlist playback alone and clear the standby preload.
     *
     * [queueRevision] must match the snapshot used to prepare the standby item and must advance
     * whenever queue membership/order, repeat mode, shuffle mode/order, or next traversal changes.
     */
    fun armPrepared(
        request: CrossfadePolicy.Request,
        queueRevision: Long,
        currentMediaId: String,
        nextMediaId: String
    ): Long? {
        require(queueRevision >= 0L) { "queueRevision must not be negative" }
        require(currentMediaId.isNotBlank()) { "currentMediaId must not be blank" }
        require(nextMediaId.isNotBlank()) { "nextMediaId must not be blank" }
        require(currentMediaId != nextMediaId) { "current and next media IDs must differ" }
        check(phase == Phase.IDLE || phase == Phase.COMPLETED) {
            "Cancel or complete the existing transition before arming a prepared item"
        }

        val window = CrossfadePolicy.window(request)
        if (window == null) {
            plan = null
            phase = Phase.IDLE
            progress = 0f
            return null
        }

        val id = nextTransitionId
        nextTransitionId = if (nextTransitionId == Long.MAX_VALUE) 1L else nextTransitionId + 1L
        plan = Plan(
            transitionId = id,
            queueRevision = queueRevision,
            currentMediaId = currentMediaId,
            nextMediaId = nextMediaId,
            nextIndex = request.nextIndex,
            window = window
        )
        phase = Phase.READY
        pendingSeekRequestId = null
        pendingSeekAttemptCount = 0
        latestActivePositionMs = null
        progress = 0f
        return id
    }

    /** Accepts only a readiness callback for the currently armed next item and queue revision. */
    fun onIncomingPrepared(
        transitionId: Long,
        mediaId: String,
        queueRevision: Long
    ): Boolean {
        val activePlan = plan ?: return false
        if (phase != Phase.PREPARING) return false
        if (transitionId != activePlan.transitionId) return false
        if (mediaId != activePlan.nextMediaId) return false
        if (queueRevision != activePlan.queueRevision) return false

        phase = Phase.READY
        return true
    }

    /**
     * Confirms that the standby player has completed the currently requested seek.
     *
     * The coordinator must call this only after observing the standby player's post-seek
     * position. If the outgoing player advanced while the seek was in flight, the machine
     * requests a newer seek and keeps the incoming player muted. It emits SetGains/StartIncoming
     * only after the actual standby position is within [SEEK_ALIGNMENT_TOLERANCE_MS] of the
     * current overlap offset.
     *
     * Stale callbacks from an old transition/request/media ID are ignored. If the active request
     * reports a changed queue revision or current media ID, the pending transition is cancelled.
     */
    fun onIncomingSeekCompleted(
        transitionId: Long,
        seekRequestId: Long,
        mediaId: String,
        queueRevision: Long,
        currentMediaId: String,
        incomingPositionMs: Long,
        activePositionMs: Long
    ): List<Command> {
        require(incomingPositionMs >= 0L) { "incomingPositionMs must not be negative" }
        require(activePositionMs >= 0L) { "activePositionMs must not be negative" }
        require(currentMediaId.isNotBlank()) { "currentMediaId must not be blank" }

        val activePlan = plan ?: return emptyList()
        if (phase != Phase.SEEKING) return emptyList()
        if (transitionId != activePlan.transitionId ||
            seekRequestId != pendingSeekRequestId ||
            mediaId != activePlan.nextMediaId
        ) return emptyList()
        if (queueRevision != activePlan.queueRevision ||
            currentMediaId != activePlan.currentMediaId
        ) return cancel()

        val lastObservedPosition = latestActivePositionMs
        if (lastObservedPosition != null && activePositionMs < lastObservedPosition) {
            return cancel()
        }
        val observedPosition = activePositionMs
        val startPosition = activePlan.window.startPositionMs
        val endPosition = startPosition + activePlan.window.durationMs
        if (observedPosition < startPosition || observedPosition >= endPosition) {
            return cancel()
        }

        latestActivePositionMs = observedPosition
        val desiredIncomingPositionMs = observedPosition - startPosition
        val seekDriftMs = if (incomingPositionMs >= desiredIncomingPositionMs) {
            incomingPositionMs - desiredIncomingPositionMs
        } else {
            desiredIncomingPositionMs - incomingPositionMs
        }
        if (seekDriftMs > SEEK_ALIGNMENT_TOLERANCE_MS) {
            if (pendingSeekAttemptCount >= MAX_SEEK_ALIGNMENT_ATTEMPTS) return cancel()
            pendingSeekAttemptCount += 1
            val nextSeekId = allocateSeekRequestId()
            pendingSeekRequestId = nextSeekId
            return listOf(
                Command.SeekIncoming(
                    transitionId = activePlan.transitionId,
                    seekRequestId = nextSeekId,
                    positionMs = desiredIncomingPositionMs
                )
            )
        }

        val alignedProgress = (
            (observedPosition - startPosition).toDouble() /
                activePlan.window.durationMs.toDouble()
            ).toFloat().coerceIn(0f, 1f)
        phase = Phase.FADING
        progress = alignedProgress
        pendingSeekRequestId = null
        pendingSeekAttemptCount = 0
        val gains = CrossfadeGainPolicy.at(progress)
        return listOf(
            Command.SetGains(
                transitionId = activePlan.transitionId,
                outgoing = gains.outgoing,
                incoming = gains.incoming,
                progress = progress
            ),
            Command.StartIncoming(activePlan.transitionId)
        )
    }

    /**
     * Advances the transition using the current logical track position.
     *
     * Position events are ignored while paused or while the incoming source is still preparing.
     * A queue revision mismatch, or a backwards seek after fading begins, cancels the preload
     * instead of allowing a stale/unsynchronized source to become audible.
     */
    fun onPosition(
        positionMs: Long,
        queueRevision: Long,
        currentMediaId: String
    ): List<Command> {
        require(positionMs >= 0L) { "positionMs must not be negative" }
        require(currentMediaId.isNotBlank()) { "currentMediaId must not be blank" }
        val activePlan = plan ?: return emptyList()

        if (queueRevision != activePlan.queueRevision ||
            currentMediaId != activePlan.currentMediaId
        ) return cancel()
        if (phase == Phase.PREPARING || phase == Phase.PAUSED ||
            phase == Phase.IDLE || phase == Phase.COMPLETED
        ) return emptyList()

        val startPosition = activePlan.window.startPositionMs
        val endPosition = startPosition + activePlan.window.durationMs

        if (phase == Phase.SEEKING) {
            // During an asynchronous standby seek, keep the outgoing source inside its held
            // overlap window. A backward seek or reaching the boundary invalidates the attempt.
            if (positionMs < startPosition || positionMs >= endPosition) return cancel()
            val previousPosition = latestActivePositionMs
            if (previousPosition != null && positionMs < previousPosition) return cancel()
            latestActivePositionMs = positionMs
            return emptyList()
        }

        if (phase == Phase.FADING && positionMs < startPosition) return cancel()
        if (positionMs < startPosition) return emptyList()
        // A source that becomes ready after the overlap is no longer a crossfade candidate.
        // Let normal playlist playback continue rather than disguising an instant crossfade.
        if (phase == Phase.READY && positionMs >= endPosition) return cancel()

        val calculatedProgress = (
            (positionMs - startPosition).toDouble() /
                activePlan.window.durationMs.toDouble()
            ).toFloat().coerceIn(0f, 1f)

        if (phase == Phase.READY) {
            phase = Phase.SEEKING
            latestActivePositionMs = positionMs
            val seekRequestId = allocateSeekRequestId()
            pendingSeekRequestId = seekRequestId
            pendingSeekAttemptCount = 1
            // Hold the outgoing playlist boundary before the asynchronous standby seek starts.
            // Incoming remains at zero gain until onIncomingSeekCompleted confirms alignment.
            return listOf(
                Command.SetOutgoingPauseAtEnd(activePlan.transitionId, enabled = true),
                Command.SeekIncoming(
                    transitionId = activePlan.transitionId,
                    seekRequestId = seekRequestId,
                    positionMs = (positionMs - startPosition).coerceAtLeast(0L)
                )
            )
        }

        // Progress must not run backwards. A backward timeline jump is treated as a seek.
        if (calculatedProgress + PROGRESS_EPSILON < progress) return cancel()
        if (calculatedProgress >= 1f) return complete(activePlan)
        if (calculatedProgress == progress) return emptyList()

        progress = calculatedProgress
        val gains = CrossfadeGainPolicy.at(progress)
        return listOf(
            Command.SetGains(
                transitionId = activePlan.transitionId,
                outgoing = gains.outgoing,
                incoming = gains.incoming,
                progress = progress
            )
        )
    }

    /**
     * Pauses an active overlap. If the standby seek is still in flight, cancel it instead of
     * allowing an eventual stale seek callback to start audio after the pause.
     */
    fun pause(): List<Command> {
        val activePlan = plan ?: return emptyList()
        if (phase == Phase.SEEKING) return cancel()
        if (phase != Phase.FADING) return emptyList()
        phase = Phase.PAUSED
        return listOf(Command.PauseBoth(activePlan.transitionId))
    }

    /** Resumes at the last accepted gains; it does not restart the overlap from zero. */
    fun resume(): List<Command> {
        val activePlan = plan ?: return emptyList()
        if (phase != Phase.PAUSED) return emptyList()
        phase = Phase.FADING
        val gains = CrossfadeGainPolicy.at(progress)
        return listOf(
            Command.SetGains(
                transitionId = activePlan.transitionId,
                outgoing = gains.outgoing,
                incoming = gains.incoming,
                progress = progress
            ),
            Command.ResumeBoth(activePlan.transitionId)
        )
    }

    /**
     * Cancels any pending/in-flight overlap. Call for manual Next/Previous, seeks, source errors,
     * sleep-timer termination, service teardown, and queue mutations.
     */
    fun cancel(): List<Command> {
        val activePlan = plan
        if (activePlan == null || phase == Phase.COMPLETED || phase == Phase.IDLE) {
            plan = null
            phase = Phase.IDLE
            pendingSeekRequestId = null
            pendingSeekAttemptCount = 0
            latestActivePositionMs = null
            progress = 0f
            return emptyList()
        }

        val commands = mutableListOf<Command>()
        if (phase == Phase.SEEKING || phase == Phase.FADING || phase == Phase.PAUSED) {
            commands += Command.SetGains(
                transitionId = activePlan.transitionId,
                outgoing = 1f,
                incoming = 0f,
                progress = 0f
            )
            commands += Command.SetOutgoingPauseAtEnd(
                activePlan.transitionId,
                enabled = false
            )
        }
        commands += Command.CancelIncoming(
            transitionId = activePlan.transitionId,
            mediaId = activePlan.nextMediaId
        )

        plan = null
        phase = Phase.IDLE
        pendingSeekRequestId = null
        pendingSeekAttemptCount = 0
        latestActivePositionMs = null
        progress = 0f
        return commands
    }

    private fun complete(activePlan: Plan): List<Command> {
        if (plan?.transitionId != activePlan.transitionId) return emptyList()
        phase = Phase.COMPLETED
        pendingSeekRequestId = null
        pendingSeekAttemptCount = 0
        latestActivePositionMs = null
        progress = 1f
        return listOf(
            Command.SetGains(
                transitionId = activePlan.transitionId,
                outgoing = 0f,
                incoming = 1f,
                progress = 1f
            ),
            Command.PromoteIncoming(
                transitionId = activePlan.transitionId,
                mediaId = activePlan.nextMediaId,
                queueIndex = activePlan.nextIndex
            ),
            Command.ReleaseOutgoing(activePlan.transitionId)
        )
    }

    private fun allocateSeekRequestId(): Long {
        val id = nextSeekRequestId
        nextSeekRequestId = if (nextSeekRequestId == Long.MAX_VALUE) 1L else nextSeekRequestId + 1L
        return id
    }

    private companion object {
        const val PROGRESS_EPSILON = 0.000001f
        const val SEEK_ALIGNMENT_TOLERANCE_MS = 100L
        const val MAX_SEEK_ALIGNMENT_ATTEMPTS = 3
    }
}
