package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioUnderrunTrackerTest {

    @Test
    fun startsWithNoEventsOrMetadata() {
        val tracker = AudioUnderrunTracker()

        assertEquals(
            AudioUnderrunTracker.Snapshot(0L, null, null, null),
            tracker.snapshot()
        )
    }

    @Test
    fun recordsEventCountAndMostRecentBufferMetadata() {
        val tracker = AudioUnderrunTracker()

        tracker.record(bufferSizeBytes = 8_192, bufferDurationMs = 170L, elapsedSinceLastFeedMs = 205L)
        tracker.record(bufferSizeBytes = 16_384, bufferDurationMs = 340L, elapsedSinceLastFeedMs = 390L)

        assertEquals(
            AudioUnderrunTracker.Snapshot(2L, 16_384, 340L, 390L),
            tracker.snapshot()
        )
    }

    @Test
    fun unavailableNegativeTimingMetadataIsExposedAsNull() {
        val tracker = AudioUnderrunTracker()

        tracker.record(bufferSizeBytes = 4_096, bufferDurationMs = -1L, elapsedSinceLastFeedMs = -1L)

        val snapshot = tracker.snapshot()
        assertEquals(1L, snapshot.totalCount)
        assertEquals(4_096, snapshot.lastBufferSizeBytes)
        assertNull(snapshot.lastBufferDurationMs)
        assertNull(snapshot.lastElapsedSinceLastFeedMs)
    }

    @Test
    fun invalidNegativeBufferSizeIsNotExposed() {
        val tracker = AudioUnderrunTracker()

        tracker.record(bufferSizeBytes = -1, bufferDurationMs = 90L, elapsedSinceLastFeedMs = 100L)

        assertNull(tracker.snapshot().lastBufferSizeBytes)
    }

    @Test
    fun resetClearsCountAndLastEventMetadata() {
        val tracker = AudioUnderrunTracker()
        tracker.record(8_192, 170L, 205L)

        tracker.reset()

        assertEquals(
            AudioUnderrunTracker.Snapshot(0L, null, null, null),
            tracker.snapshot()
        )
    }
}
