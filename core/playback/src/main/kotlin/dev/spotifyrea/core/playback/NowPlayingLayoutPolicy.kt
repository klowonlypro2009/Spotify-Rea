package dev.spotifyrea.core.playback

/**
 * Responsive size and vertical placement rules for the main Now Playing artwork.
 *
 * All dimensions are expressed in density-independent pixels so the policy can
 * be tested without Android UI classes.
 */
object NowPlayingLayoutPolicy {

    private const val MAX_ARTWORK_SIZE_DP = 310
    private const val HEIGHT_FRACTION = 0.36f

    /**
     * Returns a square artwork size that fits both the content width and the
     * usable display height. There is intentionally no fixed minimum: a small
     * window must be allowed to shrink the artwork rather than force clipping.
     */
    fun artworkSizeDp(availableWidthDp: Int, displayHeightDp: Int): Int {
        require(availableWidthDp > 0) { "availableWidthDp must be positive" }
        require(displayHeightDp > 0) { "displayHeightDp must be positive" }

        val heightLimit = (displayHeightDp * HEIGHT_FRACTION).toInt().coerceAtLeast(1)
        return minOf(MAX_ARTWORK_SIZE_DP, availableWidthDp, heightLimit)
    }

    /**
     * Leaves a little more breathing room above the cover on full-height
     * displays, while compact windows retain enough room for the controls.
     */
    fun artworkTopMarginDp(displayHeightDp: Int): Int {
        require(displayHeightDp > 0) { "displayHeightDp must be positive" }

        return when {
            displayHeightDp < 600 -> 16
            displayHeightDp < 840 -> 24
            else -> 28
        }
    }
}
