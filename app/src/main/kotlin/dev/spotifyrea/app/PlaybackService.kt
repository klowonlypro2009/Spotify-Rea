package dev.spotifyrea.app

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.spotifyrea.core.playback.Media3PlaybackEngine
import java.util.concurrent.Executors

/**
 * Owns the player, media session, and active-item metadata enrichment.
 *
 * Metadata is resolved here rather than in the Activity so notification and
 * lock-screen metadata can still be updated while the UI is in the background.
 */
class PlaybackService : MediaSessionService() {

    private var playbackEngine: Media3PlaybackEngine? = null
    private var mediaSession: MediaSession? = null
    private var metadataResolver: LocalTrackMetadataResolver? = null
    private var isShuttingDown = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val metadataExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "session-track-metadata").apply { isDaemon = true }
    }
    private val pendingMediaIds = mutableSetOf<String>()
    private val resolvedMediaIds = mutableSetOf<String>()

    private val metadataListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            enrichActiveMediaItem(mediaItem)
        }
    }

    override fun onCreate() {
        super.onCreate()

        val engine = Media3PlaybackEngine(applicationContext)
        playbackEngine = engine
        metadataResolver = LocalTrackMetadataResolver(applicationContext)

        val player = engine.sessionPlayer
        player.addListener(metadataListener)
        mediaSession = MediaSession.Builder(this, player).build()
        enrichActiveMediaItem(player.currentMediaItem)
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaSession? = mediaSession

    private fun enrichActiveMediaItem(mediaItem: MediaItem?) {
        val uri = mediaItem?.localConfiguration?.uri ?: return
        val mediaId = mediaItem.mediaId.ifBlank { uri.toString() }
        if (mediaId in resolvedMediaIds || !pendingMediaIds.add(mediaId)) return

        val resolver = metadataResolver ?: run {
            pendingMediaIds.remove(mediaId)
            return
        }
        val fallbackTitle = mediaItem.mediaMetadata.title?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
            ?: "Selected audio"

        metadataExecutor.execute {
            val resolvedMetadata = resolver.resolve(uri, fallbackTitle)
            mainHandler.post {
                pendingMediaIds.remove(mediaId)
                if (isShuttingDown) return@post

                val player = playbackEngine?.sessionPlayer ?: return@post
                val currentIndex = player.currentMediaItemIndex
                if (currentIndex !in 0 until player.mediaItemCount) return@post

                val currentItem = player.getMediaItemAt(currentIndex)
                if (
                    currentItem.mediaId != mediaId ||
                    currentItem.localConfiguration?.uri != uri ||
                    !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                ) {
                    return@post
                }

                resolvedMediaIds.add(mediaId)
                player.replaceMediaItem(
                    currentIndex,
                    currentItem.buildUpon()
                        .setMediaMetadata(resolvedMetadata)
                        .build()
                )
            }
        }
    }

    override fun onDestroy() {
        isShuttingDown = true
        playbackEngine?.sessionPlayer?.removeListener(metadataListener)
        metadataExecutor.shutdownNow()
        pendingMediaIds.clear()
        resolvedMediaIds.clear()
        metadataResolver = null

        mediaSession?.release()
        mediaSession = null

        playbackEngine?.close()
        playbackEngine = null

        super.onDestroy()
    }
}
