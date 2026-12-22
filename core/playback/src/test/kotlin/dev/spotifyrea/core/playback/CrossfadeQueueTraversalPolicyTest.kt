package dev.spotifyrea.core.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CrossfadeQueueTraversalPolicyTest {

    private fun callbacks(order: List<Int>): Pair<(Int) -> Int, (Int) -> Int> {
        val position = order.withIndex().associate { it.value to it.index }
        val previous: (Int) -> Int = { index ->
            val at = position[index]
            if (at == null) C.INDEX_UNSET else order.getOrNull(at - 1) ?: C.INDEX_UNSET
        }
        val next: (Int) -> Int = { index ->
            val at = position[index]
            if (at == null) C.INDEX_UNSET else order.getOrNull(at + 1) ?: C.INDEX_UNSET
        }
        return previous to next
    }

    private fun traverse(
        order: List<Int>,
        currentIndex: Int,
        actualNextIndex: Int,
        repeatMode: Int = Player.REPEAT_MODE_OFF
    ): CrossfadeQueueTraversalPolicy.Traversal? {
        val (previous, next) = callbacks(order)
        return CrossfadeQueueTraversalPolicy.reconstruct(
            windowCount = order.size,
            currentIndex = currentIndex,
            actualNextIndex = actualNextIndex,
            repeatMode = repeatMode,
            previousIndex = previous,
            nextIndex = next
        )
    }

    @Test
    fun reconstructsSequentialTraversalFromMiddleOfQueue() {
        val result = traverse(
            order = listOf(0, 1, 2, 3),
            currentIndex = 1,
            actualNextIndex = 2
        )

        assertEquals(listOf(0, 1, 2, 3), result?.order)
        assertEquals(1, result?.currentOrderPosition)
        assertEquals(2, result?.nextIndex)
    }

    @Test
    fun reconstructsFullShuffleOrderFromMiddleOfPermutation() {
        val result = traverse(
            order = listOf(2, 0, 3, 1),
            currentIndex = 3,
            actualNextIndex = 1
        )

        assertEquals(listOf(2, 0, 3, 1), result?.order)
        assertEquals(2, result?.currentOrderPosition)
        assertEquals(1, result?.nextIndex)
    }

    @Test
    fun repeatAllUsesTheWraparoundNextItemWithoutRotatingTheStoredOrder() {
        val result = traverse(
            order = listOf(2, 0, 3, 1),
            currentIndex = 1,
            actualNextIndex = 2,
            repeatMode = Player.REPEAT_MODE_ALL
        )

        assertEquals(listOf(2, 0, 3, 1), result?.order)
        assertEquals(3, result?.currentOrderPosition)
        assertEquals(2, result?.nextIndex)
    }

    @Test
    fun repeatOneIsNeverCrossfadeEligible() {
        assertNull(
            traverse(
                order = listOf(0, 1, 2),
                currentIndex = 1,
                actualNextIndex = 2,
                repeatMode = Player.REPEAT_MODE_ONE
            )
        )
    }

    @Test
    fun repeatOffAtEndHasNoNextAndReturnsNull() {
        assertNull(
            traverse(
                order = listOf(0, 1, 2),
                currentIndex = 2,
                actualNextIndex = C.INDEX_UNSET
            )
        )
    }

    @Test
    fun singleItemQueueIsIneligible() {
        assertNull(traverse(listOf(0), currentIndex = 0, actualNextIndex = C.INDEX_UNSET))
    }

    @Test
    fun actualPlayerNextIndexMustMatchReconstructedTraversal() {
        assertNull(
            traverse(
                order = listOf(0, 2, 1, 3),
                currentIndex = 2,
                actualNextIndex = 3
            )
        )
    }

    @Test
    fun repeatedOrOutOfRangeTraversalEntriesAreRejected() {
        val repeated = CrossfadeQueueTraversalPolicy.reconstruct(
            windowCount = 3,
            currentIndex = 1,
            actualNextIndex = 2,
            repeatMode = Player.REPEAT_MODE_OFF,
            previousIndex = { if (it == 1) 0 else C.INDEX_UNSET },
            nextIndex = { if (it == 1) 0 else C.INDEX_UNSET }
        )
        assertNull(repeated)

        val outOfRange = CrossfadeQueueTraversalPolicy.reconstruct(
            windowCount = 3,
            currentIndex = 1,
            actualNextIndex = 2,
            repeatMode = Player.REPEAT_MODE_OFF,
            previousIndex = { C.INDEX_UNSET },
            nextIndex = { if (it == 1) 3 else C.INDEX_UNSET }
        )
        assertNull(outOfRange)
    }

    @Test
    fun incompletePermutationIsRejected() {
        assertNull(
            CrossfadeQueueTraversalPolicy.reconstruct(
                windowCount = 4,
                currentIndex = 1,
                actualNextIndex = 2,
                repeatMode = Player.REPEAT_MODE_OFF,
                previousIndex = { C.INDEX_UNSET },
                nextIndex = { if (it == 1) 2 else C.INDEX_UNSET }
            )
        )
    }
}
