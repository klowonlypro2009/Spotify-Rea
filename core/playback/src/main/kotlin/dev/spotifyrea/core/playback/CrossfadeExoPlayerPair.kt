package dev.spotifyrea.core.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Owns two independent ExoPlayers and exposes only one logical MediaSession player.
 *
 * Both players use the same application looper, the same audio attributes, and the same EQ
 * processor implementation. Per-player Media3 audio-focus handling is disabled: the service
 * must use one [CrossfadeAudioFocusController] for the pair. The standby player starts muted.
 *
 * This class is a low-level ownership and audio-gain primitive. It tracks the user's master volume
 * separately from outgoing/incoming transition gains, so MediaSession volume changes scale both
 * streams without breaking their relative fade curve. It intentionally does not mirror the queue,
 * choose shuffle traversal, schedule transitions, or update metadata/snapshots. The service
 * coordinator must synchronize standby before starting or promoting it.
 */
@OptIn(UnstableApi::class)
@UnstableApi
class CrossfadeExoPlayerPair(
    context: Context,
    private val applicationLooper: Looper = Looper.getMainLooper()
) : AutoCloseable {

    private val appContext = context.applicationContext
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private val firstPlayer = createPlayer()
    private val secondPlayer = createPlayer()

    private var active = firstPlayer
    private var standby = secondPlayer
    private var incomingStarted = false
    private var outgoingPauseAtEndEnabled = false
    private var outgoingBoundaryReached = false
    private var released = false
    private var masterVolume = 1f
    private var lastNonZeroMasterVolume = 1f
    private var outgoingGain = 1f
    private var incomingGain = 0f

    /** The single Player instance to attach to MediaSession. */
    val sessionPlayer: CrossfadeSessionPlayer = CrossfadeSessionPlayer(active)

    private val outgoingBoundaryListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!outgoingPauseAtEndEnabled) return
            if (!playWhenReady &&
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
            ) {
                outgoingBoundaryReached = true
            } else if (playWhenReady) {
                outgoingBoundaryReached = false
            }
        }
    }

    /** Current audible/foreground ExoPlayer. All access must use [applicationLooper]. */
    val activePlayer: ExoPlayer
        get() {
            checkActiveAndLooper()
            return active
        }

    /** Preloaded/standby ExoPlayer. The service coordinator owns its queue synchronization. */
    val standbyPlayer: ExoPlayer
        get() {
            checkActiveAndLooper()
            return standby
        }

    init {
        check(firstPlayer.applicationLooper == applicationLooper)
        check(secondPlayer.applicationLooper == applicationLooper)
        active.volume = masterVolume * outgoingGain
        standby.volume = masterVolume * incomingGain
        sessionPlayer.setLogicalVolumeProvider(
            provider = { masterVolume },
            unmuteVolumeProvider = { lastNonZeroMasterVolume },
            onSetVolume = ::applyMasterVolumeOperation
        )
        sessionPlayer.addListener(outgoingBoundaryListener)
    }

    /**
     * Sets source gains for the current outgoing/incoming pair.
     *
     * Gains are independent linear volume multipliers in [0, 1]. The transition policy is
     * responsible for generating them. Both gains are applied before [startIncoming] is called.
     */
    fun setGains(outgoing: Float, incoming: Float) {
        checkActiveAndLooper()
        require(outgoing.isFinite() && outgoing in 0f..1f) {
            "outgoing gain must be finite and within [0, 1]"
        }
        require(incoming.isFinite() && incoming in 0f..1f) {
            "incoming gain must be finite and within [0, 1]"
        }
        outgoingGain = outgoing
        incomingGain = incoming
        applyPlayerVolumes()
    }

    /**
     * Updates the user-controlled master volume without disturbing the crossfade envelope.
     * Both the outgoing and incoming streams retain their relative fade gains.
     */
    fun setMasterVolume(volume: Float) {
        checkActiveAndLooper()
        require(volume.isFinite() && volume in 0f..1f) {
            "master volume must be finite and within [0, 1]"
        }
        masterVolume = volume
        if (volume > 0f) lastNonZeroMasterVolume = volume
        applyPlayerVolumes()
    }

    /**
     * Applies Media3's explicit SET_VOLUME, MUTE, or UNMUTE operation to the shared master level.
     * The remembered non-zero level survives mute so both players unmute to the same loudness.
     */
    fun applyMasterVolumeOperation(volume: Float, volumeOperationType: Int) {
        checkActiveAndLooper()
        when (volumeOperationType) {
            C.VOLUME_OPERATION_TYPE_SET_VOLUME -> setMasterVolume(volume)
            C.VOLUME_OPERATION_TYPE_MUTE -> setMasterVolume(0f)
            C.VOLUME_OPERATION_TYPE_UNMUTE -> {
                val restoredVolume = volume.takeIf { it > 0f } ?: lastNonZeroMasterVolume
                setMasterVolume(restoredVolume)
            }
            else -> throw IllegalArgumentException(
                "Unknown Media3 volume operation type: $volumeOperationType"
            )
        }
    }

    val logicalMasterVolume: Float
        get() {
            checkActiveAndLooper()
            return masterVolume
        }

    private fun applyPlayerVolumes() {
        active.volume = masterVolume * outgoingGain
        standby.volume = masterVolume * incomingGain
    }

    /** Prevents the outgoing playlist from auto-advancing underneath an active overlap. */
    /**
     * Enables/disables the outgoing end-of-item hold.
     *
     * Returns true only when disabling a hold that had already paused at the item boundary. The
     * caller may resume the outgoing player only if user play intent remains active and the shared
     * audio-focus controller currently owns focus. A user pause or focus loss must never be undone.
     */
    fun setOutgoingPauseAtEnd(enabled: Boolean): Boolean {
        checkActiveAndLooper()
        if (enabled) {
            outgoingPauseAtEndEnabled = true
            outgoingBoundaryReached = false
            active.setPauseAtEndOfMediaItems(true)
            return false
        }
        val shouldResume = outgoingPauseAtEndEnabled && outgoingBoundaryReached
        active.setPauseAtEndOfMediaItems(false)
        outgoingPauseAtEndEnabled = false
        outgoingBoundaryReached = false
        return shouldResume
    }

    /**
     * Starts the prepared standby player after its seek position and gain have been applied.
     * The caller must first confirm its expected item is prepared and has the desired parameters.
     */
    fun startIncoming(expectedMediaId: String) {
        checkActiveAndLooper()
        require(standby.currentMediaItem?.mediaId == expectedMediaId) {
            "Standby player is not positioned on the expected incoming item"
        }
        require(standby.playbackState == androidx.media3.common.Player.STATE_READY) {
            "Standby player must be ready before it can overlap the active player"
        }
        check(standby.volume in 0f..1f)
        incomingStarted = true
        standby.play()
    }

    /** Applies focus-granted playback to the active player and, during overlap, the incoming one. */
    fun playForFocusGain() {
        checkActiveAndLooper()
        active.play()
        if (incomingStarted) standby.play()
    }

    /** Pauses both sources while retaining their positions and gains for transient focus loss. */
    fun pauseForFocusLoss() {
        checkActiveAndLooper()
        active.pause()
        if (incomingStarted) standby.pause()
    }

    /**
     * Cancels a preloaded/overlapping incoming source and restores the standby to a muted empty
     * state. The caller is responsible for resetting the outgoing boundary hold and resuming the
     * active player only when logical play intent remains true.
     */
    fun cancelIncoming() {
        checkActiveAndLooper()
        standby.pause()
        standby.stop()
        standby.clearMediaItems()
        standby.setPauseAtEndOfMediaItems(false)
        outgoingGain = 1f
        incomingGain = 0f
        applyPlayerVolumes()
        incomingStarted = false
    }

    /**
     * Makes the prepared incoming player the logical MediaSession player.
     *
     * The outgoing player becomes standby. The service must then call
     * [prepareOutgoingForReuse] before assigning it a new queue.
     */
    fun promoteIncoming(expectedMediaId: String) {
        checkActiveAndLooper()
        require(incomingStarted) { "Incoming player has not started" }
        require(standby.currentMediaItem?.mediaId == expectedMediaId) {
            "Standby player is not positioned on the expected incoming item"
        }
        sessionPlayer.promoteTo(standby)
        val oldActive = active
        active = standby
        standby = oldActive
        outgoingPauseAtEndEnabled = false
        outgoingBoundaryReached = false
        outgoingGain = 1f
        incomingGain = 0f
        applyPlayerVolumes()
        incomingStarted = false
    }

    /**
     * Stops and clears the outgoing player after promotion, then removes its old end-boundary hold.
     * Queue clearing happens first so resetting the flag cannot trigger an unwanted old-item
     * playlist advance. It is left muted as the next standby player.
     */
    fun prepareOutgoingForReuse() {
        checkActiveAndLooper()
        standby.pause()
        standby.stop()
        standby.clearMediaItems()
        standby.setPauseAtEndOfMediaItems(false)
        outgoingPauseAtEndEnabled = false
        outgoingBoundaryReached = false
        outgoingGain = 1f
        incomingGain = 0f
        applyPlayerVolumes()
    }

    override fun close() {
        if (released) return
        checkLooper()
        released = true
        sessionPlayer.removeListener(outgoingBoundaryListener)
        // The logical facade releases its active delegate; this pair releases the inactive player.
        sessionPlayer.release()
        standby.release()
    }

    private fun createPlayer(): ExoPlayer =
        ExoPlayer.Builder(appContext, EqualizerRenderersFactory(appContext))
            .setLooper(applicationLooper)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ false)
            .setHandleAudioBecomingNoisy(true)
            .build()

    private fun checkActiveAndLooper() {
        check(!released) { "CrossfadeExoPlayerPair has already been released" }
        checkLooper()
    }

    private fun checkLooper() {
        check(Looper.myLooper() == applicationLooper) {
            "CrossfadeExoPlayerPair must be accessed on its application looper"
        }
    }

    @UnstableApi
    private class EqualizerRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParams: Boolean
        ): AudioSink {
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(TenBandEqualizerProcessor()))
                .build()
        }
    }
}
