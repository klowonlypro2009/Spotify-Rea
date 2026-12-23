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
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder
import dev.spotifyrea.core.playback.spotxero.PlaybackFeatureHost

/**
 * Small Media3 adapter for the first playback-core milestone.
 *
 * The caller owns this object and must release it when its playback owner is
 * destroyed. Calls should be made on the player's application looper (the
 * main looper by default). PlaybackService owns this engine and exposes the
 * Player interface to MediaSession for background playback.
 */
class Media3PlaybackEngine(
    context: Context,
    private val featureHost: PlaybackFeatureHost? = null
) : AutoCloseable {

    @OptIn(UnstableApi::class)
    private val player: ExoPlayer =
        ExoPlayer.Builder(
            context.applicationContext,
            EqualizerRenderersFactory(context.applicationContext)
        )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

    /**
     * Player interface used by MediaSession. The service remains the owner
     * and must release this engine when its lifecycle ends.
     */
    val sessionPlayer: Player
        get() {
            checkActive()
            return player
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

    private val diagnosticsFeature =
        dev.spotifyrea.core.playback.spotxero.PlaybackDiagnosticsFeature(player)
    private val activeFeatureHost = featureHost ?: dev.spotifyrea.core.playback.spotxero.PlaybackFeatureHost(
        dev.spotifyrea.core.playback.spotxero.PlaybackFeatureResolver().apply {
            register(diagnosticsFeature.id) { diagnosticsFeature }
        },
        listOf(diagnosticsFeature.id)
    )

    /** Returns process-local counters without retaining track metadata or URIs. */
    fun diagnosticsSnapshot() = diagnosticsFeature.snapshot()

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
        player.addListener(playerListener)
        try {
            activeFeatureHost.start()
        } catch (failure: Throwable) {
            player.removeListener(playerListener)
            try {
                player.release()
            } catch (releaseFailure: Throwable) {
                failure.addSuppressed(releaseFailure)
            }
            released = true
            throw failure
        }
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

    /**
     * Replaces the playback queue and optionally starts at [startIndex].
     * The Media3 player remains the single source of truth for queue state.
     */
    fun setQueue(
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true
    ) {
        checkActive()
        require(startPositionMs >= 0L) { "startPositionMs must not be negative" }
        require(
            if (mediaItems.isEmpty()) startIndex == 0
            else startIndex in mediaItems.indices
        ) { "startIndex must identify an item in the queue, or be zero for an empty queue" }

        terminalFailure = null
        if (mediaItems.isEmpty()) {
            player.stop()
            player.clearMediaItems()
            publish(PlaybackState.Idle)
            return
        }

        player.setMediaItems(mediaItems, startIndex, startPositionMs)
        player.playWhenReady = autoPlay
        player.prepare()
        publishPlayerState()
    }

    /** Appends one or more items without replacing the current queue. */
    fun addToQueue(mediaItems: List<MediaItem>) {
        checkActive()
        if (mediaItems.isEmpty()) return
        player.addMediaItems(mediaItems)
    }

    /** Removes an item by its current queue index. */
    fun removeQueueItem(index: Int) {
        checkActive()
        require(QueueEditPolicy.canRemove(index, player.mediaItemCount)) {
            "Queue index $index is outside the current queue"
        }
        player.removeMediaItem(index)
    }

    /** Moves an item to another existing queue index; invalid/no-op moves return false. */
    fun moveQueueItem(fromIndex: Int, targetIndex: Int): Boolean {
        checkActive()
        val destination = QueueEditPolicy.dropTarget(
            fromIndex = fromIndex,
            targetIndex = targetIndex,
            itemCount = player.mediaItemCount
        ) ?: return false
        player.moveMediaItem(fromIndex, destination)
        return true
    }

    /** Returns a display-safe snapshot of the current queue size and playhead index. */
    fun queueSummary(): QueueSummary {
        checkActive()
        return QueueSummary.fromPlayerState(
            itemCount = player.mediaItemCount,
            currentIndex = player.currentMediaItemIndex
        )
    }

    /**
     * Captures queue metadata without leaking mutable MediaItem instances.
     * The returned list and entries are immutable snapshots of this instant.
     */
    fun queueSnapshot(): PlaybackQueueSnapshot {
        checkActive()
        val currentIndex = player.currentMediaItemIndex
            .takeIf { it in 0 until player.mediaItemCount }
            ?: QueueSummary.INDEX_UNSET
        val items = (0 until player.mediaItemCount).map { index ->
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            QueueItemSnapshot(
                index = index,
                mediaId = item.mediaId.ifBlank { "queue-item-$index" },
                title = metadata.title?.toString(),
                artist = metadata.artist?.toString(),
                artworkUri = metadata.artworkUri?.toString(),
                isCurrent = index == currentIndex
            )
        }
        return if (items.isEmpty()) PlaybackQueueSnapshot.EMPTY
        else PlaybackQueueSnapshot(items = items, currentIndex = currentIndex)
    }

    /** Moves an item one position toward the start of the queue. */
    fun moveQueueItemUp(index: Int): Boolean {
        checkActive()
        if (!QueueEditPolicy.canMoveUp(index, player.mediaItemCount)) return false
        player.moveMediaItem(index, index - 1)
        return true
    }

    /** Moves an item one position toward the end of the queue. */
    fun moveQueueItemDown(index: Int): Boolean {
        checkActive()
        if (!QueueEditPolicy.canMoveDown(index, player.mediaItemCount)) return false
        player.moveMediaItem(index, index + 1)
        return true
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
        var firstFailure: Throwable? = null

        try {
            // Feature resources are stopped before the underlying player is released.
            activeFeatureHost.close()
        } catch (failure: Throwable) {
            firstFailure = failure
        }

        player.removeListener(playerListener)
        try {
            player.release()
        } catch (releaseFailure: Throwable) {
            val existing = firstFailure
            if (existing == null) {
                firstFailure = releaseFailure
            } else {
                existing.addSuppressed(releaseFailure)
            }
        }

        listener = null
        state = PlaybackState.Idle
        firstFailure?.let { throw it }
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
