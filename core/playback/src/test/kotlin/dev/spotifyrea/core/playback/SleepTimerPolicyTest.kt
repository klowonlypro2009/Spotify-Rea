package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerPolicyTest {

    @Test
    fun createsDeadlineForValidDuration() {
        assertEquals(1_800_000L, SleepTimerPolicy.deadline(600_000L, 1_200_000L))
    }

    @Test
    fun rejectsZeroAndSubMinuteDurations() {
        assertNull(SleepTimerPolicy.deadline(1_000L, 0L))
        assertNull(SleepTimerPolicy.deadline(1_000L, 59_999L))
    }

    @Test
    fun rejectsDurationsLongerThanOneDay() {
        assertNull(SleepTimerPolicy.deadline(1_000L, SleepTimerPolicy.MAX_DURATION_MS + 1L))
    }

    @Test
    fun rejectsNegativeClockAndDeadlineOverflow() {
        assertNull(SleepTimerPolicy.deadline(-1L, 60_000L))
        assertNull(SleepTimerPolicy.deadline(Long.MAX_VALUE - 10L, 60_000L))
    }

    @Test
    fun remainingTimeNeverBecomesNegative() {
        assertEquals(30_000L, SleepTimerPolicy.remainingMs(70_000L, 100_000L))
        assertEquals(0L, SleepTimerPolicy.remainingMs(100_001L, 100_000L))
    }

    @Test
    fun expiryBoundaryIsInclusive() {
        assertFalse(SleepTimerPolicy.isExpired(99_999L, 100_000L))
        assertTrue(SleepTimerPolicy.isExpired(100_000L, 100_000L))
        assertTrue(SleepTimerPolicy.isExpired(100_001L, 100_000L))
    }
}
