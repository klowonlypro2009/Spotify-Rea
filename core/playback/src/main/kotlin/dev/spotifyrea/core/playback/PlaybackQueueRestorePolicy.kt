package dev.spotifyrea.core.playback

/**
 * Remaps a saved queue position and Smart Shuffle traversal after unavailable
 * source URIs have been filtered out of the restored queue.
 */
object PlaybackQueueRestorePolicy {
    data class Plan(val currentIndex: Int, val positionMs: Long, val shuffleOrder: IntArray?)

    /**
     * [restoredOriginalIndexes] lists original snapshot indexes in their new
     * queue order. A missing current item falls back to index zero and a fresh cycle.
     */
    fun create(
        originalQueueSize: Int,
        restoredOriginalIndexes: List<Int>,
        savedCurrentIndex: Int,
        savedPositionMs: Long,
        shuffleEnabled: Boolean,
        savedShuffleOrder: List<Int>?
    ): Plan? {
        if (originalQueueSize <= 0 || restoredOriginalIndexes.isEmpty()) return null
        val seen = BooleanArray(originalQueueSize)
        for (index in restoredOriginalIndexes) {
            if (index !in 0 until originalQueueSize || seen[index]) return null
            seen[index] = true
        }
        val oldToNew = restoredOriginalIndexes
            .mapIndexed { newIndex, originalIndex -> originalIndex to newIndex }.toMap()
        val restoredCurrent = oldToNew[savedCurrentIndex]
        val restoredOrder = if (shuffleEnabled && restoredCurrent != null) {
            savedShuffleOrder?.mapNotNull(oldToNew::get)
                ?.takeIf { isPermutation(restoredOriginalIndexes.size, it) }
                ?.toIntArray()
        } else null
        return Plan(
            currentIndex = restoredCurrent ?: 0,
            positionMs = if (restoredCurrent != null) savedPositionMs.coerceAtLeast(0L) else 0L,
            shuffleOrder = restoredOrder
        )
    }

    private fun isPermutation(size: Int, order: List<Int>): Boolean =
        order.size == size && order.toSet().size == size && order.all { it in 0 until size }
}
