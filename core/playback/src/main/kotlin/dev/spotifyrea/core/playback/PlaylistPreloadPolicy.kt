package dev.spotifyrea.core.playback

import androidx.media3.common.Player

/**
 * Configuration policy for Media3's single-player next-item playlist preloader.
 *
 * This reduces the time needed to begin the next item; it does not overlap or
 * mix audio and must never be presented as crossfade.
 */
object PlaylistPreloadPolicy {
    const val TARGET_PRELOAD_DURATION_US = 3_000_000L

    /**
     * Returns the configured preload target, or null when preloading should be disabled.
     *
     * A single-item queue has no distinct next item. Repeat One also deliberately
     * bypasses preloading to avoid preparing the current item as its own successor.
     */
    fun targetPreloadDurationUs(
        enabled: Boolean,
        mediaItemCount: Int,
        repeatMode: Int
    ): Long? {
        if (!enabled || mediaItemCount < 2 || repeatMode == Player.REPEAT_MODE_ONE) return null
        return TARGET_PRELOAD_DURATION_US
    }
}
