package dev.spotifyrea.core.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Calculates complementary equal-power gains for a two-source crossfade.
 *
 * This is a pure policy only. It does not create players, schedule a transition,
 * own audio focus, or guarantee that real-world summed audio cannot clip.
 */
object CrossfadeGainPolicy {

    data class Gains(
        val outgoing: Float,
        val incoming: Float
    )

    /**
     * Returns the outgoing and incoming source gains at [progress].
     *
     * Progress is clamped to [0, 1]. The curve uses cosine/sine quarter-waves,
     * so the sum of squared gains is one throughout the overlap.
     */
    fun at(progress: Float): Gains {
        require(progress.isFinite()) { "progress must be finite" }

        val clampedProgress = progress.coerceIn(0f, 1f)
        if (clampedProgress <= 0f) return Gains(outgoing = 1f, incoming = 0f)
        if (clampedProgress >= 1f) return Gains(outgoing = 0f, incoming = 1f)

        val angle = clampedProgress.toDouble() * (PI / 2.0)
        return Gains(
            outgoing = cos(angle).toFloat(),
            incoming = sin(angle).toFloat()
        )
    }
}
