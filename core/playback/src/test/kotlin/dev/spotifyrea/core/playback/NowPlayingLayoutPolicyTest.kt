package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class NowPlayingLayoutPolicyTest {

    @Test
    fun artworkSizeIsCappedByDisplayHeightAndMaximum() {
        assertEquals(288, NowPlayingLayoutPolicy.artworkSizeDp(
            availableWidthDp = 500,
            displayHeightDp = 800
        ))
        assertEquals(310, NowPlayingLayoutPolicy.artworkSizeDp(
            availableWidthDp = 500,
            displayHeightDp = 1_000
        ))
    }

    @Test
    fun narrowContentWidthTakesPrecedence() {
        assertEquals(220, NowPlayingLayoutPolicy.artworkSizeDp(
            availableWidthDp = 220,
            displayHeightDp = 1_000
        ))
    }

    @Test
    fun compactDisplayCanShrinkBelowFormerFixedMinimum() {
        assertEquals(129, NowPlayingLayoutPolicy.artworkSizeDp(
            availableWidthDp = 300,
            displayHeightDp = 360
        ))
    }

    @Test
    fun artworkTopMarginAdaptsToWindowHeight() {
        assertEquals(16, NowPlayingLayoutPolicy.artworkTopMarginDp(599))
        assertEquals(24, NowPlayingLayoutPolicy.artworkTopMarginDp(600))
        assertEquals(24, NowPlayingLayoutPolicy.artworkTopMarginDp(839))
        assertEquals(28, NowPlayingLayoutPolicy.artworkTopMarginDp(840))
    }
}
