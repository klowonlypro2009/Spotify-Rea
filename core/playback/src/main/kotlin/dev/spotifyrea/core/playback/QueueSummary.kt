package dev.spotifyrea.core.playback

/**
 * A display-safe summary of the playlist position exposed by a Player.
 *
 * A non-empty playlist can temporarily have no current index while its
 * timeline is being prepared, so currentIndex may be -1 until Media3 resolves it.
 */
data class QueueSummary(
    val itemCount: Int,
    val currentIndex: Int
) {
    init {
        require(itemCount >= 0) { "itemCount must not be negative" }
        require(
            if (itemCount == 0) currentIndex == INDEX_UNSET
            else currentIndex == INDEX_UNSET || currentIndex in 0 until itemCount
        ) {
            "currentIndex must be -1 for an empty queue or a valid playlist index"
        }
    }

    val label: String
        get() = when {
            itemCount == 0 -> "Queue empty"
            currentIndex == INDEX_UNSET -> {
                if (itemCount == 1) "1 track queued" else "$itemCount tracks queued"
            }
            else -> "Track ${currentIndex + 1} of $itemCount"
        }

    companion object {
        const val INDEX_UNSET = -1

        /**
         * MediaController can briefly expose index 0 while its empty timeline
         * is being synchronized. Normalize that transient state at the UI
         * boundary so an empty playlist always uses INDEX_UNSET.
         */
        fun fromPlayerState(itemCount: Int, currentIndex: Int): QueueSummary =
            QueueSummary(
                itemCount = itemCount,
                currentIndex = if (itemCount == 0) INDEX_UNSET else currentIndex
            )
    }
}
