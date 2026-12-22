package dev.spotifyrea.app

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.spotifyrea.core.playback.Media3PlaybackEngine
import dev.spotifyrea.core.playback.SleepTimerPolicy
import dev.spotifyrea.core.playback.PlaybackSpeedPolicy
import java.util.concurrent.Executors

class PlaybackService : MediaSessionService() {
    private var playbackEngine: Media3PlaybackEngine? = null
    private var mediaSession: MediaSession? = null
    private var metadataResolver: LocalTrackMetadataResolver? = null
    private lateinit var snapshotStore: PlaybackSnapshotStore
    private var isShuttingDown = false
    private var hasObservedQueue = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sleepTimerPreferences by lazy {
        getSharedPreferences(SLEEP_TIMER_PREFERENCES, MODE_PRIVATE)
    }
    private var sleepTimerDeadlineEpochMs: Long? = null
    private val sleepTimerRunnable = Runnable { checkSleepTimerDeadline() }
    private val playbackPreferences by lazy {
        getSharedPreferences(PLAYBACK_PREFERENCES, MODE_PRIVATE)
    }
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

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            persistPlaybackSpeed(playbackParameters.speed)
        }
    }
    private val snapshotWriter = object : Runnable {
        override fun run() {
            persistPlaybackSnapshot()
            if (!isShuttingDown) mainHandler.postDelayed(this, SNAPSHOT_INTERVAL_MS)
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val connectionBuilder =
                MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            // Timer controls are app-private; external/system controllers retain the
            // default untrusted read-only command set.
            if (!controller.isTrusted) return connectionBuilder.build()

            val timerCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(ACTION_SET_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(ACTION_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(ACTION_GET_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(ACTION_SET_SKIP_SILENCE, Bundle.EMPTY))
                .build()
            return connectionBuilder
                .setAvailableSessionCommands(timerCommands)
                .build()
        }

        override fun onCustomCommand(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val result = when (customCommand.customAction) {
                ACTION_SET_SLEEP_TIMER -> {
                    val durationMs = args.getLong(EXTRA_SLEEP_TIMER_DURATION_MS, -1L)
                    if (setSleepTimer(durationMs)) {
                        SessionResult(
                            SessionResult.RESULT_SUCCESS,
                            Bundle().apply {
                                putLong(EXTRA_SLEEP_TIMER_REMAINING_MS, currentSleepTimerRemainingMs())
                            }
                        )
                    } else {
                        SessionResult(SessionResult.RESULT_INFO_SKIPPED)
                    }
                }
                ACTION_CANCEL_SLEEP_TIMER -> {
                    cancelSleepTimer()
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
                ACTION_GET_SLEEP_TIMER -> {
                    SessionResult(
                        SessionResult.RESULT_SUCCESS,
                        Bundle().apply {
                            putLong(EXTRA_SLEEP_TIMER_REMAINING_MS, currentSleepTimerRemainingMs())
                        }
                    )
                }
                ACTION_SET_SKIP_SILENCE -> {
                    val enabled = args.getBoolean(EXTRA_SKIP_SILENCE_ENABLED, false)
                    if (setSkipSilenceEnabled(enabled)) {
                        SessionResult(
                            SessionResult.RESULT_SUCCESS,
                            Bundle().apply { putBoolean(EXTRA_SKIP_SILENCE_ENABLED, enabled) }
                        )
                    } else {
                        SessionResult(SessionResult.RESULT_INFO_SKIPPED)
                    }
                }
                else -> SessionResult(SessionResult.RESULT_INFO_SKIPPED)
            }
            return Futures.immediateFuture(result)
        }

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
        EqualizerSettingsStore.apply(applicationContext)
        val engine = Media3PlaybackEngine(applicationContext)
        playbackEngine = engine
        metadataResolver = LocalTrackMetadataResolver(applicationContext)
        val player = engine.sessionPlayer
        restorePlaybackSpeed(player)
        restoreSkipSilence(engine)
        player.addListener(metadataListener)
        player.addListener(snapshotListener)
        mediaSession = MediaSession.Builder(this, player).setCallback(sessionCallback).build()
        restoreSleepTimer()
        enrichActiveMediaItem(player.currentMediaItem)
        mainHandler.postDelayed(snapshotWriter, SNAPSHOT_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun restoreSkipSilence(engine: Media3PlaybackEngine) {
        val enabled = playbackPreferences.getBoolean(KEY_SKIP_SILENCE_ENABLED, false)
        runCatching { engine.setSkipSilenceEnabled(enabled) }
    }

    private fun setSkipSilenceEnabled(enabled: Boolean): Boolean {
        val engine = playbackEngine ?: return false
        return runCatching {
            engine.setSkipSilenceEnabled(enabled)
            playbackPreferences.edit().putBoolean(KEY_SKIP_SILENCE_ENABLED, enabled).apply()
            true
        }.getOrDefault(false)
    }

    private fun restorePlaybackSpeed(player: Player) {
        val saved = playbackPreferences.getFloat(KEY_PLAYBACK_SPEED, PlaybackSpeedPolicy.DEFAULT_SPEED)
        val speed = PlaybackSpeedPolicy.normalize(saved) ?: PlaybackSpeedPolicy.DEFAULT_SPEED
        if (player.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) {
            player.setPlaybackSpeed(speed)
        }
    }

    private fun persistPlaybackSpeed(speed: Float) {
        val normalized = PlaybackSpeedPolicy.normalize(speed) ?: return
        playbackPreferences.edit().putFloat(KEY_PLAYBACK_SPEED, normalized).apply()
    }

    private fun setSleepTimer(durationMs: Long): Boolean {
        val deadline = SleepTimerPolicy.deadline(System.currentTimeMillis(), durationMs) ?: return false
        sleepTimerDeadlineEpochMs = deadline
        sleepTimerPreferences.edit().putLong(KEY_SLEEP_TIMER_DEADLINE, deadline).apply()
        scheduleSleepTimerCheck()
        return true
    }

    private fun cancelSleepTimer() {
        sleepTimerHandlerCleanup()
        sleepTimerDeadlineEpochMs = null
        sleepTimerPreferences.edit().remove(KEY_SLEEP_TIMER_DEADLINE).apply()
    }

    private fun restoreSleepTimer() {
        val savedDeadline = sleepTimerPreferences.getLong(KEY_SLEEP_TIMER_DEADLINE, 0L)
        if (savedDeadline <= 0L) return
        sleepTimerDeadlineEpochMs = savedDeadline
        scheduleSleepTimerCheck()
    }

    private fun currentSleepTimerRemainingMs(): Long {
        val deadline = sleepTimerDeadlineEpochMs ?: return 0L
        return SleepTimerPolicy.remainingMs(System.currentTimeMillis(), deadline)
    }

    private fun scheduleSleepTimerCheck() {
        sleepTimerHandlerCleanup()
        val remaining = currentSleepTimerRemainingMs()
        if (remaining <= 0L) {
            finishSleepTimer()
        } else {
            // Re-check at least once a minute so clock corrections do not leave a stale deadline.
            mainHandler.postDelayed(sleepTimerRunnable, minOf(remaining, SLEEP_TIMER_CHECK_INTERVAL_MS))
        }
    }

    private fun checkSleepTimerDeadline() {
        if (sleepTimerDeadlineEpochMs == null || isShuttingDown) return
        if (currentSleepTimerRemainingMs() <= 0L) {
            finishSleepTimer()
        } else {
            scheduleSleepTimerCheck()
        }
    }

    private fun finishSleepTimer() {
        sleepTimerHandlerCleanup()
        sleepTimerDeadlineEpochMs = null
        sleepTimerPreferences.edit().remove(KEY_SLEEP_TIMER_DEADLINE).apply()
        // Pause without clearing the media items so the user can resume the same queue later.
        playbackEngine?.sessionPlayer?.pause()
    }

    private fun sleepTimerHandlerCleanup() {
        mainHandler.removeCallbacks(sleepTimerRunnable)
    }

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
        sleepTimerHandlerCleanup()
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

    internal companion object {
        const val ACTION_SET_SLEEP_TIMER = "dev.spotifyrea.action.SET_SLEEP_TIMER"
        const val ACTION_CANCEL_SLEEP_TIMER = "dev.spotifyrea.action.CANCEL_SLEEP_TIMER"
        const val ACTION_GET_SLEEP_TIMER = "dev.spotifyrea.action.GET_SLEEP_TIMER"
        const val EXTRA_SLEEP_TIMER_DURATION_MS = "sleep_timer_duration_ms"
        const val EXTRA_SLEEP_TIMER_REMAINING_MS = "sleep_timer_remaining_ms"
        const val ACTION_SET_SKIP_SILENCE = "dev.spotifyrea.action.SET_SKIP_SILENCE"
        const val EXTRA_SKIP_SILENCE_ENABLED = "skip_silence_enabled"

        private const val SNAPSHOT_INTERVAL_MS = 5_000L
        private const val SLEEP_TIMER_PREFERENCES = "playback_sleep_timer"
        private const val KEY_SLEEP_TIMER_DEADLINE = "deadline_epoch_ms"
        private const val SLEEP_TIMER_CHECK_INTERVAL_MS = 60_000L
        private const val PLAYBACK_PREFERENCES = "playback_preferences"
        private const val KEY_PLAYBACK_SPEED = "playback_speed"
        private const val KEY_SKIP_SILENCE_ENABLED = "skip_silence_enabled"
    }
}
