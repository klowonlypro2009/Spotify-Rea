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
 * responsibilities; until those are installed, this class never starts the standby player.
 *
 * Closing this controller abandons focus but deliberately leaves its interceptor installed in a
 * fail-closed state until MediaSession releases the logical player. The service must release
 * MediaSession first, then close this controller, then close [pair].
 */
@OptIn(UnstableApi::class)
@UnstableApi
class CrossfadePairCommandController(
    context: Context,
    private val pair: CrossfadeExoPlayerPair,
    private val playerHandler: Handler = Handler(pair.activePlayer.applicationLooper)
) : CrossfadeSessionCommandInterceptor, AutoCloseable {

    private val audioFocusController = CrossfadeAudioFocusController(
        context = context,
        playerHandler = playerHandler,
        onCommands = ::handleAudioFocusCommand
    )

    enum class Event {
        USER_PAUSED,
        FOCUS_TRANSIENT_LOSS,
        FOCUS_PERMANENT_LOSS,
        FOCUS_PLAYED,
        STOPPED,
        SEEKED,
        QUEUE_CHANGED,
        TRAVERSAL_CHANGED
    }

    private var transitionEventListener: ((Event) -> Unit)? = null
    private var requestedPauseEvent: Event? = null
    private var suppressFocusPauseEvent = false
    private var closed = false
    private var queueRevision = 0L

    /** Monotonic generation for queue/traversal invalidation, owned by the future service coordinator. */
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
        requestedPauseEvent = Event.USER_PAUSED
        try {
            audioFocusController.pausePlayback()
        } finally {
            requestedPauseEvent = null
        }
    }

    override fun onStopRequested() {
        checkActiveAndPlayerLooper()
        // Clear logical play intent/focus before releasing a held item boundary.
        suppressFocusPauseEvent = true
        try {
            audioFocusController.stopPlayback()
        } finally {
            suppressFocusPauseEvent = false
        }
        cancelStandbyAndBoundary(resumeActiveIfEligible = false)
        transitionEventListener?.invoke(Event.STOPPED)
    }

    override fun onSeekRequested() {
        checkActiveAndPlayerLooper()
        cancelStandbyAndBoundary()
        transitionEventListener?.invoke(Event.SEEKED)
    }

    override fun onQueueMutationRequested() {
        checkActiveAndPlayerLooper()
        invalidateQueueAndStandby()
        transitionEventListener?.invoke(Event.QUEUE_CHANGED)
    }

    override fun onTraversalChanged() {
        checkActiveAndPlayerLooper()
        invalidateQueueAndStandby()
        transitionEventListener?.invoke(Event.TRAVERSAL_CHANGED)
    }

    /** Installs the optional transition-machine observer. Only one service coordinator may own it. */
    fun setTransitionEventListener(listener: ((Event) -> Unit)?) {
        checkActiveAndPlayerLooper()
        transitionEventListener = listener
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

    /**
     * Clears the standby stream and outgoing boundary hold.
     *
     * The active player is resumed only when removing a boundary hold had actually stopped it,
     * the user still has playback requested, and the shared focus request is currently focused.
     * This prevents cancellation from stranding playback at the outgoing boundary without
     * restarting after a user pause, Stop, or transient/permanent focus loss.
     */
    fun cancelStandbyAndBoundary(
        resumeActiveIfEligible: Boolean = true,
        boundaryWasReachedBeforeClear: Boolean? = null
    ) {
        checkActiveAndPlayerLooper()
        val boundaryWasReached =
            boundaryWasReachedBeforeClear ?: pair.setOutgoingPauseAtEnd(false)
        pair.setGains(outgoing = 1f, incoming = 0f)
        pair.cancelIncoming()

        val focus = audioFocusController.snapshot
        if (resumeActiveIfEligible && boundaryWasReached &&
            focus.playbackRequested &&
            focus.phase == CrossfadeAudioFocusPolicy.Phase.FOCUSED
        ) {
            pair.activePlayer.play()
        }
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
        // Abandon focus before releasing the boundary so teardown can never resume playback.
        audioFocusController.close()
        cancelStandbyAndBoundary(resumeActiveIfEligible = false)
        closed = true
    }

    private fun handleAudioFocusCommand(command: CrossfadeAudioFocusPolicy.Command) {
        checkPlayerLooper()
        when (command) {
            CrossfadeAudioFocusPolicy.Command.PlayPlayers -> {
                pair.playForFocusGain()
                transitionEventListener?.invoke(Event.FOCUS_PLAYED)
            }
            CrossfadeAudioFocusPolicy.Command.PausePlayers -> {
                pair.pauseForFocusLoss()
                val event = requestedPauseEvent ?: when (audioFocusController.snapshot.phase) {
                    CrossfadeAudioFocusPolicy.Phase.TRANSIENT_LOSS ->
                        Event.FOCUS_TRANSIENT_LOSS
                    CrossfadeAudioFocusPolicy.Phase.IDLE ->
                        Event.FOCUS_PERMANENT_LOSS
                    CrossfadeAudioFocusPolicy.Phase.FOCUSED,
                    CrossfadeAudioFocusPolicy.Phase.WAITING_FOR_FOCUS -> null
                }
                if (!suppressFocusPauseEvent) {
                    event?.let { transitionEventListener?.invoke(it) }
                }
            }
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
