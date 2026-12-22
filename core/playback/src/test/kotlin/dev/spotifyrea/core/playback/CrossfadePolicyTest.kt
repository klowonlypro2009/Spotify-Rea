package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CrossfadePolicyTest {

    private fun request(
        enabled: Boolean = true,
        configuredDurationMs: Long = 5_000L,
        queueSize: Int = 4,
        currentIndex: Int = 1,
        nextIndex: Int = 2,
        currentDurationMs: Long? = 180_000L,
        nextDurationMs: Long? = 150_000L,
        currentIsLive: Boolean = false,
        nextIsLive: Boolean = false
    ) = CrossfadePolicy.Request(
        enabled = enabled,
        configuredDurationMs = configuredDurationMs,
        queueSize = queueSize,
        currentIndex = currentIndex,
        nextIndex = nextIndex,
        currentDurationMs = currentDurationMs,
        nextDurationMs = nextDurationMs,
        currentIsLive = currentIsLive,
        nextIsLive = nextIsLive
    )

    @Test
    fun eligibleTransitionStartsAtTheEndOfTheCurrentTrack() {
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 175_000L, durationMs = 5_000L),
            CrossfadePolicy.window(request())
        )
    }

    @Test
    fun shortTrackClampsOverlapToHalfOfTheShortestTrack() {
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 2_000L, durationMs = 2_000L),
            CrossfadePolicy.window(request(currentDurationMs = 4_000L, nextDurationMs = 20_000L))
        )
    }

    @Test
    fun disabledCrossfadeIsNeverEligible() {
        assertNull(CrossfadePolicy.window(request(enabled = false)))
    }

    @Test
    fun oneItemQueueAndRepeatOneTraversalAreNotEligible() {
        assertNull(CrossfadePolicy.window(request(queueSize = 1, currentIndex = 0, nextIndex = 0)))
        assertNull(CrossfadePolicy.window(request(nextIndex = 1, currentIndex = 1)))
    }

    @Test
    fun missingOrInvalidNextEntryIsNotEligible() {
        assertNull(CrossfadePolicy.window(request(nextIndex = -1)))
        assertNull(CrossfadePolicy.window(request(nextIndex = 4)))
    }

    @Test
    fun unknownOrInvalidDurationsAreNotEligible() {
        assertNull(CrossfadePolicy.window(request(currentDurationMs = null)))
        assertNull(CrossfadePolicy.window(request(nextDurationMs = null)))
        assertNull(CrossfadePolicy.window(request(currentDurationMs = 0L)))
        assertNull(CrossfadePolicy.window(request(nextDurationMs = -1L)))
    }

    @Test
    fun liveItemsAreNotEligible() {
        assertNull(CrossfadePolicy.window(request(currentIsLive = true)))
        assertNull(CrossfadePolicy.window(request(nextIsLive = true)))
    }

    @Test
    fun configuredDurationMustStayWithinSupportedBounds() {
        assertNull(CrossfadePolicy.window(request(configuredDurationMs = 999L)))
        assertNull(CrossfadePolicy.window(request(configuredDurationMs = 10_001L)))
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 179_000L, durationMs = 1_000L),
            CrossfadePolicy.window(request(configuredDurationMs = 1_000L))
        )
    }

    @Test
    fun veryShortItemsAreRejectedInsteadOfProducingAZeroLengthWindow() {
        assertNull(CrossfadePolicy.window(request(currentDurationMs = 300L, nextDurationMs = 300L)))
    }

    @Test
    fun repeatAllWrapToAnotherQueueEntryCanBeEligible() {
        // The caller supplies Player.nextMediaItemIndex; wrap to index zero is valid.
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 175_000L, durationMs = 5_000L),
            CrossfadePolicy.window(request(currentIndex = 3, nextIndex = 0))
        )
    }

    @Test
    fun currentIndexAndQueueSizeMustDescribeAnExistingQueueEntry() {
        assertNull(CrossfadePolicy.window(request(currentIndex = -1)))
        assertNull(CrossfadePolicy.window(request(currentIndex = 4)))
        assertNull(CrossfadePolicy.window(request(queueSize = 0)))
        assertNull(CrossfadePolicy.window(request(queueSize = -1)))
    }

    @Test
    fun nextTrackDurationAlsoClampsTheOverlap() {
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 177_000L, durationMs = 3_000L),
            CrossfadePolicy.window(request(currentDurationMs = 180_000L, nextDurationMs = 6_000L))
        )
    }

    @Test
    fun maximumConfiguredDurationIsAcceptedAndApplied() {
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 170_000L, durationMs = 10_000L),
            CrossfadePolicy.window(
                request(configuredDurationMs = CrossfadePolicy.MAX_CONFIGURED_DURATION_MS)
            )
        )
    }

    @Test
    fun effectiveOverlapAtMinimumBoundaryIsAcceptedButBelowItIsRejected() {
        assertEquals(
            CrossfadePolicy.Window(startPositionMs = 250L, durationMs = 250L),
            CrossfadePolicy.window(request(currentDurationMs = 500L, nextDurationMs = 500L))
        )
        assertNull(
            CrossfadePolicy.window(request(currentDurationMs = 498L, nextDurationMs = 498L))
        )
    }

}
