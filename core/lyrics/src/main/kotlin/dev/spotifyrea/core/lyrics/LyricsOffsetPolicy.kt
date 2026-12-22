package dev.spotifyrea.core.lyrics

/**
 * Applies a user calibration offset on top of the LRC file's own [LyricsMetadata.offsetMs].
 *
 * Positive offsets move lyric lines later; negative offsets move them earlier. Arithmetic
 * saturates at the representable timestamp range and never wraps into a negative timestamp.
 */
object LyricsOffsetPolicy {
    const val MAX_MANUAL_OFFSET_MS = 600_000L
    const val STEP_MS = 250L

    fun clampOffset(offsetMs: Long): Long =
        offsetMs.coerceIn(-MAX_MANUAL_OFFSET_MS, MAX_MANUAL_OFFSET_MS)

    fun adjustOffset(currentOffsetMs: Long, deltaMs: Long): Long {
        val current = clampOffset(currentOffsetMs)
        val adjusted = try {
            Math.addExact(current, deltaMs)
        } catch (_: ArithmeticException) {
            if (deltaMs >= 0L) Long.MAX_VALUE else Long.MIN_VALUE
        }
        return clampOffset(adjusted)
    }

    fun applyManualOffset(
        lyrics: ParsedLyrics,
        manualOffsetMs: Long
    ): ParsedLyrics {
        val offset = clampOffset(manualOffsetMs)
        if (offset == 0L || lyrics.lines.isEmpty()) return lyrics

        val adjustedLines = lyrics.lines.map { line ->
            val timestamp = try {
                Math.addExact(line.timestampMs, offset)
            } catch (_: ArithmeticException) {
                if (offset >= 0L) Long.MAX_VALUE else 0L
            }
            line.copy(timestampMs = timestamp.coerceAtLeast(0L))
        }.sortedBy { it.timestampMs }

        return lyrics.copy(lines = adjustedLines)
    }
}
