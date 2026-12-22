package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicBrainzQueryPolicyTest {
    @Test fun trimsAndCollapsesWhitespace() {
        assertEquals("Daft Punk", MusicBrainzQueryPolicy.normalize("  Daft   Punk \n"))
    }

    @Test fun rejectsBlankAndTooShortQueries() {
        assertNull(MusicBrainzQueryPolicy.normalize(""))
        assertNull(MusicBrainzQueryPolicy.normalize("  "))
        assertNull(MusicBrainzQueryPolicy.normalize("a"))
    }

    @Test fun enforcesMaximumQueryLength() {
        assertNull(MusicBrainzQueryPolicy.normalize("x".repeat(121)))
        assertEquals("x".repeat(120), MusicBrainzQueryPolicy.normalize("x".repeat(120)))
    }

    @Test fun rateLimitDelayNeverBecomesNegative() {
        assertEquals(0L, MusicBrainzQueryPolicy.delayUntilAllowed(10_000L, 9_000L))
        assertEquals(500L, MusicBrainzQueryPolicy.delayUntilAllowed(10_000L, 10_500L))
    }

    @Test fun reservesOneSecondBetweenRequests() {
        assertEquals(11_000L, MusicBrainzQueryPolicy.nextAllowedAt(10_000L, 0L))
        assertEquals(12_000L, MusicBrainzQueryPolicy.nextAllowedAt(10_000L, 11_000L))
    }
}
