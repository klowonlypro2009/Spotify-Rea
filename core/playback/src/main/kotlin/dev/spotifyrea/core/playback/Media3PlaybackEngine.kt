package dev.spotifyrea.core.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * Small Media3 adapter for the first playback-core milestone.
 *
 * The caller owns this object and must release it when its playback owner is
 * destroyed. Calls should be made on the player's application looper (the
 * main looper by default). PlaybackService owns this engine and exposes the
 * Player interface to MediaSession for background playback.
 */
@OptIn(UnstableApi::class)
class Media3PlaybackEngine(context: Context) : AutoCloseable {

    @OptIn(UnstableApi::class)
    val crossfadePair: CrossfadeExoPlayerPair = CrossfadeExoPlayerPair(context.applicationContext)

    /** Current concrete foreground player; it changes when the pair promotes its incoming source. */
    private val player: ExoPlayer
        get() = crossfadePair.activePlayer

    /**
     * Player interface used by MediaSession. The service remains the owner
     * and must release this engine when its lifecycle ends.
     */
    val sessionPlayer: Player
        get() {
            checkActive()
            return crossfadePair.sessionPlayer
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

    private val audioUnderrunTracker = AudioUnderrunTracker()

    @OptIn(UnstableApi::class)
    private val analyticsListener = object : AnalyticsListener {
        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long
        ) {
            audioUnderrunTracker.record(
                bufferSizeBytes = bufferSize,
                bufferDurationMs = bufferSizeMs,
                elapsedSinceLastFeedMs = elapsedSinceLastFeedMs
            )
        }
    }

    private var listener: PlaybackStateListener? = null
    private var terminalFailure: PlaybackState.Failed? = null
    private var released = false
    private var smartShuffleOrderIndices: IntArray? = null
    private var nextItemPreloadingEnabled = false
    private var lastObservedQueueIds: List<String> = emptyList()

    var state: PlaybackState = PlaybackState.Idle
        private set

    val currentPositionMs: Long
        get() {
            checkActive()
            return player.currentPosition.coerceAtLeast(0L)
        }

    val durationMs: Long?
        get() {
            checkActive()
            return player.duration.takeIf { it != C.TIME_UNSET && it >= 0L }
        }

