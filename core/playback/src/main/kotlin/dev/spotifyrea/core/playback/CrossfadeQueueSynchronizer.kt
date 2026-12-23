package dev.spotifyrea.core.playback

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * Exact playlist/configuration mirror for the standby player in the service-owned crossfade pair.
 *
 * The source player's Timeline is walked in both directions with repeat disabled to recover the
 * complete underlying shuffle permutation. The resulting traversal is checked against the active
 * Player's actual nextMediaItemIndex (which reflects the real repeat mode). If the timeline shape,
 * traversal or next-item index is ambiguous, synchronization fails closed and clears standby.
 *
 * This method mirrors the next item as the standby player's current item, at position zero. It
 * intentionally does not call prepare(): the transition coordinator decides when to prepare and
 * handles readiness callbacks against the captured queue revision.
 */
@OptIn(UnstableApi::class)
@UnstableApi
object CrossfadeQueueSynchronizer {

    data class Snapshot(
        val queueRevision: Long,
        val mediaItems: List<MediaItem>,
        val currentIndex: Int,
        val nextIndex: Int,
        val repeatMode: Int,
        val shuffleEnabled: Boolean,
        val traversalOrder: List<Int>,
        val playbackParameters: PlaybackParameters,
        val trackSelectionParameters: TrackSelectionParameters,
        val playlistMetadata: MediaMetadata,
        val audioAttributes: AudioAttributes,
        val skipSilenceEnabled: Boolean,
        val applicationLooper: Looper
    ) {
        val currentMediaId: String
            get() = mediaItems[currentIndex].mediaId

        val nextMediaId: String
            get() = mediaItems[nextIndex].mediaId
    }

    /**
     * Captures a stable queue/configuration snapshot from [source].
     *
     * [queueRevision] is a service-owned generation. Increment it whenever queue membership/order,
     * shuffle mode/order, repeat mode, or the selected next traversal item changes. Those settings
     * can change the incoming item even when the MediaItem list itself is unchanged.
     *
     * Returns null when there is no eligible next item, Repeat One is active, the queue is not a
     * one-window-per-item playlist, the full traversal cannot be reconstructed, or the active
     * player's reported next item disagrees with Timeline traversal.
     */
    fun capture(source: ExoPlayer, queueRevision: Long): Snapshot? {
        require(queueRevision >= 0L) { "queueRevision must not be negative" }
        checkPlayerLooper(source.applicationLooper)

        if (!source.isCommandAvailable(Player.COMMAND_GET_TIMELINE)) return null

        val mediaItemCount = source.mediaItemCount
        if (mediaItemCount < 2) return null

        val currentIndex = source.currentMediaItemIndex
        if (currentIndex !in 0 until mediaItemCount) return null

        val repeatMode = source.repeatMode
        if (repeatMode == Player.REPEAT_MODE_ONE) return null

        val timeline = source.currentTimeline
        // Local audio queue entries should map one-to-one to windows. Do not guess when a source
        // expands into multiple windows or the active timeline is still structurally incomplete.
        if (timeline.windowCount != mediaItemCount) return null

        val mediaItems = List(mediaItemCount) { index -> source.getMediaItemAt(index) }
        // The transition state machine uses media IDs to reject stale callbacks. If IDs are blank
        // or duplicated, it cannot distinguish queue occurrences reliably, so fail closed.
        val mediaIds = mediaItems.map { it.mediaId }
        if (mediaIds.any(String::isBlank) || mediaIds.toSet().size != mediaIds.size) return null

        val window = Timeline.Window()
        for (index in mediaItems.indices) {
            timeline.getWindow(index, window)
            val timelineItem = window.mediaItem
            val queueItem = mediaItems[index]
            if (timelineItem.mediaId != queueItem.mediaId ||
                timelineItem.localConfiguration?.uri != queueItem.localConfiguration?.uri
            ) return null
        }

        val shuffleEnabled = source.shuffleModeEnabled
        val actualNextIndex = source.nextMediaItemIndex
        val traversal = CrossfadeQueueTraversalPolicy.reconstruct(
            windowCount = mediaItemCount,
            currentIndex = currentIndex,
            actualNextIndex = actualNextIndex,
            repeatMode = repeatMode,
            previousIndex = { index ->
                timeline.getPreviousWindowIndex(
                    index,
                    Player.REPEAT_MODE_OFF,
                    shuffleEnabled
                )
            },
            nextIndex = { index ->
                timeline.getNextWindowIndex(
                    index,
                    Player.REPEAT_MODE_OFF,
                    shuffleEnabled
                )
            }
        ) ?: return null

        return Snapshot(
            queueRevision = queueRevision,
            mediaItems = mediaItems,
            currentIndex = currentIndex,
            nextIndex = traversal.nextIndex,
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
            traversalOrder = traversal.order,
            playbackParameters = source.playbackParameters,
            trackSelectionParameters = source.trackSelectionParameters,
            playlistMetadata = source.playlistMetadata,
            audioAttributes = source.audioAttributes,
            skipSilenceEnabled = source.skipSilenceEnabled,
            applicationLooper = source.applicationLooper
        )
    }

