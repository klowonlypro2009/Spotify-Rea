package dev.spotifyrea.core.playback

/**
 * Time calculations for the sleep timer.
 *
 * The timer uses an epoch deadline so its schedule can be restored when the
 * playback service is recreated. Android's Handler remains responsible for
 * waking the service-side check while the service is alive.
 */
object SleepTimerPolicy {
    const val MIN_DURATION_MS = 60_000L
    const val MAX_DURATION_MS = 24L * 60L * 60L * 1_000L

    fun deadline(nowEpochMs: Long, durationMs: Long): Long? {
        if (nowEpochMs < 0L) return null
        if (durationMs !in MIN_DURATION_MS..MAX_DURATION_MS) return null
        if (nowEpochMs > Long.MAX_VALUE - durationMs) return null
        return nowEpochMs + durationMs
    }

    fun remainingMs(nowEpochMs: Long, deadlineEpochMs: Long): Long =
        (deadlineEpochMs - nowEpochMs).coerceAtLeast(0L)

    fun isExpired(nowEpochMs: Long, deadlineEpochMs: Long): Boolean =
        nowEpochMs >= deadlineEpochMs
}
