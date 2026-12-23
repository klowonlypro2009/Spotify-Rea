package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppleMusicQueryPolicyTest {
    @Test
    fun trimsAndCollapsesWhitespace() {
        assertEquals("Daft Punk", AppleMusicQueryPolicy.normalize("  Daft   Punk \n"))
    }

    @Test
    fun rejectsBlankAndTooShortQueries() {
        assertNull(AppleMusicQueryPolicy.normalize(""))
        assertNull(AppleMusicQueryPolicy.normalize("  "))
        assertNull(AppleMusicQueryPolicy.normalize("a"))
    }

    @Test
    fun enforcesMaximumQueryLength() {
        assertNull(AppleMusicQueryPolicy.normalize("x".repeat(121)))
        assertEquals("x".repeat(120), AppleMusicQueryPolicy.normalize("x".repeat(120)))
    }

    @Test
    fun requestSpacingStaysBelowAppleDocumentedApproximateRateLimit() {
        assertEquals(3_100L, AppleMusicQueryPolicy.MIN_REQUEST_INTERVAL_MS)
        assertEquals(0L, AppleMusicQueryPolicy.delayUntilAllowed(10_000L, 9_000L))
        assertEquals(500L, AppleMusicQueryPolicy.delayUntilAllowed(10_000L, 10_500L))
        assertEquals(13_100L, AppleMusicQueryPolicy.nextAllowedAt(10_000L, 0L))
        assertEquals(16_200L, AppleMusicQueryPolicy.nextAllowedAt(10_000L, 13_100L))
    }

    @Test
    fun resultLimitIsBoundedForMobileSearchUi() {
        assertEquals(25, AppleMusicQueryPolicy.RESULT_LIMIT)
    }

    @Test
    fun albumTrackLookupHasASeparateBoundedPageSize() {
        assertEquals(100, AppleMusicQueryPolicy.ALBUM_TRACK_LIMIT_FOR_TESTS)
    }
}
