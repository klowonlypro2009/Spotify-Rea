package dev.spotifyrea.core.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackQueueRestorePolicyTest {
    @Test fun completeQueuePreservesCurrentPositionAndOrder() {
        val plan = PlaybackQueueRestorePolicy.create(4, listOf(0, 1, 2, 3), 2, 12_500L, true, listOf(2, 0, 3, 1))
        assertEquals(2, plan?.currentIndex)
        assertEquals(12_500L, plan?.positionMs)
        assertArrayEquals(intArrayOf(2, 0, 3, 1), plan?.shuffleOrder)
    }

    @Test fun missingNonCurrentItemPreservesRemainingCycle() {
        val plan = PlaybackQueueRestorePolicy.create(4, listOf(0, 1, 3), 1, 45_000L, true, listOf(2, 1, 0, 3))
        assertEquals(1, plan?.currentIndex)
        assertEquals(45_000L, plan?.positionMs)
        assertArrayEquals(intArrayOf(1, 0, 2), plan?.shuffleOrder)
    }

    @Test fun missingCurrentItemResetsPositionAndStartsFreshCycle() {
        val plan = PlaybackQueueRestorePolicy.create(4, listOf(0, 1, 2), 3, 45_000L, true, listOf(3, 1, 0, 2))
        assertEquals(0, plan?.currentIndex)
        assertEquals(0L, plan?.positionMs)
        assertNull(plan?.shuffleOrder)
    }

    @Test fun disabledShuffleAndLegacySnapshotsDoNotSupplyAnOrder() {
        val disabled = PlaybackQueueRestorePolicy.create(2, listOf(0, 1), 1, 1_000L, false, listOf(1, 0))
        val legacy = PlaybackQueueRestorePolicy.create(2, listOf(0, 1), 1, 1_000L, true, null)
        assertNull(disabled?.shuffleOrder)
        assertNull(legacy?.shuffleOrder)
    }

    @Test fun malformedOrderIsDiscarded() {
        val plan = PlaybackQueueRestorePolicy.create(3, listOf(0, 1, 2), 1, 10L, true, listOf(1, 1, 2))
        assertEquals(1, plan?.currentIndex)
        assertNull(plan?.shuffleOrder)
    }

    @Test fun invalidQueueMappingsAreRejected() {
        assertNull(PlaybackQueueRestorePolicy.create(2, listOf(0, 0), 0, 0L, false, null))
        assertNull(PlaybackQueueRestorePolicy.create(2, listOf(2), 0, 0L, false, null))
        assertNull(PlaybackQueueRestorePolicy.create(2, emptyList(), 0, 0L, false, null))
    }
}
