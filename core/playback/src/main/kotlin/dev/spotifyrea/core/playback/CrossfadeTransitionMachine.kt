package dev.spotifyrea.core.playback

/**
 * Deterministic orchestration state for a future two-player crossfade coordinator.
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
        if (phase == Phase.FADING && positionMs < startPosition) return cancel()
        if (positionMs < startPosition) return emptyList()
        // A source that becomes ready after the overlap is no longer a crossfade candidate.
        // Let normal playlist playback continue rather than disguising an instant switch.
        if (phase == Phase.READY && positionMs >= endPosition) return cancel()

        val calculatedProgress = (
            (positionMs - startPosition).toDouble() /
                activePlan.window.durationMs.toDouble()
            ).toFloat().coerceIn(0f, 1f)

        if (phase == Phase.READY) {
            phase = Phase.FADING
            progress = calculatedProgress
            val gains = CrossfadeGainPolicy.at(progress)
            val elapsedOverlapMs = (positionMs - startPosition).coerceAtLeast(0L)
            val commands = mutableListOf<Command>(
                Command.SeekIncoming(activePlan.transitionId, elapsedOverlapMs),
                Command.SetOutgoingPauseAtEnd(activePlan.transitionId, enabled = true),
                Command.SetGains(
                    transitionId = activePlan.transitionId,
                    outgoing = gains.outgoing,
                    incoming = gains.incoming,
                    progress = progress
                ),
                Command.StartIncoming(activePlan.transitionId)
            )
            if (progress >= 1f) commands += complete(activePlan)
            return commands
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

    /** Pauses both sources only during an active overlap. */
    fun pause(): List<Command> {
        val activePlan = plan ?: return emptyList()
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
            progress = 0f
            return emptyList()
        }

        val commands = mutableListOf<Command>()
        if (phase == Phase.FADING || phase == Phase.PAUSED) {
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
        progress = 0f
        return commands
    }

    private fun complete(activePlan: Plan): List<Command> {
        if (plan?.transitionId != activePlan.transitionId) return emptyList()
        phase = Phase.COMPLETED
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

    private companion object {
        const val PROGRESS_EPSILON = 0.000001f
    }
}