    /**
     * Replaces [standby]'s playlist and relevant player settings with [snapshot].
     *
     * The next traversal item is installed as the standby current item. Queue item order remains
     * the source's underlying order, while its ShuffleOrder is copied exactly. The standby remains
     * muted and not playing; the caller must invoke prepare() and wait for STATE_READY.
     */
    fun applyToStandby(snapshot: Snapshot, standby: ExoPlayer) {
        checkPlayerLooper(snapshot.applicationLooper)
        require(standby.applicationLooper == snapshot.applicationLooper) {
            "Source and standby players must share an application looper"
        }
        require(snapshot.queueRevision >= 0L)
        require(snapshot.mediaItems.size >= 2)
        require(snapshot.currentIndex in snapshot.mediaItems.indices)
        require(snapshot.nextIndex in snapshot.mediaItems.indices)
        require(snapshot.nextIndex != snapshot.currentIndex)
        require(snapshot.repeatMode == Player.REPEAT_MODE_OFF ||
            snapshot.repeatMode == Player.REPEAT_MODE_ALL
        )
        val mediaIds = snapshot.mediaItems.map { it.mediaId }
        require(mediaIds.none(String::isBlank) && mediaIds.toSet().size == mediaIds.size)
        require(snapshot.traversalOrder.size == snapshot.mediaItems.size)
        require(snapshot.traversalOrder.toSet().size == snapshot.mediaItems.size)
        require(snapshot.traversalOrder.all { it in snapshot.mediaItems.indices })
        val currentOrderPosition = snapshot.traversalOrder.indexOf(snapshot.currentIndex)
        require(currentOrderPosition >= 0)
        val expectedNextIndex = when (snapshot.repeatMode) {
            Player.REPEAT_MODE_OFF ->
                snapshot.traversalOrder.getOrNull(currentOrderPosition + 1) ?: C.INDEX_UNSET
            Player.REPEAT_MODE_ALL ->
                snapshot.traversalOrder[(currentOrderPosition + 1) % snapshot.traversalOrder.size]
            else -> C.INDEX_UNSET
        }
        require(expectedNextIndex == snapshot.nextIndex) {
            "Snapshot next index does not match its traversal/repeat configuration"
        }
        if (!snapshot.shuffleEnabled) {
            require(snapshot.traversalOrder == snapshot.mediaItems.indices.toList()) {
                "An unshuffled snapshot must use the underlying queue order"
            }
        }

        standby.pause()
        standby.stop()
        standby.clearMediaItems()
        standby.setPauseAtEndOfMediaItems(false)
        standby.repeatMode = Player.REPEAT_MODE_OFF
        standby.shuffleModeEnabled = false
        standby.volume = 0f

        // Install items in their unshuffled underlying order and the exact permutation separately.
        standby.setMediaItems(
            snapshot.mediaItems,
            /* startIndex= */ snapshot.nextIndex,
            /* startPositionMs= */ 0L
        )
        standby.setShuffleOrder(
            ShuffleOrder.DefaultShuffleOrder(
                snapshot.traversalOrder.toIntArray(),
                snapshot.queueRevision
            )
        )
        standby.repeatMode = snapshot.repeatMode
        standby.shuffleModeEnabled = snapshot.shuffleEnabled
        standby.playbackParameters = snapshot.playbackParameters
        standby.trackSelectionParameters = snapshot.trackSelectionParameters
        standby.setPlaylistMetadata(snapshot.playlistMetadata)
        standby.setAudioAttributes(
            snapshot.audioAttributes,
            /* handleAudioFocus= */ false
        )
        standby.setSkipSilenceEnabled(snapshot.skipSilenceEnabled)
        standby.playWhenReady = false
        standby.volume = 0f
    }

    /**
     * Captures and applies in one looper-confined operation. If capture fails, any stale standby
     * queue is discarded so a previous next-track candidate cannot accidentally be started.
     */
    fun synchronize(source: ExoPlayer, standby: ExoPlayer, queueRevision: Long): Snapshot? {
        checkPlayerLooper(source.applicationLooper)
        require(standby.applicationLooper == source.applicationLooper) {
            "Source and standby players must share an application looper"
        }
        val snapshot = capture(source, queueRevision)
        if (snapshot == null) {
            clearStandby(standby)
            return null
        }
        applyToStandby(snapshot, standby)
        return snapshot
    }

    private fun clearStandby(standby: ExoPlayer) {
        standby.pause()
        standby.stop()
        standby.clearMediaItems()
        standby.setPauseAtEndOfMediaItems(false)
        standby.shuffleModeEnabled = false
        standby.repeatMode = Player.REPEAT_MODE_OFF
        standby.playWhenReady = false
        standby.volume = 0f
    }

    private fun checkPlayerLooper(applicationLooper: Looper) {
        check(Looper.myLooper() == applicationLooper) {
            "Crossfade queue synchronization must run on the shared player looper"
        }
    }
}
