package dev.spotifyrea.core.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs

/**
 * Service-owned coordinator for preparing, aligning and executing one two-player transition.
 *
 * This class is deliberately not installed by PlaybackService yet. The future service migration
 * must construct it beside the pair and command controller on the shared player looper, call
 * [refresh] after restoring or mutating the queue, and let this coordinator manage subsequent
 * readiness, position, seek acknowledgement and promotion events.
 *
 * A false configuration (the default) keeps the pair's standby empty. The coordinator never
 * changes the user's audio-focus state, never releases the pair/controller, and never exposes a
 * crossfade setting. All player calls and callbacks are confined to the application looper.
 */
@OptIn(UnstableApi::class)
@UnstableApi
class CrossfadeTransitionCoordinator(
    private val pair: CrossfadeExoPlayerPair,
    private val commandController: CrossfadePairCommandController,
    private val configurationProvider: () -> Configuration,
    private val playerHandler: Handler = Handler(pair.activePlayer.applicationLooper),
    private val prepareStandby: (ExoPlayer) -> Unit = { it.prepare() }
) : AutoCloseable {

    data class Configuration(
        val enabled: Boolean = false,
        val durationMs: Long = 4_000L
    )

    data class Snapshot(
        val phase: CrossfadeTransitionMachine.Phase,
        val queueRevision: Long,
        val currentMediaId: String?,
        val nextMediaId: String?,
        val progress: Float,
        val preloadPrepared: Boolean
    )

    private data class PreparedQueue(
        val queue: CrossfadeQueueSynchronizer.Snapshot
    )

    private data class PendingSeek(
        val transitionId: Long,
        val seekRequestId: Long,
        val mediaId: String,
        val targetPositionMs: Long
    )

    private val machine = CrossfadeTransitionMachine()
    private val preparedListeners = mutableMapOf<ExoPlayer, Player.Listener>()
    private var preparedQueue: PreparedQueue? = null
    private var pendingSeek: PendingSeek? = null
    private var lastAttemptKey: Pair<Long, String?>? = null
    private var lastLogicalMediaId: String? = pair.sessionPlayer.currentMediaItem?.mediaId
    private var closed = false
    private var tickPosted = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            tickPosted = false
            if (closed) return
            tick()
            scheduleTickIfNeeded()
        }
    }

    private val logicalPlayerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            handleLogicalMediaItemTransition(mediaItem)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                // MediaSession seek is intercepted before it reaches the active delegate. Once
                // Media3 reports the new position, rebuild the next-item candidate from that state.
                refresh()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) {
                if (machine.snapshot.phase == CrossfadeTransitionMachine.Phase.PAUSED) {
                    execute(machine.resume())
                } else if (machine.snapshot.phase == CrossfadeTransitionMachine.Phase.IDLE) {
                    prepareNext()
                }
                scheduleTickIfNeeded()
            } else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                // pauseAtEndOfMediaItems is the intentional handoff boundary, not a user pause.
                tick()
                scheduleTickIfNeeded()
            } else {
                val phase = machine.snapshot.phase
                if (phase == CrossfadeTransitionMachine.Phase.FADING ||
                    phase == CrossfadeTransitionMachine.Phase.SEEKING
                ) {
                    execute(machine.pause())
                }
                removeTick()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                tick()
            } else if (playbackState == Player.STATE_IDLE) {
                cancelTransition()
            } else if (playbackState == Player.STATE_READY &&
                machine.snapshot.phase == CrossfadeTransitionMachine.Phase.IDLE &&
                preparedQueue == null && configurationProvider().enabled
            ) {
                // The active source may have revealed its duration only after preparation.
                lastAttemptKey = null
                prepareNext()
            }
            scheduleTickIfNeeded()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                events.contains(Player.EVENT_REPEAT_MODE_CHANGED) ||
                events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
            ) {
                // The command interceptor advanced the queue revision before Media3 applied the
                // change. Re-capture only after the logical Player publishes the new timeline.
                refresh()
            }
        }
    }

    init {
        check(pair.sessionPlayer.applicationLooper == playerHandler.looper) {
            "Coordinator and player pair must share an application looper"
        }
        check(commandController.currentQueueRevision >= 0L)
        pair.sessionPlayer.addListener(logicalPlayerListener)
        commandController.setTransitionEventListener(::onCommandControllerEvent)
        attachPhysicalListeners(pair.activePlayer)
        attachPhysicalListeners(pair.standbyPlayer)
    }

    val snapshot: Snapshot
        get() {
            checkPlayerLooper()
            val state = machine.snapshot
            return Snapshot(
                phase = state.phase,
                queueRevision = commandController.currentQueueRevision,
                currentMediaId = state.currentMediaId ?: pair.activePlayer.currentMediaItem?.mediaId,
                nextMediaId = state.nextMediaId ?: preparedQueue?.queue?.nextMediaId,
                progress = state.progress,
                preloadPrepared = preparedQueue != null
            )
        }

    /**
     * Captures the active player's exact traversal and prepares the selected next item muted.
     *
     * Returns true when a valid standby queue was installed and preparation was requested. It
     * returns false for disabled/ineligible queues, unknown traversal, invalid IDs or unsupported
     * timeline shapes; all those cases clear standby rather than guessing a next item.
     */
    fun prepareNext(): Boolean {
        checkActiveAndPlayerLooper()
        val configuration = configurationProvider()
        val active = pair.activePlayer
        val currentMediaId = active.currentMediaItem?.mediaId
        val revision = commandController.currentQueueRevision
        val key = revision to currentMediaId
        if (key == lastAttemptKey) return preparedQueue != null

        cancelTransition()
        lastAttemptKey = key
        preparedQueue = null
        pendingSeek = null

        if (!configuration.enabled) {
            clearStandby()
            return false
        }

        val queue = CrossfadeQueueSynchronizer.synchronize(
            source = active,
            standby = pair.standbyPlayer,
            queueRevision = revision
        ) ?: run {
            clearStandby()
            return false
        }

        preparedQueue = PreparedQueue(queue = queue)
        prepareStandby(pair.standbyPlayer)
        if (pair.standbyPlayer.playbackState == Player.STATE_READY) {
            armPreparedQueue()
        }
        return true
    }

    /** Forces a fresh traversal snapshot after a service-side configuration change. */
    fun refresh(): Boolean {
        checkActiveAndPlayerLooper()
        cancelTransition()
        lastAttemptKey = null
        return prepareNext()
    }

    /** Cancels all pending preparation/transition work and returns the pair to one-player gains. */
    fun cancelTransition(resumeActiveIfEligible: Boolean = true) {
        checkActiveAndPlayerLooper()
        execute(machine.cancel(), resumeActiveIfEligible)
        pendingSeek = null
        preparedQueue = null
        lastAttemptKey = null
        removeTick()
        clearStandby(resumeActiveIfEligible)
    }

    /** Allows deterministic service/tests to advance the machine without waiting for the ticker. */
    fun tick() {
        checkActiveAndPlayerLooper()
        val phase = machine.snapshot.phase
        if (phase != CrossfadeTransitionMachine.Phase.READY &&
            phase != CrossfadeTransitionMachine.Phase.SEEKING &&
            phase != CrossfadeTransitionMachine.Phase.FADING
        ) return

        val active = pair.activePlayer
        val mediaId = active.currentMediaItem?.mediaId ?: run {
            cancelTransition()
            return
        }
        execute(
            machine.onPosition(
                positionMs = active.currentPosition.coerceAtLeast(0L),
                queueRevision = commandController.currentQueueRevision,
                currentMediaId = mediaId
            )
        )
    }

    override fun close() {
        if (closed) return
        checkPlayerLooper()
        cancelTransition(resumeActiveIfEligible = false)
        commandController.setTransitionEventListener(null)
        pair.sessionPlayer.removeListener(logicalPlayerListener)
        preparedListeners.forEach { (player, listener) -> player.removeListener(listener) }
        preparedListeners.clear()
        closed = true
    }

    private fun attachPhysicalListeners(player: ExoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player !== pair.standbyPlayer) return
                if (playbackState == Player.STATE_READY) {
                    if (pendingSeek != null) acknowledgePendingSeek() else armPreparedQueue()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player === pair.standbyPlayer && isPlaying) scheduleTickIfNeeded()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (player !== pair.standbyPlayer || closed) return
                // Reset the machine as well as the players; otherwise a later stale callback
                // could leave a SEEKING/FADING phase armed after the standby decoder failed.
                cancelTransition()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (player !== pair.standbyPlayer) return
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    acknowledgePendingSeek()
                }
            }
        }
        preparedListeners[player] = listener
        player.addListener(listener)
    }

    private fun armPreparedQueue() {
        if (closed) return
        checkPlayerLooper()
        // A buffering/ready cycle during a seek or fade must never re-arm and replace the active
        // transition plan. Only the initial READY after standby preparation can arm a plan.
        if (machine.snapshot.phase != CrossfadeTransitionMachine.Phase.IDLE) return
        val prepared = preparedQueue ?: return
        val active = pair.activePlayer
        val standby = pair.standbyPlayer
        val currentMediaId = active.currentMediaItem?.mediaId
        if (commandController.currentQueueRevision != prepared.queue.queueRevision ||
            currentMediaId != prepared.queue.currentMediaId ||
            standby.currentMediaItem?.mediaId != prepared.queue.nextMediaId
        ) {
            clearStandby()
            preparedQueue = null
            return
        }
        if (standby.playbackState != Player.STATE_READY) return

        val activeDuration = active.duration.toKnownDuration()
        val standbyDuration = standby.duration.toKnownDuration()
        val config = configurationProvider()
        val request = CrossfadePolicy.Request(
            enabled = config.enabled,
            configuredDurationMs = config.durationMs,
            queueSize = prepared.queue.mediaItems.size,
            currentIndex = prepared.queue.currentIndex,
            nextIndex = prepared.queue.nextIndex,
            currentDurationMs = activeDuration,
            nextDurationMs = standbyDuration,
            currentIsLive = active.isCurrentMediaItemLive,
            nextIsLive = standby.isCurrentMediaItemLive
        )
        val transitionId = machine.armPrepared(
            request = request,
            queueRevision = prepared.queue.queueRevision,
            currentMediaId = prepared.queue.currentMediaId,
            nextMediaId = prepared.queue.nextMediaId
        )
        if (transitionId == null) {
            clearStandby()
            preparedQueue = null
            lastAttemptKey = null
            return
        }
        scheduleTickIfNeeded()
    }

    private fun onCommandControllerEvent(event: CrossfadePairCommandController.Event) {
        checkPlayerLooper()
        if (closed) return
        when (event) {
            CrossfadePairCommandController.Event.USER_PAUSED,
            CrossfadePairCommandController.Event.FOCUS_TRANSIENT_LOSS -> {
                val phase = machine.snapshot.phase
                if (phase == CrossfadeTransitionMachine.Phase.FADING ||
                    phase == CrossfadeTransitionMachine.Phase.SEEKING
                ) {
                    execute(machine.pause())
                } else {
                    removeTick()
                }
            }
            CrossfadePairCommandController.Event.FOCUS_PERMANENT_LOSS ->
                cancelTransition(resumeActiveIfEligible = false)
            CrossfadePairCommandController.Event.FOCUS_PLAYED -> {
                if (machine.snapshot.phase == CrossfadeTransitionMachine.Phase.PAUSED) {
                    execute(machine.resume())
                } else if (machine.snapshot.phase == CrossfadeTransitionMachine.Phase.IDLE) {
                    // A pause during SEEKING safely cancels that attempt. A later Play is a new
                    // opportunity to preload the same current item's next candidate.
                    lastAttemptKey = null
                    prepareNext()
                } else {
                    scheduleTickIfNeeded()
                }
            }
            CrossfadePairCommandController.Event.STOPPED ->
                cancelTransition(resumeActiveIfEligible = false)
            CrossfadePairCommandController.Event.SEEKED,
            CrossfadePairCommandController.Event.QUEUE_CHANGED,
            CrossfadePairCommandController.Event.TRAVERSAL_CHANGED -> cancelTransition()
        }
    }

    private fun handleLogicalMediaItemTransition(mediaItem: MediaItem?) {
        val newMediaId = mediaItem?.mediaId ?: return
        if (newMediaId == lastLogicalMediaId) return
        lastLogicalMediaId = newMediaId
        execute(machine.cancel())
        pendingSeek = null
        commandController.onLogicalMediaItemChanged()
        preparedQueue = null
        lastAttemptKey = null
        removeTick()
        // Defer until any promotion's ReleaseOutgoing command has cleared the old player.
        playerHandler.post {
            if (!closed) prepareNext()
        }
    }

    private fun execute(
        commands: List<CrossfadeTransitionMachine.Command>,
        resumeActiveIfEligible: Boolean = true
    ) {
        var promoted = false
        var outgoingBoundaryReachedBeforeClear: Boolean? = null
        for (command in commands) {
            when (command) {
                is CrossfadeTransitionMachine.Command.PrepareIncoming -> {
                    // This coordinator uses armPrepared after measuring standby duration. Calling
                    // arm() here would permit an unknown local-file duration and is intentionally
                    // not supported by this execution path.
                    throw IllegalStateException(
                        "PrepareIncoming is not supported; use the measured-duration preparation path"
                    )
                }
                is CrossfadeTransitionMachine.Command.SeekIncoming -> {
                    val standby = pair.standbyPlayer
                    val expectedMediaId = machine.snapshot.nextMediaId
                        ?: preparedQueue?.queue?.nextMediaId
                        ?: throw IllegalStateException("No incoming MediaItem is armed")
                    check(standby.currentMediaItem?.mediaId == expectedMediaId) {
                        "Standby changed before the requested seek"
                    }
                    pendingSeek = PendingSeek(
                        transitionId = command.transitionId,
                        seekRequestId = command.seekRequestId,
                        mediaId = expectedMediaId,
                        targetPositionMs = command.positionMs
                    )
                    standby.seekTo(command.positionMs)
                    if (standby.playbackState == Player.STATE_READY &&
                        abs(standby.currentPosition - command.positionMs) <= SEEK_ALIGNMENT_TOLERANCE_MS
                    ) {
                        playerHandler.post { acknowledgePendingSeek() }
                    }
                }
                is CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd -> {
                    outgoingBoundaryReachedBeforeClear = if (command.enabled) {
                        pair.setOutgoingPauseAtEnd(true)
                        false
                    } else {
                        pair.setOutgoingPauseAtEnd(false)
                    }
                }
                is CrossfadeTransitionMachine.Command.SetGains -> {
                    pair.setGains(command.outgoing, command.incoming)
                }
                is CrossfadeTransitionMachine.Command.StartIncoming -> {
                    val mediaId = machine.snapshot.nextMediaId
                        ?: preparedQueue?.queue?.nextMediaId
                        ?: throw IllegalStateException("No incoming MediaItem is armed")
                    pair.startIncoming(mediaId)
                }
                is CrossfadeTransitionMachine.Command.PromoteIncoming -> {
                    pair.promoteIncoming(command.mediaId)
                    val newMediaId = pair.sessionPlayer.currentMediaItem?.mediaId
                    if (newMediaId != null && newMediaId != lastLogicalMediaId) {
                        lastLogicalMediaId = newMediaId
                        commandController.onLogicalMediaItemChanged()
                    }
                    promoted = true
                }
                is CrossfadeTransitionMachine.Command.ReleaseOutgoing -> {
                    pair.prepareOutgoingForReuse()
                    pendingSeek = null
                    preparedQueue = null
                }
                is CrossfadeTransitionMachine.Command.CancelIncoming -> {
                    pendingSeek = null
                    commandController.cancelStandbyAndBoundary(
                        resumeActiveIfEligible = resumeActiveIfEligible,
                        boundaryWasReachedBeforeClear = outgoingBoundaryReachedBeforeClear
                    )
                    outgoingBoundaryReachedBeforeClear = null
                    preparedQueue = null
                }
                is CrossfadeTransitionMachine.Command.PauseBoth -> pair.pauseForFocusLoss()
                is CrossfadeTransitionMachine.Command.ResumeBoth -> pair.playForFocusGain()
            }
        }
        if (promoted) {
            lastAttemptKey = null
            playerHandler.post {
                if (!closed) prepareNext()
            }
        }
        scheduleTickIfNeeded()
    }

    private fun acknowledgePendingSeek() {
        checkPlayerLooper()
        val pending = pendingSeek ?: return
        val standby = pair.standbyPlayer
        if (standby.playbackState != Player.STATE_READY) return
        if (standby.currentMediaItem?.mediaId != pending.mediaId) {
            cancelTransition()
            return
        }
        val activeMediaId = pair.activePlayer.currentMediaItem?.mediaId
        if (activeMediaId.isNullOrBlank()) {
            cancelTransition()
            return
        }
        pendingSeek = null
        execute(
            machine.onIncomingSeekCompleted(
                transitionId = pending.transitionId,
                seekRequestId = pending.seekRequestId,
                mediaId = pending.mediaId,
                queueRevision = commandController.currentQueueRevision,
                currentMediaId = activeMediaId,
                incomingPositionMs = standby.currentPosition.coerceAtLeast(0L),
                activePositionMs = pair.activePlayer.currentPosition.coerceAtLeast(0L)
            )
        )
    }

    private fun scheduleTickIfNeeded() {
        if (closed || tickPosted) return
        val phase = machine.snapshot.phase
        val shouldTick = when (phase) {
            CrossfadeTransitionMachine.Phase.READY,
            CrossfadeTransitionMachine.Phase.SEEKING -> pair.activePlayer.isPlaying
            CrossfadeTransitionMachine.Phase.FADING ->
                pair.activePlayer.isPlaying || pair.standbyPlayer.isPlaying
            else -> false
        }
        if (shouldTick) {
            tickPosted = true
            playerHandler.postDelayed(tickRunnable, TICK_INTERVAL_MS)
        }
    }

    private fun removeTick() {
        if (tickPosted) {
            playerHandler.removeCallbacks(tickRunnable)
            tickPosted = false
        }
    }

    private fun clearStandby(resumeActiveIfEligible: Boolean = true) {
        commandController.cancelStandbyAndBoundary(
            resumeActiveIfEligible = resumeActiveIfEligible
        )
    }

    private fun checkActiveAndPlayerLooper() {
        check(!closed) { "CrossfadeTransitionCoordinator has already been closed" }
        checkPlayerLooper()
    }

    private fun checkPlayerLooper() {
        check(Looper.myLooper() == playerHandler.looper) {
            "CrossfadeTransitionCoordinator must run on the player application looper"
        }
    }

    private fun Long.toKnownDuration(): Long? =
        takeIf { it > 0L && it != C.TIME_UNSET.toLong() }

    private companion object {
        const val TICK_INTERVAL_MS = 50L
        const val SEEK_ALIGNMENT_TOLERANCE_MS = 100L
    }
}
