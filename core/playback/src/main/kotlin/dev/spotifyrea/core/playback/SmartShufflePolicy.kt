package dev.spotifyrea.core.playback

import kotlin.random.Random

/**
 * Creates one complete randomized playlist cycle for Smart Shuffle.
 *
 * The currently playing item is kept at the start of the traversal. Every other
 * queue index appears exactly once after it, so the active item is not restarted
 * before the rest of the queue has been visited.
 */
object SmartShufflePolicy {

    fun createOrder(itemCount: Int, currentIndex: Int, seed: Long): IntArray {
        require(itemCount >= 0) { "itemCount must not be negative" }
        if (itemCount == 0) return intArrayOf()

        val firstIndex = currentIndex.takeIf { it in 0 until itemCount } ?: 0
        val remaining = (0 until itemCount)
            .filterNot { it == firstIndex }
            .toMutableList()
        remaining.shuffle(Random(seed))

        return IntArray(itemCount).also { order ->
            order[0] = firstIndex
            remaining.forEachIndexed { index, mediaItemIndex ->
                order[index + 1] = mediaItemIndex
            }
        }
    }
}