    private val playerListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val queueIds = currentQueueMediaIds()
            if (queueIds == lastObservedQueueIds) return
            lastObservedQueueIds = queueIds
            if (player.shuffleModeEnabled && queueIds.isNotEmpty()) {
                // A queue edit invalidates saved indexes, so begin a fresh complete cycle.
                setSmartShuffleEnabled(true)
            } else {
                smartShuffleOrderIndices = null
            }
            applyNextItemPreloading()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!shuffleModeEnabled) {
                smartShuffleOrderIndices = null
            } else if (smartShuffleOrderIndices == null && player.mediaItemCount > 0) {
                // Keep shuffle initiated by a trusted external controller on the same policy.
                setSmartShuffleEnabled(true)
            }
            applyNextItemPreloading()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            applyNextItemPreloading()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            publishPlayerState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            publishPlayerState()
        }

        override fun onPlayerError(error: PlaybackException) {
            val failure = PlaybackState.Failed(
                message = error.message ?: "Playback failed",
                errorCode = error.errorCode
            )
            terminalFailure = failure
            publish(failure)
        }
    }

    init {
        crossfadePair.sessionPlayer.addListener(playerListener)
        crossfadePair.activePlayer.addAnalyticsListener(analyticsListener)
        crossfadePair.standbyPlayer.addAnalyticsListener(analyticsListener)
    }

    fun setListener(newListener: PlaybackStateListener?) {
        checkActive()
        listener = newListener
        newListener?.onStateChanged(state)
    }

    fun setMedia(uri: Uri, autoPlay: Boolean = true) {
        checkActive()
        terminalFailure = null
        player.setMediaItem(MediaItem.fromUri(uri))
        player.playWhenReady = autoPlay
        player.prepare()
        publishPlayerState()
    }

    fun play() {
        checkActive()
        player.play()
    }

    fun pause() {
        checkActive()
        player.pause()
    }

    fun seekTo(positionMs: Long) {
        checkActive()
        require(positionMs >= 0L) { "positionMs must not be negative" }
        player.seekTo(positionMs)
    }

    /**
     * Enables Smart Shuffle and optionally restores a previously persisted
     * traversal. Invalid or stale orders are replaced by a new complete cycle.
     */
    @OptIn(UnstableApi::class)
    fun setSmartShuffleEnabled(enabled: Boolean, restoredOrder: IntArray? = null) {
        checkActive()
        lastObservedQueueIds = currentQueueMediaIds()
        if (enabled) {
            val itemCount = player.mediaItemCount
            if (itemCount > 0) {
                val seed = System.nanoTime()
                val order = restoredOrder
                    ?.takeIf { isValidShuffleOrder(itemCount, it) }
                    ?.copyOf()
                    ?: SmartShufflePolicy.createOrder(
                        itemCount = itemCount,
                        currentIndex = player.currentMediaItemIndex,
                        seed = seed
                    )
                smartShuffleOrderIndices = order.copyOf()
                player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, seed))
            } else {
                smartShuffleOrderIndices = null
            }
        } else {
            smartShuffleOrderIndices = null
        }
        player.shuffleModeEnabled = enabled
        applyNextItemPreloading()
    }

    /**
     * Enables Media3's single-player next-item playlist preloader.
     *
     * This can reduce the start delay for the next queue item; it does not crossfade
     * or make two tracks audible at the same time.
     */
    @OptIn(UnstableApi::class)
    fun setNextItemPreloadingEnabled(enabled: Boolean) {
        checkActive()
        nextItemPreloadingEnabled = enabled
        applyNextItemPreloading()
    }

    @OptIn(UnstableApi::class)
    private fun applyNextItemPreloading() {
        val targetDurationUs = PlaylistPreloadPolicy.targetPreloadDurationUs(
            enabled = nextItemPreloadingEnabled,
            mediaItemCount = player.mediaItemCount,
            repeatMode = player.repeatMode
        )
        player.setPreloadConfiguration(
            targetDurationUs?.let { ExoPlayer.PreloadConfiguration(it) }
                ?: ExoPlayer.PreloadConfiguration.DEFAULT
        )
    }

    /** Returns a defensive copy of the current full traversal, if Smart Shuffle owns it. */
    fun currentSmartShuffleOrder(): IntArray? {
        checkActive()
        return smartShuffleOrderIndices?.copyOf()
    }

    private fun currentQueueMediaIds(): List<String> =
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    private fun isValidShuffleOrder(itemCount: Int, order: IntArray): Boolean {
        if (itemCount < 0 || order.size != itemCount) return false
        val seen = BooleanArray(itemCount)
        for (index in order) {
            if (index !in 0 until itemCount || seen[index]) return false
            seen[index] = true
        }
        return true
    }

    /**
     * ExoPlayer's silence skipper is deliberately exposed through the engine,
     * not through the generic Player interface, because it is an ExoPlayer-only
     * unstable capability in the pinned Media3 version.
     */
    @OptIn(UnstableApi::class)
    fun setSkipSilenceEnabled(enabled: Boolean) {
        checkActive()
        player.setSkipSilenceEnabled(enabled)
        crossfadePair.standbyPlayer.setSkipSilenceEnabled(enabled)
    }

    @OptIn(UnstableApi::class)
    fun isSkipSilenceEnabled(): Boolean {
        checkActive()
        return player.skipSilenceEnabled
    }

    /** Decoder-reported input format; it may differ from Android's final mixer/output format. */
    @OptIn(UnstableApi::class)
    fun audioFormat(): Format? {
        checkActive()
        return player.audioFormat
    }

    /** Service-lifetime count and metadata for Media3 audio output underrun callbacks. */
    fun audioUnderrunSnapshot(): AudioUnderrunTracker.Snapshot {
        checkActive()
        return audioUnderrunTracker.snapshot()
    }

    fun stop() {
        checkActive()
        terminalFailure = null
        player.stop()
        player.clearMediaItems()
        publish(PlaybackState.Idle)
    }

    override fun close() {
        if (released) return

        released = true
        crossfadePair.sessionPlayer.removeListener(playerListener)
        crossfadePair.activePlayer.removeAnalyticsListener(analyticsListener)
        crossfadePair.standbyPlayer.removeAnalyticsListener(analyticsListener)
        crossfadePair.close()
        listener = null
        state = PlaybackState.Idle
    }

    private fun publishPlayerState() {
        if (released) return

        terminalFailure?.let {
            publish(it)
            return
        }

        val position = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf {
            it != C.TIME_UNSET && it >= 0L
        }

        val nextState = when (player.playbackState) {
            Player.STATE_BUFFERING -> PlaybackState.Buffering(position)
            Player.STATE_READY -> {
                if (player.isPlaying) {
                    PlaybackState.Playing(position, duration)
                } else {
                    PlaybackState.Paused(position, duration)
                }
            }
            Player.STATE_ENDED -> PlaybackState.Ended
            else -> PlaybackState.Idle
        }

        publish(nextState)
    }

    private fun publish(nextState: PlaybackState) {
        if (released) return
        state = nextState
        listener?.onStateChanged(nextState)
    }

    private fun checkActive() {
        check(!released) { "Media3PlaybackEngine has already been released" }
    }
}
