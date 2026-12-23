package dev.spotifyrea.core.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Executes the deterministic crossfade state machine against a service-owned player pair.
 *
 * The owner must call start/close and all player-facing methods on the pair's application looper.
 * This coordinator owns transition scheduling and standby preparation, but not the pair or the
 * MediaSession. A service must attach [CrossfadeExoPlayerPair.sessionPlayer] to its session and
 * keep its own metadata, audio-effect, sleep-timer and snapshot listeners attached to that facade.
 */
@UnstableApi
class CrossfadeTransitionCoordinator(
    private val pair: CrossfadeExoPlayerPair,
    private val enabled: () -> Boolean,
    private val configuredDurationMs: () -> Long,
    private val handler: Handler = Handler(pair.activePlayer.applicationLooper),
    private val tickIntervalMs: Long = DEFAULT_TICK_INTERVAL_MS
) : AutoCloseable {

    private val machine = CrossfadeTransitionMachine()
    private var commandController: CrossfadePairCommandController? = null
    private var queueRevision = 0L
    private var closed = false
    private var preparingRevision: Long? = null
    private var preparedMediaId: String? = null
    private var pendingSeek: CrossfadeTransitionMachine.Command.SeekIncoming? = null
    private var activeListener: Player.Listener? = null
    private var standbyListener: Player.Listener? = null

    private val tick = object : Runnable {
        override fun run() {
            if (closed) return
            observePosition()
            if (!closed) handler.postDelayed(this, tickIntervalMs)
        }
    }

    init {
        require(tickIntervalMs in MIN_TICK_INTERVAL_MS..MAX_TICK_INTERVAL_MS)
        checkLooper()
        commandController = CrossfadePairCommandController(
            pair.activePlayer.applicationContext,
            pair
        )
        attachPlayerListeners()
    }

    /** Begins periodic observation. Calling it more than once is harmless. */
    fun start() {
        checkActive()
        handler.removeCallbacks(tick)
        handler.post(tick)
        refreshStandby()
    }

    /** Invalidates all prepared state after app-owned queue or traversal changes. */
    fun onQueueChanged() {
        checkActive()
        invalidate()
        refreshStandby()
    }

    /** Cancels an overlap before an app-owned seek or manual track navigation. */
    fun onUserSeekOrNavigation() {
        checkActive()
        execute(machine.cancel())
        refreshStandby()
    }

    private fun attachPlayerListeners() {
        val active = pair.activePlayer
        val activeEvents = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (closed) return
                commandController?.onLogicalMediaItemChanged()
                invalidate()
                refreshStandby()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (closed) return
                if (playbackState == Player.STATE_ENDED) {
                    execute(machine.cancel())
                } else if (playbackState == Player.STATE_READY) {
                    refreshStandby()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (closed) return
                if (isPlaying) execute(machine.resume()) else execute(machine.pause())
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (closed) return
                execute(machine.cancel())
                clearStandby()
            }
        }
        activeListener = activeEvents
        active.addListener(activeEvents)

        val standby = pair.standbyPlayer
        val standbyEvents = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (closed || playbackState != Player.STATE_READY) return
                armPreparedTransition()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (closed) return
                execute(machine.cancel())
                clearStandby()
            }
        }
        standbyListener = standbyEvents
        standby.addListener(standbyEvents)
    }

    private fun refreshStandby() {
        checkActive()
        val active = pair.activePlayer
        if (!enabled() || !active.isCommandAvailable(Player.COMMAND_GET_TIMELINE) ||
            active.playbackState == Player.STATE_IDLE || active.playbackState == Player.STATE_ENDED
        ) {
            clearStandby()
            return
        }
        if (machine.snapshot.phase != CrossfadeTransitionMachine.Phase.IDLE &&
            machine.snapshot.phase != CrossfadeTransitionMachine.Phase.COMPLETED
        ) return

        val snapshot = CrossfadeQueueSynchronizer.synchronize(
            active, pair.standbyPlayer, queueRevision
        ) ?: run {
            clearStandby()
            return
        }
        if (preparingRevision == snapshot.queueRevision &&
            preparedMediaId == snapshot.nextMediaId &&
            pair.standbyPlayer.playbackState != Player.STATE_IDLE
        ) return

        preparingRevision = snapshot.queueRevision
        preparedMediaId = snapshot.nextMediaId
        pair.standbyPlayer.prepare()
    }

    private fun armPreparedTransition() {
        val active = pair.activePlayer
        val standby = pair.standbyPlayer
        val expectedId = preparedMediaId ?: return
        if (standby.currentMediaItem?.mediaId != expectedId) return
        if (standby.playbackState != Player.STATE_READY) return
        if (machine.snapshot.phase != CrossfadeTransitionMachine.Phase.IDLE &&
            machine.snapshot.phase != CrossfadeTransitionMachine.Phase.COMPLETED
        ) return

        val request = CrossfadePolicy.Request(
            enabled = enabled(),
            configuredDurationMs = configuredDurationMs(),
            queueSize = active.mediaItemCount,
            currentIndex = active.currentMediaItemIndex,
            nextIndex = active.nextMediaItemIndex,
            currentDurationMs = active.duration.takeIf { it > 0L },
            nextDurationMs = standby.duration.takeIf { it > 0L },
            currentIsLive = active.isCurrentMediaItemLive,
            nextIsLive = standby.isCurrentMediaItemLive
        )
        val id = machine.armPrepared(
            request = request,
            queueRevision = queueRevision,
            currentMediaId = active.currentMediaItem?.mediaId ?: return,
            nextMediaId = expectedId
        ) ?: run {
            clearStandby()
            return
        }
        // READY is now owned by the state machine. The first tick inside the overlap will seek
        // the incoming source to the exact elapsed overlap offset before making it audible.
        if (id <= 0L) {
            execute(machine.cancel())
            clearStandby()
        }
    }

    private fun observePosition() {
        if (closed) return
        val active = pair.activePlayer
        val currentId = active.currentMediaItem?.mediaId ?: return
        val phase = machine.snapshot.phase
        if (phase == CrossfadeTransitionMachine.Phase.IDLE ||
            phase == CrossfadeTransitionMachine.Phase.COMPLETED
        ) {
            refreshStandby()
            return
        }
        execute(machine.onPosition(active.currentPosition.coerceAtLeast(0L), queueRevision, currentId))
    }

    private fun execute(commands: List<CrossfadeTransitionMachine.Command>) {
        for (command in commands) {
            if (closed) return
            when (command) {
                is CrossfadeTransitionMachine.Command.PrepareIncoming -> {
                    // armPrepared is used after standby readiness, so this command is not expected.
                }
                is CrossfadeTransitionMachine.Command.SeekIncoming -> {
                    pendingSeek = command
                    pair.standbyPlayer.seekTo(command.positionMs)
                    handler.post {
                        if (closed || pendingSeek != command) return@post
                        val active = pair.activePlayer
                        val incoming = pair.standbyPlayer
                        val activeId = active.currentMediaItem?.mediaId ?: return@post
                        val commandsAfterSeek = machine.onIncomingSeekCompleted(
                            transitionId = command.transitionId,
                            seekRequestId = command.seekRequestId,
                            mediaId = incoming.currentMediaItem?.mediaId ?: return@post,
                            queueRevision = queueRevision,
                            currentMediaId = activeId,
                            incomingPositionMs = incoming.currentPosition.coerceAtLeast(0L),
                            activePositionMs = active.currentPosition.coerceAtLeast(0L)
                        )
                        pendingSeek = null
                        execute(commandsAfterSeek)
                    }
                }
                is CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd ->
                    pair.setOutgoingPauseAtEnd(command.enabled)
                is CrossfadeTransitionMachine.Command.StartIncoming -> {
                    val id = pair.standbyPlayer.currentMediaItem?.mediaId ?: continue
                    pair.startIncoming(id)
                }
                is CrossfadeTransitionMachine.Command.SetGains ->
                    pair.setGains(command.outgoing, command.incoming)
                is CrossfadeTransitionMachine.Command.PromoteIncoming -> {
                    pair.promoteIncoming(command.mediaId)
                    pair.prepareOutgoingForReuse()
                    preparingRevision = null
                    preparedMediaId = null
                    pendingSeek = null
                }
                is CrossfadeTransitionMachine.Command.ReleaseOutgoing -> {
                    // The outgoing player has already been cleared and retained as standby by
                    // prepareOutgoingForReuse(); it is reused rather than released.
                    refreshStandby()
                }
                is CrossfadeTransitionMachine.Command.CancelIncoming -> {
                    pendingSeek = null
                    pair.cancelIncoming()
                    preparingRevision = null
                    preparedMediaId = null
                }
                is CrossfadeTransitionMachine.Command.PauseBoth -> pair.pauseForFocusLoss()
                is CrossfadeTransitionMachine.Command.ResumeBoth -> pair.playForFocusGain()
            }
        }
    }

    private fun invalidate() {
        execute(machine.cancel())
        if (queueRevision < Long.MAX_VALUE) queueRevision++
        preparingRevision = null
        preparedMediaId = null
        pendingSeek = null
    }

    private fun clearStandby() {
        execute(machine.cancel())
        pair.cancelIncoming()
        preparingRevision = null
        preparedMediaId = null
        pendingSeek = null
    }

    private fun detachPlayerListeners() {\n        detachPlayerListeners()\n    }\n\n    override fun close() {
        if (closed) return
        checkLooper()
        handler.removeCallbacks(tick)
        execute(machine.cancel())
        activeListener?.let { pair.activePlayer.removeListener(it) }
        standbyListener?.let { pair.standbyPlayer.removeListener(it) }
        activeListener = null
        standbyListener = null
        commandController?.close()
        commandController = null
        pair.cancelIncoming()
        closed = true
    }

    private fun checkActive() {
        check(!closed) { "CrossfadeTransitionCoordinator has already been closed" }
        checkLooper()
    }

    private fun checkLooper() {
        check(Looper.myLooper() == pair.activePlayer.applicationLooper) {
            "CrossfadeTransitionCoordinator must be accessed on the player application looper"
        }
    }

    companion object {
        private const val DEFAULT_TICK_INTERVAL_MS = 50L
        private const val MIN_TICK_INTERVAL_MS = 16L
        private const val MAX_TICK_INTERVAL_MS = 250L
    }
}
