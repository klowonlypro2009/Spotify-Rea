package dev.spotifyrea.core.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Android adapter for [CrossfadeAudioFocusPolicy].
 *
 * One controller owns exactly one reusable AudioFocusRequest for the whole future player pair.
 * Both ExoPlayers must be built/configured with handleAudioFocus=false. Call [requestPlayback]
 * from the MediaSession/service play path immediately before starting playback, and route emitted
 * player-pair commands through [onCommands] on [playerHandler]'s looper.
 *
 * This adapter opts into Android's automatic app-wide ducking. Android ducks all active players
 * belonging to this app and restores them without a duck callback, so this adapter deliberately
 * does not also apply the policy's manual SetDucked command for AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK.
 */
class CrossfadeAudioFocusController(
    context: Context,
    private val playerHandler: Handler = Handler(Looper.getMainLooper()),
    private val onCommands: (CrossfadeAudioFocusPolicy.Command) -> Unit
) : AutoCloseable {

    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val policy = CrossfadeAudioFocusPolicy()
    private var closed = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        checkPlayerLooper()
        if (!closed) handleFocusChange(focusChange)
    }

    /**
     * Reuse this exact request instance for both requestAudioFocus and abandonAudioFocusRequest.
     * API 26+ is guaranteed by the playback module's minSdk.
     */
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAcceptsDelayedFocusGain(true)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(focusChangeListener, playerHandler)
        .build()

    val snapshot: CrossfadeAudioFocusPolicy.Snapshot
        get() = policy.snapshot

    /**
     * Records play intent and requests focus if no request is already pending/granted.
     *
     * A delayed result does not start the players; they start only after a later focus-gain
     * callback. Invoke this from the MediaSession's play path, not during service construction.
     */
    fun requestPlayback() {
        checkActiveAndOnPlayerLooper()
        dispatch(policy.play())
    }

    /** Pauses both players and abandons focus when a request is pending or currently held. */
    fun pausePlayback() {
        checkActiveAndOnPlayerLooper()
        dispatch(policy.pause())
    }

    /** Stops both players and abandons focus using the same cleanup semantics as pause. */
    fun stopPlayback() {
        checkActiveAndOnPlayerLooper()
        dispatch(policy.stop())
    }

    override fun close() {
        if (closed) return
        checkPlayerLooper()
        dispatch(policy.stop())
        closed = true
    }

    private fun handleFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                dispatch(policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN))
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                dispatch(policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS))
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                dispatch(policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT))
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // With willPauseWhenDucked=false, Android 8+ performs automatic ducking for all
                // active players in this app and normally sends no callback. Ignore this callback
                // defensively rather than applying a second manual attenuation on top.
            }
        }
    }

    /**
     * Executes focus-system commands internally and forwards player-pair commands to the owner.
     * Iteration preserves policy command order, including restoring state before abandoning focus.
     */
    private fun dispatch(commands: List<CrossfadeAudioFocusPolicy.Command>) {
        for (command in commands) {
            when (command) {
                CrossfadeAudioFocusPolicy.Command.RequestFocus -> {
                    val requestResult = audioManager.requestAudioFocus(focusRequest)
                    val policyResult = when (requestResult) {
                        AudioManager.AUDIOFOCUS_REQUEST_GRANTED ->
                            CrossfadeAudioFocusPolicy.RequestResult.GRANTED
                        AudioManager.AUDIOFOCUS_REQUEST_DELAYED ->
                            CrossfadeAudioFocusPolicy.RequestResult.DELAYED
                        else -> CrossfadeAudioFocusPolicy.RequestResult.FAILED
                    }
                    dispatch(policy.onRequestResult(policyResult))
                }
                CrossfadeAudioFocusPolicy.Command.AbandonFocus -> {
                    audioManager.abandonAudioFocusRequest(focusRequest)
                }
                else -> onCommands(command)
            }
        }
    }

    private fun checkActiveAndOnPlayerLooper() {
        check(!closed) { "CrossfadeAudioFocusController has already been closed" }
        checkPlayerLooper()
    }

    private fun checkPlayerLooper() {
        check(Looper.myLooper() == playerHandler.looper) {
            "Crossfade audio focus must be accessed on the player handler looper"
        }
    }
}
