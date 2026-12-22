package dev.spotifyrea.app

internal object MusicBrainzQueryPolicy {
    const val MIN_QUERY_LENGTH = 2
    const val MAX_QUERY_LENGTH = 120
    const val SEARCH_PAGE_SIZE = 20
    const val MIN_REQUEST_INTERVAL_MS = 1_000L

    fun normalize(query: String): String? {
        val value = query.trim().replace(Regex("\\s+"), " ")
        return value.takeIf { it.length in MIN_QUERY_LENGTH..MAX_QUERY_LENGTH }
    }

    fun delayUntilAllowed(nowMs: Long, nextAllowedAtMs: Long): Long =
        (nextAllowedAtMs - nowMs).coerceAtLeast(0L)

    fun nextAllowedAt(nowMs: Long, previousNextAllowedAtMs: Long): Long =
        maxOf(nowMs, previousNextAllowedAtMs) + MIN_REQUEST_INTERVAL_MS
}
