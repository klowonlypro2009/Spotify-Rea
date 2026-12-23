package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueSnapshotTest {

    @Test
    fun emptySnapshotUsesUnsetCurrentIndex() {
        assertTrue(PlaybackQueueSnapshot.EMPTY.isEmpty)
        assertEquals(0, PlaybackQueueSnapshot.EMPTY.itemCount)
        assertEquals(QueueSummary.INDEX_UNSET, PlaybackQueueSnapshot.EMPTY.currentIndex)
    }

    @Test
    fun snapshotExposesStableOrderedItemsAndCurrentTrack() {
        val snapshot = PlaybackQueueSnapshot(
            items = listOf(
                QueueItemSnapshot(0, "track-a", "First", "Artist A", null, false),
                QueueItemSnapshot(1, "track-b", "Second", "Artist B", "content://art/2", true)
            ),
            currentIndex = 1
        )

        assertEquals(2, snapshot.itemCount)
        assertEquals("track-a", snapshot.items[0].mediaId)
        assertFalse(snapshot.items[0].isCurrent)
        assertTrue(snapshot.items[1].isCurrent)
        assertEquals("content://art/2", snapshot.items[1].artworkUri)
    }

    @Test
    fun snapshotDoesNotChangeWhenSourceListIsMutated() {
        val source = mutableListOf(
            QueueItemSnapshot(0, "track-a", "First", null, null, true)
        )
        val snapshot = PlaybackQueueSnapshot(source, currentIndex = 0)

        source.clear()
        source += QueueItemSnapshot(0, "track-b", "Replacement", null, null, true)

        assertEquals(1, snapshot.itemCount)
        assertEquals("track-a", snapshot.items.single().mediaId)
    }

    @Test
    fun exposedItemsCannotBeMutatedThroughMutableListCast() {
        val snapshot = PlaybackQueueSnapshot(
            items = listOf(
                QueueItemSnapshot(0, "track-a", "First", null, null, true),
                QueueItemSnapshot(1, "track-b", "Second", null, null, false)
            ),
            currentIndex = 0
        )

        try {
            @Suppress("UNCHECKED_CAST")
            (snapshot.items as MutableList<QueueItemSnapshot>).clear()
            throw AssertionError("Snapshot items must reject mutation")
        } catch (_: UnsupportedOperationException) {
            // Expected: callers cannot mutate a captured queue snapshot.
        }

        assertEquals(2, snapshot.itemCount)
        assertEquals("track-a", snapshot.items[0].mediaId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonContiguousIndexes() {
        PlaybackQueueSnapshot(
            items = listOf(QueueItemSnapshot(1, "track-a", null, null, null, false)),
            currentIndex = QueueSummary.INDEX_UNSET
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCurrentFlagThatDisagreesWithCurrentIndex() {
        PlaybackQueueSnapshot(
            items = listOf(QueueItemSnapshot(0, "track-a", null, null, null, true)),
            currentIndex = QueueSummary.INDEX_UNSET
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMultipleCurrentItems() {
        PlaybackQueueSnapshot(
            items = listOf(
                QueueItemSnapshot(0, "track-a", null, null, null, true),
                QueueItemSnapshot(1, "track-b", null, null, null, true)
            ),
            currentIndex = 0
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCurrentIndexOutsideQueue() {
        PlaybackQueueSnapshot(
            items = listOf(QueueItemSnapshot(0, "track-a", null, null, null, false)),
            currentIndex = 1
        )
    }
}
