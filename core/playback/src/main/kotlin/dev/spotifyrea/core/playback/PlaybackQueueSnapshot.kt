package dev.spotifyrea.core.playback

/**
 * Immutable, UI-safe representation of one item in the active playback queue.
 *
 * Artwork is represented as a URI string so callers do not retain Media3
 * objects or mutate player-owned metadata.
 */
data class QueueItemSnapshot(
    val index: Int,
    val mediaId: String,
    val title: String?,
    val artist: String?,
    val artworkUri: String?,
    val isCurrent: Boolean
) {
    init {
        require(index >= 0) { "index must not be negative" }
        require(mediaId.isNotBlank()) { "mediaId must not be blank" }
    }
}

/**
 * Immutable queue view captured at one point in time.
 *
 * The constructor takes a defensive copy so a caller cannot mutate a snapshot
 * later by retaining and changing the list supplied to it.
 */
class PlaybackQueueSnapshot(
    items: List<QueueItemSnapshot>,
    val currentIndex: Int
) {
    val items: List<QueueItemSnapshot> = java.util.Collections.unmodifiableList(ArrayList(items))

    init {
        require(this.items.indices.all { this.items[it].index == it }) {
            "Queue item indexes must be contiguous and ordered"
        }
        require(
            if (this.items.isEmpty()) currentIndex == QueueSummary.INDEX_UNSET
            else currentIndex == QueueSummary.INDEX_UNSET || currentIndex in this.items.indices
        ) { "currentIndex must identify an item or be INDEX_UNSET" }
        require(this.items.count { it.isCurrent } <= 1) {
            "At most one queue item may be marked current"
        }
        require(this.items.withIndex().all { (index, item) ->
            item.isCurrent == (index == currentIndex)
        }) { "isCurrent flags must agree with currentIndex" }
    }

    val itemCount: Int get() = items.size
    val isEmpty: Boolean get() = items.isEmpty()

    companion object {
        val EMPTY = PlaybackQueueSnapshot(emptyList(), QueueSummary.INDEX_UNSET)
    }
}
