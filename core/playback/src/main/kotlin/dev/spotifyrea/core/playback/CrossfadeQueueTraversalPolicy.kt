package dev.spotifyrea.core.playback

import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Reconstructs a full playlist traversal from Media3 Timeline navigation.
 *
 * The callbacks must use the active player's current Timeline and shuffle state, with
 * REPEAT_MODE_OFF supplied for both directions. This walks the current ShuffleOrder without
 * changing the live player's repeat/shuffle settings.
 */
object CrossfadeQueueTraversalPolicy {

    data class Traversal(
        /** Full underlying queue indices in the exact order used by Media3 shuffle traversal. */
        val order: List<Int>,
        /** Position of the active current item in [order]. */
        val currentOrderPosition: Int,
        /** The active player's next item index using its actual repeat mode. */
        val nextIndex: Int
    )

    fun reconstruct(
        windowCount: Int,
        currentIndex: Int,
        actualNextIndex: Int,
        repeatMode: Int,
        shuffleEnabled: Boolean,
        previousIndex: (Int) -> Int,
        nextIndex: (Int) -> Int
    ): Traversal? {
        if (repeatMode == Player.REPEAT_MODE_ONE) return null
        if (windowCount < 2 || currentIndex !in 0 until windowCount) return null

        val prefixReversed = mutableListOf<Int>()
        val seen = BooleanArray(windowCount)
        seen[currentIndex] = true

        var cursor = currentIndex
        while (prefixReversed.size < windowCount - 1) {
            val previous = previousIndex(cursor)
            if (previous == C.INDEX_UNSET) break
            if (previous !in 0 until windowCount || seen[previous]) return null
            seen[previous] = true
            prefixReversed += previous
            cursor = previous
        }

        val order = prefixReversed.asReversed().toMutableList()
        order += currentIndex

        cursor = currentIndex
        while (order.size < windowCount) {
            val next = nextIndex(cursor)
            if (next == C.INDEX_UNSET) break
            if (next !in 0 until windowCount || seen[next]) return null
            seen[next] = true
            order += next
            cursor = next
        }

        // The traversal must be a complete permutation before we use it to build another player.
        if (order.size != windowCount || seen.any { !it }) return null

        val currentOrderPosition = order.indexOf(currentIndex)
        if (currentOrderPosition == -1) return null
        val expectedNextIndex = when (repeatMode) {
            Player.REPEAT_MODE_OFF ->
                order.getOrNull(currentOrderPosition + 1) ?: C.INDEX_UNSET
            Player.REPEAT_MODE_ALL ->
                order[(currentOrderPosition + 1) % order.size]
            else -> return null
        }

        // Player.getNextMediaItemIndex() is authoritative. Refuse to mirror if Timeline walking
        // cannot explain its answer for the current queue, repeat mode and shuffle setting.
        if (expectedNextIndex != actualNextIndex) return null
        if (actualNextIndex == C.INDEX_UNSET) return null
        if (actualNextIndex == currentIndex) return null

        return Traversal(
            order = order.toList(),
            currentOrderPosition = currentOrderPosition,
            nextIndex = actualNextIndex
        )
    }
}
