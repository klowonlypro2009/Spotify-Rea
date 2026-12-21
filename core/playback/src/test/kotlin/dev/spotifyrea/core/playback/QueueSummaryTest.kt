package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueSummaryTest {

    @Test
    fun emptyQueueHasEmptyLabel() {
        val summary = QueueSummary(itemCount = 0, currentIndex = -1)
        assertEquals("Queue empty", summary.label)
    }

    @Test
    fun emptyPlayerTimelineNormalizesTransientZeroIndex() {
        val summary = QueueSummary.fromPlayerState(itemCount = 0, currentIndex = 0)
        assertEquals("Queue empty", summary.label)
    }

    @Test
    fun activeTrackShowsOneBasedPosition() {
        val summary = QueueSummary(itemCount = 4, currentIndex = 2)
        assertEquals("Track 3 of 4", summary.label)
    }

    @Test
    fun unresolvedCurrentIndexStillShowsQueueCount() {
        val summary = QueueSummary(itemCount = 2, currentIndex = -1)
        assertEquals("2 tracks queued", summary.label)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeItemCountIsRejected() {
        QueueSummary(itemCount = -1, currentIndex = -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun currentIndexOutsideQueueIsRejected() {
        QueueSummary(itemCount = 2, currentIndex = 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyQueueCannotHaveCurrentIndex() {
        QueueSummary(itemCount = 0, currentIndex = 0)
    }
}
