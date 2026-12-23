package dev.spotifyrea.app

import android.net.Uri
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.content.Intent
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
import dev.spotifyrea.core.playback.AudioEffectSessionPolicy
import dev.spotifyrea.core.playback.Media3PlaybackEngine
import dev.spotifyrea.core.playback.CrossfadeTransitionCoordinator
import dev.spotifyrea.core.playback.SleepTimerPolicy
import dev.spotifyrea.core.playback.PlaybackSpeedPolicy
import dev.spotifyrea.core.playback.PlaybackQueueRestorePolicy
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var playbackEngine: Media3PlaybackEngine? = null
    private var crossfadeCoordinator: CrossfadeTransitionCoordinator? = null
    private var mediaSession: MediaSession? = null
    private var metadataResolver: LocalTrackMetadataResolver? = null
    private lateinit var snapshotStore: PlaybackSnapshotStore
    private var isShuttingDown = false
    private var hasObservedQueue = false
    private var pendingResumeSmartShuffle = false
    private var pendingResumeShuffleOrder: IntArray? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioEffectSessionPolicy = AudioEffectSessionPolicy()
    private var currentAudioSessionId = 0
    private val sleepTimerPreferences by lazy {
        getSharedPreferences(SLEEP_TIMER_PREFERENCES, MODE_PRIVATE)
    }
    private var sleepTimerDeadlineEpochMs: Long? = null
    private var sleepTimerEndTrackMediaId: String? = null
    private var sleepTimerEndTrackArmedInCurrentSession = false
    private val sleepTimerRunnable = Runnable { checkSleepTimerDeadline() }
    private val sleepTimerEndTrackRunnable = Runnable { checkSleepTimerEndTrack() }
    private val playbackPreferences by lazy {
        getSharedPreferences(PLAYBACK_PREFERENCES, MODE_PRIVATE)
    }
    private val metadataExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "session-track-metadata").apply { isDaemon = true }
    }
    private val pendingMediaIds = mutableSetOf<String>()
    private val resolvedMediaIds = mutableSetOf<String>()

    private val metadataListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            handleSleepTimerMediaTransition(mediaItem, reason)
            enrichActiveMediaItem(mediaItem)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && sleepTimerEndTrackMediaId != null) {
                if (sleepTimerEndTrackArmedInCurrentSession) finishSleepTimer() else cancelSleepTimer()
            }
        }
    }
    private val audioEffectSessionListener = object : Player.Listener {
        @OptIn(UnstableApi::class)
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            currentAudioSessionId = audioSessionId.takeIf { it > 0 } ?: 0
            publishAudioEffectSessionActions(
                audioEffectSessionPolicy.onAudioSessionIdChanged(audioSessionId)
            )
            playbackEngine?.sessionPlayer?.let(::updateAudioEffectSessionPlaybackState)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            playbackEngine?.sessionPlayer?.let(::updateAudioEffectSessionPlaybackState)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            playbackEngine?.sessionPlayer?.let(::updateAudioEffectSessionPlaybackState)
        }
    }

    private val snapshotListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (pendingResumeSmartShuffle && player.mediaItemCount > 0) {
                pendingResumeSmartShuffle = false
                val restoredOrder = pendingResumeShuffleOrder
                pendingResumeShuffleOrder = null
                playbackEngine?.setSmartShuffleEnabled(true, restoredOrder)
            }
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
                .add(SessionCommand(ACTION_SET_SLEEP_TIMER_END_OF_TRACK, Bundle.EMPTY))
                .add(SessionCommand(ACTION_SET_SKIP_SILENCE, Bundle.EMPTY))
                .add(SessionCommand(ACTION_SET_NEXT_ITEM_PRELOADING, Bundle.EMPTY))
                .add(SessionCommand(ACTION_SET_CROSSFADE, Bundle.EMPTY))
                .add(SessionCommand(ACTION_SET_SMART_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(ACTION_GET_PLAYBACK_STATS, Bundle.EMPTY))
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
                ACTION_SET_SLEEP_TIMER_END_OF_TRACK -> {
                    if (setSleepTimerAtEndOfTrack()) {
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    } else {
                        SessionResult(SessionResult.RESULT_INFO_SKIPPED)
                    }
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
                ACTION_SET_NEXT_ITEM_PRELOADING -> {
                    val enabled = args.getBoolean(EXTRA_NEXT_ITEM_PRELOADING_ENABLED, false)
                    if (setNextItemPreloadingEnabled(enabled)) {
                        SessionResult(
                            SessionResult.RESULT_SUCCESS,
                            Bundle().apply { putBoolean(EXTRA_NEXT_ITEM_PRELOADING_ENABLED, enabled) }
                        )
                    } else {
                        SessionResult(SessionResult.RESULT_INFO_SKIPPED)
                    }
                }
                ACTION_SET_CROSSFADE -> {
                    val enabled = args.getBoolean(EXTRA_CROSSFADE_ENABLED, false)
                    val durationMs = args.getLong(EXTRA_CROSSFADE_DURATION_MS, DEFAULT_CROSSFADE_DURATION_MS)
                    if (setCrossfade(enabled, durationMs)) {
                        SessionResult(
                            SessionResult.RESULT_SUCCESS,
                            Bundle().apply {
                                putBoolean(EXTRA_CROSSFADE_ENABLED, enabled)
                                putLong(EXTRA_CROSSFADE_DURATION_MS, durationMs)
                            }
                        )
                    } else {
                        SessionResult(SessionResult.RESULT_INFO_SKIPPED)
                    }
                }
                ACTION_SET_SMART_SHUFFLE -> {
                    val enabled = args.getBoolean(EXTRA_SMART_SHUFFLE_ENABLED, false)
                    val engine = playbackEngine
                    if (engine != null && (!enabled || engine.sessionPlayer.mediaItemCount > 0)) {
                        pendingResumeSmartShuffle = false
                        pendingResumeShuffleOrder = null
                        engine.setSmartShuffleEnabled(enabled, args.getIntArray(EXTRA_SMART_SHUFFLE_ORDER))
                        SessionResult(
                            SessionResult.RESULT_SUCCESS,
                            Bundle().apply { putBoolean(EXTRA_SMART_SHUFFLE_ENABLED, enabled) }
                        )
                    } else {
                        SessionResult(SessionResult.RESULT_INFO_SKIPPED)
                    }
                }
                ACTION_GET_PLAYBACK_STATS -> SessionResult(SessionResult.RESULT_SUCCESS, buildPlaybackStats())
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
            val indexedItems = saved.queueUris.mapIndexedNotNull { oldIndex, text ->
                val uri = runCatching { Uri.parse(text) }.getOrNull() ?: return@mapIndexedNotNull null
                val track = trackMap[text] ?: LocalLibraryTrack(text, uri.lastPathSegment ?: "Selected audio")
                oldIndex to LocalMediaItemFactory.create(uri, track)
            }
            val items = indexedItems.map { it.second }
            if (items.isEmpty()) return Futures.immediateFailedFuture(
                IllegalStateException("The saved local audio files are unavailable")
            )
            val restorePlan = PlaybackQueueRestorePolicy.create(
                originalQueueSize = saved.queueUris.size,
                restoredOriginalIndexes = indexedItems.map { it.first },
                savedCurrentIndex = saved.currentIndex,
                savedPositionMs = saved.positionMs,
                shuffleEnabled = saved.shuffleEnabled,
                savedShuffleOrder = saved.shuffleOrder
            ) ?: return Futures.immediateFailedFuture(
                IllegalStateException("The saved local playback queue could not be restored")
            )
            val restoredCurrentIndex = restorePlan.currentIndex
            val restoredOrder = restorePlan.shuffleOrder
            val response = if (isForPlayback) {
                pendingResumeSmartShuffle = saved.shuffleEnabled
                pendingResumeShuffleOrder = if (saved.shuffleEnabled) restoredOrder else null
                playbackEngine?.sessionPlayer?.let {
                    // Restore the saved traversal only after the restored queue exists.
                    it.shuffleModeEnabled = false
                    it.repeatMode = saved.repeatMode
                }
                items
            } else listOf(items[restoredCurrentIndex])
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(
                response,
                if (isForPlayback) restoredCurrentIndex else 0,
                if (isForPlayback) restorePlan.positionMs else 0L
            ))
        }
    }

    override fun onCreate() {
        super.onCreate()
        snapshotStore = PlaybackSnapshotStore(applicationContext)
        EqualizerSettingsStore.apply(applicationContext)
        val engine = Media3PlaybackEngine(applicationContext)
        playbackEngine = engine
        crossfadeCoordinator = CrossfadeTransitionCoordinator(
            context = applicationContext,
            pair = engine.crossfadePair,
            enabled = {
                playbackPreferences.getBoolean(KEY_CROSSFADE_ENABLED, false) &&
                    sleepTimerEndTrackMediaId == null
            },
            configuredDurationMs = {
                playbackPreferences.getLong(KEY_CROSSFADE_DURATION_MS, DEFAULT_CROSSFADE_DURATION_MS)
            }
        ).also { it.start() }
        metadataResolver = LocalTrackMetadataResolver(applicationContext)
        val player = engine.sessionPlayer
        restorePlaybackSpeed(player)
        restoreSkipSilence(engine)
        restoreNextItemPreloading(engine)
        player.addListener(metadataListener)
        player.addListener(snapshotListener)
        player.addListener(audioEffectSessionListener)
        mediaSession = MediaSession.Builder(this, player).setCallback(sessionCallback).build()
        restoreSleepTimer()
        enrichActiveMediaItem(player.currentMediaItem)
        mainHandler.postDelayed(snapshotWriter, SNAPSHOT_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun updateAudioEffectSessionPlaybackState(player: Player) {
        // Open during buffering once play is requested, so compatible effects are ready
        // before audio starts. Keep the session open across brief buffering transitions.
        val active = player.playWhenReady &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED
        publishAudioEffectSessionActions(
            audioEffectSessionPolicy.onPlaybackActiveChanged(active)
        )
    }

    private fun publishAudioEffectSessionActions(actions: List<AudioEffectSessionPolicy.Action>) {
        actions.forEach { action ->
            val opening = action.type == AudioEffectSessionPolicy.ActionType.OPEN
            val intent = Intent(
                if (opening) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
                else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
            )
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, action.audioSessionId)
            if (opening) {
                intent.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
            // An optional system effect controller must never be able to interrupt playback.
            runCatching { sendBroadcast(intent) }
        }
    }

    private fun buildPlaybackStats(): Bundle {
        val player = playbackEngine?.sessionPlayer
        val result = Bundle().apply { putBoolean(STATS_AVAILABLE, player != null) }
        if (player == null) return result
        currentAudioSessionId.takeIf { it > 0 }?.let {
            result.putInt(STATS_AUDIO_SESSION_ID, it)
        }

        val uri = player.currentMediaItem?.localConfiguration?.uri
        result.putString(STATS_SOURCE, when (uri?.scheme) {
            "content" -> "Android document URI"
            "file" -> "Local file URI"
            null -> "No current media item"
            else -> "Media URI (${uri.scheme})"
        })

        playbackEngine?.audioUnderrunSnapshot()?.let { underruns ->
            result.putLong(STATS_AUDIO_UNDERRUN_COUNT, underruns.totalCount)
            underruns.lastBufferSizeBytes?.let {
                result.putInt(STATS_AUDIO_UNDERRUN_BUFFER_BYTES, it)
            }
            underruns.lastBufferDurationMs?.let {
                result.putLong(STATS_AUDIO_UNDERRUN_BUFFER_MS, it)
            }
            underruns.lastElapsedSinceLastFeedMs?.let {
                result.putLong(STATS_AUDIO_UNDERRUN_SINCE_FEED_MS, it)
            }
        }

        val format = runCatching { playbackEngine?.audioFormat() }.getOrNull()
        format?.let { audio ->
            audio.sampleMimeType?.let { result.putString(STATS_MIME, it) }
            audio.containerMimeType?.let { result.putString(STATS_CONTAINER, it) }
            audio.codecs?.let { result.putString(STATS_CODECS, it) }
            audio.sampleRate.takeIf { it > 0 }?.let { result.putInt(STATS_SAMPLE_RATE_HZ, it) }
            audio.channelCount.takeIf { it > 0 }?.let { result.putInt(STATS_CHANNEL_COUNT, it) }
            audio.pcmEncoding.takeIf { it > 0 }?.let { result.putInt(STATS_PCM_ENCODING, it) }
            audio.bitrate.takeIf { it > 0 }?.let { result.putInt(STATS_BITRATE_BPS, it) }
            audio.averageBitrate.takeIf { it > 0 }?.let { result.putInt(STATS_AVERAGE_BITRATE_BPS, it) }
            audio.peakBitrate.takeIf { it > 0 }?.let { result.putInt(STATS_PEAK_BITRATE_BPS, it) }
        }

        result.putLong(STATS_BUFFERED_AHEAD_MS,
            (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L))
        result.putBoolean(STATS_SEEKABLE, player.isCurrentMediaItemSeekable)
        result.putBoolean(STATS_LIVE, player.isCurrentMediaItemLive)
        result.putString(STATS_PLAYER_STATE, when (player.playbackState) {
            Player.STATE_IDLE -> "Idle"
            Player.STATE_BUFFERING -> "Buffering"
            Player.STATE_READY -> if (player.isPlaying) "Playing" else "Ready / paused"
            Player.STATE_ENDED -> "Ended"
            else -> "Unknown (${player.playbackState})"
        })
        result.putFloat(STATS_SPEED, player.playbackParameters.speed)
        result.putBoolean(STATS_SKIP_SILENCE,
            runCatching { playbackEngine?.isSkipSilenceEnabled() == true }.getOrDefault(false))
        result.putBoolean(STATS_EQUALIZER_ENABLED, EqualizerSettingsStore.snapshot(applicationContext).enabled)

        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val outputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .mapNotNull(::describeConnectedOutput).distinct().take(5).joinToString(" · ")
        }.getOrDefault("")
        if (outputs.isNotBlank()) result.putString(STATS_CONNECTED_OUTPUTS, outputs)
        audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            ?.toIntOrNull()?.takeIf { it > 0 }
            ?.let { result.putInt(STATS_MIXER_SAMPLE_RATE_HZ, it) }
        return result
    }

    private fun describeConnectedOutput(device: AudioDeviceInfo): String? {
        val kind = when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog line out"
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital line out"
            else -> "Output device ${device.type}"
        }
        val name = runCatching { device.productName?.toString()?.trim().orEmpty() }.getOrDefault("")
        return if (name.isBlank() || name.equals(kind, ignoreCase = true)) kind else "$kind ($name)"
    }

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

    private fun restoreNextItemPreloading(engine: Media3PlaybackEngine) {
        val enabled = playbackPreferences.getBoolean(KEY_NEXT_ITEM_PRELOADING_ENABLED, false)
        runCatching { engine.setNextItemPreloadingEnabled(enabled) }
    }

    private fun setNextItemPreloadingEnabled(enabled: Boolean): Boolean {
        val engine = playbackEngine ?: return false
        return runCatching {
            engine.setNextItemPreloadingEnabled(enabled)
            playbackPreferences.edit().putBoolean(KEY_NEXT_ITEM_PRELOADING_ENABLED, enabled).apply()
            true
        }.getOrDefault(false)
    }

    private fun setCrossfade(enabled: Boolean, durationMs: Long): Boolean {
        if (durationMs !in 1_000L..10_000L) return false
        val coordinator = crossfadeCoordinator ?: return false
        return runCatching {
            playbackPreferences.edit()
                .putBoolean(KEY_CROSSFADE_ENABLED, enabled)
                .putLong(KEY_CROSSFADE_DURATION_MS, durationMs)
                .apply()
            coordinator.onQueueChanged()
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
        sleepTimerHandlerCleanup()
        sleepTimerEndTrackMediaId = null
        sleepTimerEndTrackArmedInCurrentSession = false
        sleepTimerDeadlineEpochMs = deadline
        sleepTimerPreferences.edit()
            .remove(KEY_SLEEP_TIMER_END_TRACK_ID)
            .putLong(KEY_SLEEP_TIMER_DEADLINE, deadline)
            .apply()
        scheduleSleepTimerCheck()
        return true
    }

    private fun setSleepTimerAtEndOfTrack(): Boolean {
        val player = playbackEngine?.sessionPlayer ?: return false
        val mediaId = player.currentMediaItem?.mediaId?.takeIf(String::isNotBlank) ?: return false
        sleepTimerHandlerCleanup()
        sleepTimerDeadlineEpochMs = null
        sleepTimerEndTrackMediaId = mediaId
        sleepTimerEndTrackArmedInCurrentSession = true
        sleepTimerPreferences.edit()
            .remove(KEY_SLEEP_TIMER_DEADLINE)
            .putString(KEY_SLEEP_TIMER_END_TRACK_ID, mediaId)
            .apply()
        scheduleSleepTimerEndTrackCheck()
        crossfadeCoordinator?.onQueueChanged()
        return true
    }

    private fun cancelSleepTimer() {
        sleepTimerHandlerCleanup()
        sleepTimerDeadlineEpochMs = null
        sleepTimerEndTrackMediaId = null
        sleepTimerEndTrackArmedInCurrentSession = false
        sleepTimerPreferences.edit()
            .remove(KEY_SLEEP_TIMER_DEADLINE)
            .remove(KEY_SLEEP_TIMER_END_TRACK_ID)
            .apply()
        crossfadeCoordinator?.onQueueChanged()
    }

    private fun restoreSleepTimer() {
        val endTrackId = sleepTimerPreferences.getString(KEY_SLEEP_TIMER_END_TRACK_ID, null)
        if (!endTrackId.isNullOrBlank()) {
            sleepTimerEndTrackMediaId = endTrackId
            sleepTimerEndTrackArmedInCurrentSession = false
            // Wait for MediaSession playback resumption to restore the original item.
            return
        }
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

    private fun scheduleSleepTimerEndTrackCheck() {
        mainHandler.removeCallbacks(sleepTimerEndTrackRunnable)
        if (sleepTimerEndTrackMediaId != null) {
            mainHandler.postDelayed(sleepTimerEndTrackRunnable, END_TRACK_CHECK_INTERVAL_MS)
        }
    }

    private fun checkSleepTimerEndTrack() {
        val targetId = sleepTimerEndTrackMediaId ?: return
        if (isShuttingDown) return
        val player = playbackEngine?.sessionPlayer ?: return
        val current = player.currentMediaItem
        if (current == null || current.mediaId != targetId) {
            if (sleepTimerEndTrackArmedInCurrentSession) finishSleepTimer() else cancelSleepTimer()
            return
        }
        if (player.playbackState == Player.STATE_ENDED) {
            finishSleepTimer()
            return
        }
        val durationMs = player.duration
        if (player.isPlaying && durationMs > 0L &&
            durationMs - player.currentPosition <= END_TRACK_FINAL_WINDOW_MS
        ) {
            finishSleepTimer()
            return
        }
        scheduleSleepTimerEndTrackCheck()
    }

    private fun handleSleepTimerMediaTransition(mediaItem: MediaItem?, reason: Int) {
        val targetId = sleepTimerEndTrackMediaId ?: return
        if (mediaItem == null) return
        if (mediaItem.mediaId == targetId) {
            sleepTimerEndTrackArmedInCurrentSession = true
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) finishSleepTimer()
            else scheduleSleepTimerEndTrackCheck()
        } else if (sleepTimerEndTrackArmedInCurrentSession) {
            // Pause in the transition callback so the following item does not continue.
            finishSleepTimer()
        } else {
            // The saved track was not restored after a service recreation; don't pause a new song.
            cancelSleepTimer()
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
        sleepTimerEndTrackMediaId = null
        sleepTimerEndTrackArmedInCurrentSession = false
        sleepTimerPreferences.edit()
            .remove(KEY_SLEEP_TIMER_DEADLINE)
            .remove(KEY_SLEEP_TIMER_END_TRACK_ID)
            .apply()
        // Pause without clearing the media items so the user can resume the same queue later.
        playbackEngine?.sessionPlayer?.pause()
    }

    private fun sleepTimerHandlerCleanup() {
        mainHandler.removeCallbacks(sleepTimerRunnable)
        mainHandler.removeCallbacks(sleepTimerEndTrackRunnable)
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
        // Radio Browser streams are user-selected network sources, not local library
        // documents. Never serialize them into the local-file playback snapshot; retain
        // the previous local queue snapshot independently when switching to live radio.
        if ((0 until player.mediaItemCount).any {
                val mediaId = player.getMediaItemAt(it).mediaId
                mediaId.startsWith("radio:") || mediaId.startsWith("remote:")
            }) {
            hasObservedQueue = false
            return
        }
        hasObservedQueue = true
        val uris = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).localConfiguration?.uri?.toString() }
        if (uris.isEmpty()) return
        val index = player.currentMediaItemIndex.coerceIn(0, uris.lastIndex)
        val shuffleOrder = if (player.shuffleModeEnabled) {
            playbackEngine?.currentSmartShuffleOrder()?.toList()
        } else null
        snapshotStore.save(PlaybackSnapshot(
            uris, index, player.currentPosition.coerceAtLeast(0L),
            player.shuffleModeEnabled, player.repeatMode,
            player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            shuffleOrder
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
        playbackEngine?.sessionPlayer?.let { player ->
            player.removeListener(metadataListener)
            player.removeListener(snapshotListener)
            player.removeListener(audioEffectSessionListener)
        }
        publishAudioEffectSessionActions(audioEffectSessionPolicy.close())
        currentAudioSessionId = 0
        metadataExecutor.shutdownNow()
        pendingMediaIds.clear()
        resolvedMediaIds.clear()
        metadataResolver = null
        // Stop coordinator callbacks and detach the pair command/focus bridge while both
        // concrete ExoPlayers are still alive. MediaSession release delegates to the active
        // player, so doing this in the opposite order would make coordinator cleanup touch a
        // released ExoPlayer.
        crossfadeCoordinator?.close()
        crossfadeCoordinator = null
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
        const val ACTION_SET_SLEEP_TIMER_END_OF_TRACK = "dev.spotifyrea.action.SET_SLEEP_TIMER_END_OF_TRACK"
        const val EXTRA_SLEEP_TIMER_DURATION_MS = "sleep_timer_duration_ms"
        const val EXTRA_SLEEP_TIMER_REMAINING_MS = "sleep_timer_remaining_ms"
        const val ACTION_SET_SKIP_SILENCE = "dev.spotifyrea.action.SET_SKIP_SILENCE"
        const val EXTRA_SKIP_SILENCE_ENABLED = "skip_silence_enabled"
        const val ACTION_SET_NEXT_ITEM_PRELOADING = "dev.spotifyrea.action.SET_NEXT_ITEM_PRELOADING"
        const val EXTRA_NEXT_ITEM_PRELOADING_ENABLED = "next_item_preloading_enabled"
        const val ACTION_SET_CROSSFADE = "dev.spotifyrea.action.SET_CROSSFADE"
        const val EXTRA_CROSSFADE_ENABLED = "crossfade_enabled"
        const val EXTRA_CROSSFADE_DURATION_MS = "crossfade_duration_ms"
        const val ACTION_SET_SMART_SHUFFLE = "dev.spotifyrea.action.SET_SMART_SHUFFLE"
        const val EXTRA_SMART_SHUFFLE_ENABLED = "smart_shuffle_enabled"
        const val EXTRA_SMART_SHUFFLE_ORDER = "smart_shuffle_order"
        const val ACTION_GET_PLAYBACK_STATS = "dev.spotifyrea.action.GET_PLAYBACK_STATS"

        private const val STATS_AVAILABLE = "stats_available"
        private const val STATS_AUDIO_SESSION_ID = "stats_audio_session_id"
        private const val STATS_AUDIO_UNDERRUN_COUNT = "stats_audio_underrun_count"
        private const val STATS_AUDIO_UNDERRUN_BUFFER_BYTES = "stats_audio_underrun_buffer_bytes"
        private const val STATS_AUDIO_UNDERRUN_BUFFER_MS = "stats_audio_underrun_buffer_ms"
        private const val STATS_AUDIO_UNDERRUN_SINCE_FEED_MS = "stats_audio_underrun_since_feed_ms"
        private const val STATS_SOURCE = "stats_source"
        private const val STATS_MIME = "stats_mime"
        private const val STATS_CONTAINER = "stats_container"
        private const val STATS_CODECS = "stats_codecs"
        private const val STATS_SAMPLE_RATE_HZ = "stats_sample_rate_hz"
        private const val STATS_CHANNEL_COUNT = "stats_channel_count"
        private const val STATS_PCM_ENCODING = "stats_pcm_encoding"
        private const val STATS_BITRATE_BPS = "stats_bitrate_bps"
        private const val STATS_AVERAGE_BITRATE_BPS = "stats_average_bitrate_bps"
        private const val STATS_PEAK_BITRATE_BPS = "stats_peak_bitrate_bps"
        private const val STATS_BUFFERED_AHEAD_MS = "stats_buffered_ahead_ms"
        private const val STATS_SEEKABLE = "stats_seekable"
        private const val STATS_LIVE = "stats_live"
        private const val STATS_PLAYER_STATE = "stats_player_state"
        private const val STATS_SPEED = "stats_speed"
        private const val STATS_SKIP_SILENCE = "stats_skip_silence"
        private const val STATS_EQUALIZER_ENABLED = "stats_equalizer_enabled"
        private const val STATS_CONNECTED_OUTPUTS = "stats_connected_outputs"
        private const val STATS_MIXER_SAMPLE_RATE_HZ = "stats_mixer_sample_rate_hz"

        private const val SNAPSHOT_INTERVAL_MS = 5_000L
        private const val SLEEP_TIMER_PREFERENCES = "playback_sleep_timer"
        private const val KEY_SLEEP_TIMER_DEADLINE = "deadline_epoch_ms"
        private const val KEY_SLEEP_TIMER_END_TRACK_ID = "end_track_media_id"
        private const val SLEEP_TIMER_CHECK_INTERVAL_MS = 60_000L
        private const val END_TRACK_CHECK_INTERVAL_MS = 250L
        private const val END_TRACK_FINAL_WINDOW_MS = 250L
        private const val PLAYBACK_PREFERENCES = "playback_preferences"
        private const val KEY_PLAYBACK_SPEED = "playback_speed"
        private const val KEY_SKIP_SILENCE_ENABLED = "skip_silence_enabled"
        private const val KEY_NEXT_ITEM_PRELOADING_ENABLED = "next_item_preloading_enabled"
        private const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        private const val KEY_CROSSFADE_DURATION_MS = "crossfade_duration_ms"
        private const val DEFAULT_CROSSFADE_DURATION_MS = 5_000L
    }
}
