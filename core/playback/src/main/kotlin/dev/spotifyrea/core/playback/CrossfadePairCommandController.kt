package dev.spotifyrea.core.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi

/**
 * Connects MediaSession commands to the service-owned ExoPlayer pair and one shared audio-focus
 * request. This is deliberately a command/focus bridge, not the transition scheduler.
 *
 * The owner must create [CrossfadeExoPlayerPair] first, construct this controller on the pair's
 * application looper, and attach [CrossfadeExoPlayerPair.sessionPlayer] to MediaSession. Queue
 * preparation, standby mirroring, transition scheduling and promotion remain separate coordinator
 * responsibilities. This controller never starts the standby player itself.
 *
 * Closing this controller abandons focus but deliberately leaves its closed interceptor installed
 * until MediaSession is released, preventing commands from falling back to an unmanaged single
 * player. The service remains the single owner responsible for closing [pair] after MediaSession.
 */
@OptIn(UnstableApi::class)
@UnstableApi
class CrossfadePairCommandController(
    context: Context,
    private val pair: CrossfadeExoPlayerPair,
    private val playerHandler: Handler = Handler(pair.activePlayer.applicationLooper),
    private val onStandbyInvalidated: () -> Unit = {}
) : CrossfadeSessionCommandInterceptor, AutoCloseable {

    private val audioFocusController = CrossfadeAudioFocusController(
        context = context,
        playerHandler = playerHandler,
        onCommands = ::handleAudioFocusCommand
    )

    private var closed = false
    private var queueRevision = 0L

    /** Monotonic generation for queue/traversal invalidation, owned by the service coordinator. */
    val currentQueueRevision: Long
        get() {
            checkPlayerLooper()
            return queueRevision
        }

    val audioFocusSnapshot: CrossfadeAudioFocusPolicy.Snapshot
        get() {
            checkPlayerLooper()
            return audioFocusController.snapshot
        }

    init {
        check(pair.sessionPlayer.applicationLooper == playerHandler.looper) {
            "Controller and player pair must share an application looper"
        }
        pair.sessionPlayer.setCommandInterceptor(this)
    }

    override fun onPlayRequested() {
        checkActiveAndPlayerLooper()
        audioFocusController.requestPlayback()
    }

    override fun onPauseRequested() {
        checkActiveAndPlayerLooper()
        audioFocusController.pausePlayback()
    }

    override fun onStopRequested() {
        checkActiveAndPlayerLooper()
        cancelStandbyAndBoundary()
        audioFocusController.stopPlayback()
    }

    override fun onSeekRequested() {
        checkActiveAndPlayerLooper()
        cancelStandbyAndBoundary()
    }

    override fun onQueueMutationRequested() {
        checkActiveAndPlayerLooper()
        invalidateQueueAndStandby()
    }

    override fun onTraversalChanged() {
        checkActiveAndPlayerLooper()
        invalidateQueueAndStandby()
    }

    /**
     * Invalidates standby state after the logical current MediaItem changes through normal
     * traversal or player promotion. The service must call this from its logical Player listener
     * for an actual media-item transition, not for a metadata-only event.
     */
    fun onLogicalMediaItemChanged() {
        checkActiveAndPlayerLooper()
        invalidateQueueAndStandby()
    }

    override fun onPlaybackParametersRequested(parameters: PlaybackParameters) {
        checkActiveAndPlayerLooper()
        pair.standbyPlayer.playbackParameters = parameters
    }

    override fun onTrackSelectionParametersRequested(
        parameters: TrackSelectionParameters
    ) {
        checkActiveAndPlayerLooper()
        pair.standbyPlayer.trackSelectionParameters = parameters
    }

    override fun onVolumeRequested(volume: Float, volumeOperationType: Int) {
        checkActiveAndPlayerLooper()
        pair.applyMasterVolumeOperation(volume, volumeOperationType)
    }

    /**
     * Clears standby/boundary state and abandons focus without releasing [pair].
     *
     * The closed interceptor intentionally remains installed until the pair's MediaSession player
     * is released. Further Play/Pause commands fail closed instead of silently falling back to a
     * single ExoPlayer that no longer has a shared audio-focus owner. The service must release
     * MediaSession before closing this controller, then close the pair.
     */
    override fun close() {
        if (closed) return
        checkPlayerLooper()
        cancelStandbyAndBoundary()
        audioFocusController.close()
        closed = true
    }

    private fun handleAudioFocusCommand(command: CrossfadeAudioFocusPolicy.Command) {
        checkPlayerLooper()
        when (command) {
            CrossfadeAudioFocusPolicy.Command.PlayPlayers -> pair.playForFocusGain()
            CrossfadeAudioFocusPolicy.Command.PausePlayers -> pair.pauseForFocusLoss()
            is CrossfadeAudioFocusPolicy.Command.SetDucked,
            CrossfadeAudioFocusPolicy.Command.RequestFocus,
            CrossfadeAudioFocusPolicy.Command.AbandonFocus -> {
                // The Android adapter owns Request/AbandonFocus. It opts into system-wide
                // automatic ducking, so a manual pair gain change here would double-duck audio.
            }
        }
    }

    private fun invalidateQueueAndStandby() {
        cancelStandbyAndBoundary()
        check(queueRevision != Long.MAX_VALUE) { "Crossfade queue revision is exhausted" }
        queueRevision += 1L
    }

    private fun cancelStandbyAndBoundary() {
        pair.setGains(outgoing = 1f, incoming = 0f)
        pair.setOutgoingPauseAtEnd(false)
        pair.cancelIncoming()
        onStandbyInvalidated()
    }

    private fun checkActiveAndPlayerLooper() {
        check(!closed) { "CrossfadePairCommandController has already been closed" }
        checkPlayerLooper()
    }

    private fun checkPlayerLooper() {
        check(Looper.myLooper() == playerHandler.looper) {
            "CrossfadePairCommandController must be accessed on the player handler looper"
        }
    }
}
