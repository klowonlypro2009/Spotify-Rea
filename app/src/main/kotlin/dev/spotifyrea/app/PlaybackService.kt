package dev.spotifyrea.app

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.spotifyrea.core.playback.Media3PlaybackEngine
import java.util.concurrent.Executors

class PlaybackService : MediaSessionService() {
    private var playbackEngine: Media3PlaybackEngine? = null
    private var mediaSession: MediaSession? = null
    private var metadataResolver: LocalTrackMetadataResolver? = null
    private lateinit var snapshotStore: PlaybackSnapshotStore
    private var isShuttingDown = false
    private var hasObservedQueue = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val metadataExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "session-track-metadata").apply { isDaemon = true }
    }
    private val pendingMediaIds = mutableSetOf<String>()
    private val resolvedMediaIds = mutableSetOf<String>()

    private val metadataListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { enrichActiveMediaItem(mediaItem) }
    }
    private val snapshotListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            persistPlaybackSnapshot()
        }
    }
    private val snapshotWriter = object : Runnable {
        override fun run() {
            persistPlaybackSnapshot()
            if (!isShuttingDown) mainHandler.postDelayed(this, SNAPSHOT_INTERVAL_MS)
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = snapshotStore.snapshot() ?: return Futures.immediateFailedFuture(
                IllegalStateException("There is no saved local playback queue")
            )
            val trackMap = LocalLibraryStore(applicationContext).snapshot().tracks.associateBy { it.uri }
            val items = saved.queueUris.mapNotNull { text ->
                val uri = runCatching { Uri.parse(text) }.getOrNull() ?: return@mapNotNull null
                val track = trackMap[text] ?: LocalLibraryTrack(text, uri.lastPathSegment ?: "Selected audio")
                LocalMediaItemFactory.create(uri, track)
            }
            if (items.isEmpty()) return Futures.immediateFailedFuture(
                IllegalStateException("The saved local audio files are unavailable")
            )
            val index = saved.currentIndex.coerceIn(0, items.lastIndex)
            val response = if (isForPlayback) {
                playbackEngine?.sessionPlayer?.let { it.shuffleModeEnabled = saved.shuffleEnabled; it.repeatMode = saved.repeatMode }
                items
            } else listOf(items[index])
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(
                response, if (isForPlayback) index else 0, if (isForPlayback) saved.positionMs else 0L
            ))
        }
    }

    override fun onCreate() {
        super.onCreate()
        snapshotStore = PlaybackSnapshotStore(applicationContext)
        val engine = Media3PlaybackEngine(applicationContext)
        playbackEngine = engine
        metadataResolver = LocalTrackMetadataResolver(applicationContext)
        val player = engine.sessionPlayer
        player.addListener(metadataListener)
        player.addListener(snapshotListener)
        mediaSession = MediaSession.Builder(this, player).setCallback(sessionCallback).build()
        enrichActiveMediaItem(player.currentMediaItem)
        mainHandler.postDelayed(snapshotWriter, SNAPSHOT_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun persistPlaybackSnapshot() {
        val player = playbackEngine?.sessionPlayer ?: return
        // A fresh service starts empty. Preserve the saved queue until this instance
        // has observed a real queue; an empty transition after that is an intentional clear.
        if (player.mediaItemCount == 0) {
            if (hasObservedQueue) snapshotStore.clear()
            hasObservedQueue = false
            return
        }
        hasObservedQueue = true
        val uris = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).localConfiguration?.uri?.toString() }
        if (uris.isEmpty()) return
        val index = player.currentMediaItemIndex.coerceIn(0, uris.lastIndex)
        snapshotStore.save(PlaybackSnapshot(
            uris, index, player.currentPosition.coerceAtLeast(0L),
            player.shuffleModeEnabled, player.repeatMode,
            player.playWhenReady && player.playbackState != Player.STATE_ENDED
        ))
    }

    private fun enrichActiveMediaItem(item: MediaItem?) {
        val uri = item?.localConfiguration?.uri ?: return
        val mediaId = item.mediaId.ifBlank { uri.toString() }
        if (mediaId in resolvedMediaIds || !pendingMediaIds.add(mediaId)) return
        val resolver = metadataResolver ?: run { pendingMediaIds.remove(mediaId); return }
        val fallback = item.mediaMetadata.title?.toString()?.takeIf(String::isNotBlank)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Selected audio"
        metadataExecutor.execute {
            val metadata = resolver.resolve(uri, fallback)
            mainHandler.post {
                pendingMediaIds.remove(mediaId)
                if (isShuttingDown) return@post
                val player = playbackEngine?.sessionPlayer ?: return@post
                val index = player.currentMediaItemIndex
                if (index !in 0 until player.mediaItemCount) return@post
                val current = player.getMediaItemAt(index)
                if (current.mediaId != mediaId || current.localConfiguration?.uri != uri ||
                    !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return@post
                resolvedMediaIds.add(mediaId)
                player.replaceMediaItem(index, current.buildUpon().setMediaMetadata(metadata).build())
            }
        }
    }

    override fun onDestroy() {
        isShuttingDown = true
        persistPlaybackSnapshot()
        mainHandler.removeCallbacks(snapshotWriter)
        playbackEngine?.sessionPlayer?.removeListener(metadataListener)
        playbackEngine?.sessionPlayer?.removeListener(snapshotListener)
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

    private companion object { const val SNAPSHOT_INTERVAL_MS = 5_000L }
}
