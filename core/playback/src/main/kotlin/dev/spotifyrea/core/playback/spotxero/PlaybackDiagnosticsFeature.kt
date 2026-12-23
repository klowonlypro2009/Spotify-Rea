package dev.spotifyrea.core.playback.spotxero

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Collects bounded, process-local playback diagnostics from the app-owned Player.
 *
 * No track URI, title, artist, or user content is retained. Counters are safe to
 * read from UI/service threads and listener callbacks are detached on shutdown.
 */
class PlaybackDiagnosticsFeature(
    private val player: Player
) : ModuleFeature {
    override val id: String = CAPABILITY_ID

    private val playbackStateChanges = AtomicLong()
    private val playingStateChanges = AtomicLong()
    private val mediaItemTransitions = AtomicLong()
    private val playerErrors = AtomicLong()
    private val lastErrorMessage = AtomicReference<String?>(null)

    @Volatile
    private var initialized = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            playbackStateChanges.incrementAndGet()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playingStateChanges.incrementAndGet()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItemTransitions.incrementAndGet()
        }

        override fun onPlayerError(error: PlaybackException) {
            playerErrors.incrementAndGet()
            lastErrorMessage.set(error.message?.take(MAX_ERROR_MESSAGE_LENGTH))
        }
    }

    @Synchronized
    override fun initialize() {
        check(!initialized) { "Playback diagnostics are already initialized" }
        player.addListener(listener)
        initialized = true
    }

    @Synchronized
    override fun shutdown() {
        if (!initialized) return
        player.removeListener(listener)
        initialized = false
    }

    fun snapshot(): Snapshot = Snapshot(
        playbackStateChanges = playbackStateChanges.get(),
        playingStateChanges = playingStateChanges.get(),
        mediaItemTransitions = mediaItemTransitions.get(),
        playerErrors = playerErrors.get(),
        lastErrorMessage = lastErrorMessage.get()
    )

    data class Snapshot(
        val playbackStateChanges: Long,
        val playingStateChanges: Long,
        val mediaItemTransitions: Long,
        val playerErrors: Long,
        val lastErrorMessage: String?
    )

    private companion object {
        const val CAPABILITY_ID = "playback.diagnostics"
        const val MAX_ERROR_MESSAGE_LENGTH = 240
    }
}
