package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueEditPolicyTest {

    @Test
    fun firstItemCannotMoveUp() {
        assertFalse(QueueEditPolicy.canMoveUp(index = 0, itemCount = 3))
    }

    @Test
    fun lastItemCannotMoveDown() {
        assertFalse(QueueEditPolicy.canMoveDown(index = 2, itemCount = 3))
    }

    @Test
    fun middleItemCanMoveInEitherDirection() {
        assertTrue(QueueEditPolicy.canMoveUp(index = 1, itemCount = 3))
        assertTrue(QueueEditPolicy.canMoveDown(index = 1, itemCount = 3))
    }

    @Test
    fun onlyExistingItemsCanBeRemoved() {
        assertTrue(QueueEditPolicy.canRemove(index = 0, itemCount = 2))
        assertTrue(QueueEditPolicy.canRemove(index = 1, itemCount = 2))
        assertFalse(QueueEditPolicy.canRemove(index = -1, itemCount = 2))
        assertFalse(QueueEditPolicy.canRemove(index = 2, itemCount = 2))
    }

    @Test
    fun emptyOrInvalidQueueHasNoEditActions() {
        assertFalse(QueueEditPolicy.canMoveUp(index = 0, itemCount = 0))
        assertFalse(QueueEditPolicy.canMoveDown(index = 0, itemCount = 0))
        assertFalse(QueueEditPolicy.canRemove(index = 0, itemCount = 0))
        assertFalse(QueueEditPolicy.canMoveUp(index = 0, itemCount = -1))
        assertFalse(QueueEditPolicy.canMoveDown(index = -1, itemCount = -1))
    }

    @Test
    fun staleRowPositionResolvesByMediaIdAfterQueueChanges() {
        val liveIds = listOf("a", "c", "b")
        assertEquals(2, QueueEditPolicy.resolveIndex(liveIds, "b", preferredIndex = 1))
    }

    @Test
    fun currentRowPositionIsPreferredWhenItStillMatches() {
        val liveIds = listOf("a", "b", "b")
        assertEquals(2, QueueEditPolicy.resolveIndex(liveIds, "b", preferredIndex = 2))
    }

    @Test
    fun missingOrBlankMediaIdCannotResolve() {
        val liveIds = listOf("a", "b")
        assertEquals(null, QueueEditPolicy.resolveIndex(liveIds, "gone", preferredIndex = 0))
        assertEquals(null, QueueEditPolicy.resolveIndex(liveIds, "", preferredIndex = 0))
    }

    @Test
    fun playNextMovesLaterItemImmediatelyAfterCurrent() {
        assertEquals(3, QueueEditPolicy.playNextTarget(index = 5, currentIndex = 2, itemCount = 7))
    }

    @Test
    fun playNextMovesEarlierItemToCurrentOldIndex() {
        assertEquals(3, QueueEditPolicy.playNextTarget(index = 0, currentIndex = 3, itemCount = 6))
    }

    @Test
    fun currentAndAlreadyNextItemsAreNoOps() {
        assertEquals(null, QueueEditPolicy.playNextTarget(index = 2, currentIndex = 2, itemCount = 5))
        assertEquals(null, QueueEditPolicy.playNextTarget(index = 3, currentIndex = 2, itemCount = 5))
    }

    @Test
    fun playNextRejectsInvalidOrMissingCurrentIndexes() {
        assertEquals(null, QueueEditPolicy.playNextTarget(index = -1, currentIndex = 2, itemCount = 5))
        assertEquals(null, QueueEditPolicy.playNextTarget(index = 5, currentIndex = 2, itemCount = 5))
        assertEquals(null, QueueEditPolicy.playNextTarget(index = 1, currentIndex = -1, itemCount = 5))
        assertEquals(null, QueueEditPolicy.playNextTarget(index = 0, currentIndex = 1, itemCount = 1))
    }

    @Test
    fun dragDropAcceptsOnlyDistinctExistingQueueIndexes() {
        assertEquals(2, QueueEditPolicy.dropTarget(fromIndex = 0, targetIndex = 2, itemCount = 3))
        assertEquals(0, QueueEditPolicy.dropTarget(fromIndex = 2, targetIndex = 0, itemCount = 3))
        assertEquals(null, QueueEditPolicy.dropTarget(fromIndex = 1, targetIndex = 1, itemCount = 3))
    }

    @Test
    fun dragDropRejectsIndexesOutsideQueueBounds() {
        assertEquals(null, QueueEditPolicy.dropTarget(fromIndex = -1, targetIndex = 1, itemCount = 3))
        assertEquals(null, QueueEditPolicy.dropTarget(fromIndex = 3, targetIndex = 1, itemCount = 3))
        assertEquals(null, QueueEditPolicy.dropTarget(fromIndex = 1, targetIndex = 3, itemCount = 3))
        assertEquals(null, QueueEditPolicy.dropTarget(fromIndex = 0, targetIndex = 0, itemCount = 0))
    }
}
