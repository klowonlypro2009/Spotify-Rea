package dev.spotifyrea.core.playback

/**
 * Pure eligibility and timing rules for a future local-audio crossfade.
 *
 * This policy does not create players, mix audio, or schedule transitions.
 * The caller must provide the next index from the active Player traversal so
 * Smart Shuffle and repeat modes are respected.
 */
object CrossfadePolicy {

    const val MIN_CONFIGURED_DURATION_MS = 1_000L
    const val MAX_CONFIGURED_DURATION_MS = 10_000L
    private const val MIN_EFFECTIVE_DURATION_MS = 250L

    data class Request(
        val enabled: Boolean,
        val configuredDurationMs: Long,
        val queueSize: Int,
        val currentIndex: Int,
        val nextIndex: Int,
        val currentDurationMs: Long?,
        val nextDurationMs: Long?,
        val currentIsLive: Boolean = false,
        val nextIsLive: Boolean = false
    )

    data class Window(
        val startPositionMs: Long,
        val durationMs: Long
    )

    /**
     * Returns null when the transition is not safe or meaningful.
     *
     * The requested overlap is capped at half of either track so a short
     * source is not entirely consumed by its transition.
     */
    fun window(request: Request): Window? {
        if (!request.enabled) return null
        if (request.configuredDurationMs !in MIN_CONFIGURED_DURATION_MS..MAX_CONFIGURED_DURATION_MS) return null
        if (request.queueSize < 2) return null
        if (request.currentIndex !in 0 until request.queueSize) return null
        if (request.nextIndex !in 0 until request.queueSize) return null
        if (request.nextIndex == request.currentIndex) return null
        if (request.currentIsLive || request.nextIsLive) return null

        val currentDuration = request.currentDurationMs?.takeIf { it > 0L } ?: return null
        val nextDuration = request.nextDurationMs?.takeIf { it > 0L } ?: return null
        val effectiveDuration = minOf(
            request.configuredDurationMs,
            currentDuration / 2L,
            nextDuration / 2L
        )
        if (effectiveDuration < MIN_EFFECTIVE_DURATION_MS) return null

        return Window(
            startPositionMs = currentDuration - effectiveDuration,
            durationMs = effectiveDuration
        )
    }
}
