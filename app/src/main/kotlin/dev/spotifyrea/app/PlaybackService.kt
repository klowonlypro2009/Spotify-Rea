package dev.spotifyrea.app

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.spotifyrea.core.playback.Media3PlaybackEngine

/**
 * Owns the single playback engine and media session for the application.
 *
 * The activity connects through MediaController and can be destroyed while
 * playback continues in this service.
 */
class PlaybackService : MediaSessionService() {

    private var playbackEngine: Media3PlaybackEngine? = null
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val engine = Media3PlaybackEngine(applicationContext)
        playbackEngine = engine

        mediaSession = MediaSession.Builder(this, engine.sessionPlayer)
            .build()
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaSession? = mediaSession

    override fun onDestroy() {
        // Release the player and the session in the service lifecycle.
        playbackEngine?.close()
        playbackEngine = null

        mediaSession?.release()
        mediaSession = null

        super.onDestroy()
    }
}
