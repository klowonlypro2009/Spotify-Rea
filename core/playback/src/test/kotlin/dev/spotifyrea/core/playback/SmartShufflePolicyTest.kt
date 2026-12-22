package dev.spotifyrea.core.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShufflePolicyTest {

    @Test
    fun emptyQueueProducesAnEmptyOrder() {
        assertArrayEquals(intArrayOf(), SmartShufflePolicy.createOrder(0, -1, 42L))
    }

    @Test
    fun activeItemStartsOneCompleteCycle() {
        val order = SmartShufflePolicy.createOrder(itemCount = 8, currentIndex = 5, seed = 42L)

        assertEquals(8, order.size)
        assertEquals(5, order.first())
        assertEquals((0 until 8).toSet(), order.toSet())
        assertEquals(8, order.distinct().size)
    }

    @Test
    fun sameSeedProducesSameTraversal() {
        val first = SmartShufflePolicy.createOrder(itemCount = 12, currentIndex = 4, seed = 1234L)
        val second = SmartShufflePolicy.createOrder(itemCount = 12, currentIndex = 4, seed = 1234L)

        assertArrayEquals(first, second)
    }

    @Test
    fun invalidCurrentIndexFallsBackToFirstQueueItem() {
        val negative = SmartShufflePolicy.createOrder(itemCount = 4, currentIndex = -1, seed = 7L)
        val tooLarge = SmartShufflePolicy.createOrder(itemCount = 4, currentIndex = 9, seed = 7L)

        assertEquals(0, negative.first())
        assertEquals(0, tooLarge.first())
        assertTrue(negative.toSet() == (0 until 4).toSet())
        assertTrue(tooLarge.toSet() == (0 until 4).toSet())
    }

    @Test
    fun singleItemQueueRemainsUnchanged() {
        assertArrayEquals(
            intArrayOf(0),
            SmartShufflePolicy.createOrder(itemCount = 1, currentIndex = 0, seed = 9L)
        )
    }
}
