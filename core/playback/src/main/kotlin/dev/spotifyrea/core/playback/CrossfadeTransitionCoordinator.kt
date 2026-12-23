package dev.spotifyrea.core.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * Executes the crossfade state machine against a service-owned two-player pair.
 *
 * This coordinator owns transition scheduling and standby preparation, but not the pair or the
 * MediaSession. The service must attach pair.sessionPlayer to its session and keep metadata,
 * audio-effect, sleep-timer and snapshot listeners attached to that logical player.
 */
@UnstableApi
class CrossfadeTransitionCoordinator(
    context: Context,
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
    private var ineligibleRevision: Long? = null
    private var ineligibleNextMediaId: String? = null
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
            context = context.applicationContext,
            pair = pair,
            onStandbyInvalidated = ::invalidate
        )
        attachPlayerListeners()
    }

    fun start() {
        checkActive()
        handler.removeCallbacks(tick)
        handler.post(tick)
        refreshStandby()
    }

    /** Call after app-owned queue or traversal changes. */
    fun onQueueChanged() {
        checkActive()
        invalidate()
        refreshStandby()
    }

    /** Call before app-owned seek or manual track navigation. */
    fun onUserSeekOrNavigation() {
        checkActive()
        invalidate()
        refreshStandby()
    }

    private fun attachPlayerListeners() {
        val active = pair.activePlayer
        val activeEvents = object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (closed) return
                invalidate()
                refreshStandby()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (closed) return
                invalidate()
                refreshStandby()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                if (closed) return
                invalidate()
                refreshStandby()
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (closed) return
                invalidate()
                refreshStandby()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (closed) return
                if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    invalidate()
                    refreshStandby()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (closed) return
                if (playbackState == Player.STATE_ENDED) {
                    invalidate()
                } else if (playbackState == Player.STATE_READY) {
                    refreshStandby()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (closed) return
                if (isPlaying) {
                    execute(machine.resume())
                } else if (!pair.activePlayer.playWhenReady) {
                    execute(machine.pause())
                } else {
                    // Buffering and pause-at-end can temporarily stop rendering without a user
                    // pause. Keep the transition clock tied to actual position, not isPlaying.
                    observePosition()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (closed) return
                clearStandby()
            }
        }
        activeListener = activeEvents
        active.addListener(activeEvents)

        val standby = pair.standbyPlayer
        val standbyEvents = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!closed && playbackState == Player.STATE_READY) armPreparedTransition()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                val request = pendingSeek ?: return
                if (!closed && reason == Player.DISCONTINUITY_REASON_SEEK) completePendingSeek(request)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (!closed) {
                    ineligibleRevision = queueRevision
                    ineligibleNextMediaId = preparedMediaId
                    clearStandby()
                }
            }
        }
        standbyListener = standbyEvents
        standby.addListener(standbyEvents)
    }

    private fun refreshStandby() {
        checkActive()
        val active = pair.activePlayer
        if (!enabled()) {
            if (preparedMediaId != null || pair.standbyPlayer.mediaItemCount > 0) clearStandby()
            return
        }
        if (active.playbackState == Player.STATE_IDLE || active.playbackState == Player.STATE_ENDED) {
            if (preparedMediaId != null || pair.standbyPlayer.mediaItemCount > 0) clearStandby()
            return
        }
        val phase = machine.snapshot.phase
        if (phase != CrossfadeTransitionMachine.Phase.IDLE &&
            phase != CrossfadeTransitionMachine.Phase.COMPLETED
        ) return

        // Do not rebuild a standby playlist while it is already preparing. Re-synchronizing
        // first would stop/clear the player on every 50 ms tick and could prevent STATE_READY
        // from ever arriving.
        val expectedNextIndex = active.nextMediaItemIndex
        val expectedNextId = expectedNextIndex
            .takeIf { it in 0 until active.mediaItemCount }
            ?.let { active.getMediaItemAt(it).mediaId }
        val standby = pair.standbyPlayer
        if (ineligibleRevision == queueRevision &&
            ineligibleNextMediaId == expectedNextId
        ) return
        if (expectedNextId == null) {
            if (standby.mediaItemCount > 0 || preparedMediaId != null) clearStandby()
            return
        }
        if (preparingRevision == queueRevision &&
            preparedMediaId == expectedNextId &&
            standby.currentMediaItem?.mediaId == expectedNextId &&
            standby.playbackState != Player.STATE_IDLE
        ) return

        val snapshot = CrossfadeQueueSynchronizer.synchronize(
            active, standby, queueRevision
        ) ?: run {
            preparingRevision = null
            preparedMediaId = null
            ineligibleRevision = queueRevision
            ineligibleNextMediaId = expectedNextId
            return
        }
        preparingRevision = snapshot.queueRevision
        preparedMediaId = snapshot.nextMediaId
        standby.prepare()
    }

    private fun armPreparedTransition() {
        val active = pair.activePlayer
        val standby = pair.standbyPlayer
        val expectedId = preparedMediaId ?: return
        if (standby.currentMediaItem?.mediaId != expectedId ||
            standby.playbackState != Player.STATE_READY
        ) return
        val phase = machine.snapshot.phase
        if (phase != CrossfadeTransitionMachine.Phase.IDLE &&
            phase != CrossfadeTransitionMachine.Phase.COMPLETED
        ) return

        val currentId = active.currentMediaItem?.mediaId ?: return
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
        val transitionId = machine.armPrepared(
            request = request,
            queueRevision = queueRevision,
            currentMediaId = currentId,
            nextMediaId = expectedId
        )
        if (transitionId == null) {
            ineligibleRevision = queueRevision
            ineligibleNextMediaId = expectedId
            clearStandby()
        }
    }

    private fun observePosition() {
        if (closed) return
        if (!enabled()) return
        val active = pair.activePlayer
        val currentId = active.currentMediaItem?.mediaId ?: return
        val phase = machine.snapshot.phase
        if (phase == CrossfadeTransitionMachine.Phase.IDLE ||
            phase == CrossfadeTransitionMachine.Phase.COMPLETED
        ) {
            refreshStandby()
            if (pair.standbyPlayer.playbackState == Player.STATE_READY) armPreparedTransition()
            return
        }
        if (!active.playWhenReady) return
        if (!active.isPlaying &&
            phase != CrossfadeTransitionMachine.Phase.FADING &&
            phase != CrossfadeTransitionMachine.Phase.SEEKING
        ) return
        execute(machine.onPosition(active.currentPosition.coerceAtLeast(0L), queueRevision, currentId))
    }

    private fun completePendingSeek(command: CrossfadeTransitionMachine.Command.SeekIncoming) {
        if (closed || pendingSeek != command) return
        val active = pair.activePlayer
        val incoming = pair.standbyPlayer
        val activeId = active.currentMediaItem?.mediaId ?: return
        val incomingId = incoming.currentMediaItem?.mediaId ?: return
        val followUp = machine.onIncomingSeekCompleted(
            transitionId = command.transitionId,
            seekRequestId = command.seekRequestId,
            mediaId = incomingId,
            queueRevision = queueRevision,
            currentMediaId = activeId,
            incomingPositionMs = incoming.currentPosition.coerceAtLeast(0L),
            activePositionMs = active.currentPosition.coerceAtLeast(0L)
        )
        pendingSeek = null
        execute(followUp)
    }

    private fun execute(commands: List<CrossfadeTransitionMachine.Command>) {
        for (command in commands) {
            if (closed) return
            when (command) {
                is CrossfadeTransitionMachine.Command.PrepareIncoming -> Unit
                is CrossfadeTransitionMachine.Command.SeekIncoming -> {
                    pendingSeek = command
                    val incoming = pair.standbyPlayer
                    if (incoming.currentPosition.coerceAtLeast(0L) == command.positionMs) {
                        // A seek to the already-current position may not emit a discontinuity
                        // callback. Complete it directly so a fade beginning at offset zero
                        // cannot remain stuck in SEEKING.
                        completePendingSeek(command)
                    } else {
                        incoming.seekTo(command.positionMs)
                    }
                }
                is CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd ->
                    pair.setOutgoingPauseAtEnd(command.enabled)
                is CrossfadeTransitionMachine.Command.StartIncoming -> {
                    val mediaId = pair.standbyPlayer.currentMediaItem?.mediaId ?: continue
                    pair.startIncoming(mediaId)
                }
                is CrossfadeTransitionMachine.Command.SetGains ->
                    pair.setGains(command.outgoing, command.incoming)
                is CrossfadeTransitionMachine.Command.PromoteIncoming -> {
                    detachPlayerListeners()
                    pair.promoteIncoming(command.mediaId)
                    pair.prepareOutgoingForReuse()
                    preparingRevision = null
                    preparedMediaId = null
                    pendingSeek = null
                    attachPlayerListeners()
                }
                is CrossfadeTransitionMachine.Command.ReleaseOutgoing -> refreshStandby()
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
        ineligibleRevision = null
        ineligibleNextMediaId = null
    }

    private fun clearStandby() {
        execute(machine.cancel())
        pair.cancelIncoming()
        preparingRevision = null
        preparedMediaId = null
        pendingSeek = null
    }

    private fun detachPlayerListeners() {
        activeListener?.let { pair.activePlayer.removeListener(it) }
        standbyListener?.let { pair.standbyPlayer.removeListener(it) }
        activeListener = null
        standbyListener = null
    }

    override fun close() {
        if (closed) return
        checkLooper()
        handler.removeCallbacks(tick)
        execute(machine.cancel())
        detachPlayerListeners()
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
