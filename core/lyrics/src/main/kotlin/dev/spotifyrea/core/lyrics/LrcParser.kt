package dev.spotifyrea.core.lyrics

data class LyricsMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val by: String? = null,
    val offsetMs: Long = 0L,
    val extras: Map<String, String> = emptyMap()
)

data class TimedLyricLine(
    val timestampMs: Long,
    val text: String
)

data class ParsedLyrics(
    val metadata: LyricsMetadata,
    val lines: List<TimedLyricLine>
)

/**
 * Parses user-provided LRC text. This parser performs no network requests and does not
 * retrieve lyrics from a provider.
 */
object LrcParser {
    const val MAX_SOURCE_CHARS = 256_000
    const val MAX_LINES = 10_000
    const val MAX_OFFSET_MS = 600_000L

    private val timestampPrefix = Regex("""^\[(\d+):(\d{2})(?:[.:](\d{1,3}))?\]""")
    private val metadataLine = Regex("""^\[([A-Za-z][A-Za-z0-9_-]*):(.*)]$""")

    fun parse(source: String): ParsedLyrics {
        require(source.isNotBlank()) { "The LRC file is empty." }
        require(source.length <= MAX_SOURCE_CHARS) { "The LRC file is too large." }
        require(source.count { it == '\n' } + 1 <= MAX_LINES) { "The LRC file has too many lines." }

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var by: String? = null
        var offsetMs = 0L
        val extras = linkedMapOf<String, String>()
        val rawLines = mutableListOf<TimedLyricLine>()

        source.lineSequence().forEach { rawLine ->
            val line = rawLine.removeSuffix("\r")
            var remainder = line
            val timestamps = mutableListOf<Long>()

            while (true) {
                val match = timestampPrefix.find(remainder) ?: break
                val minutes = match.groupValues[1].toLongOrNull() ?: break
                val seconds = match.groupValues[2].toIntOrNull() ?: break
                if (seconds !in 0..59) break

                val fraction = match.groupValues[3]
                val fractionMs = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100L
                    2 -> fraction.toLong() * 10L
                    else -> fraction.toLong()
                }
                val timestampMs = try {
                    Math.addExact(
                        Math.addExact(Math.multiplyExact(minutes, 60_000L), seconds * 1_000L),
                        fractionMs
                    )
                } catch (_: ArithmeticException) {
                    throw IllegalArgumentException("An LRC timestamp is too large.")
                }
                timestamps += timestampMs
                remainder = remainder.substring(match.range.last + 1)
            }

            if (timestamps.isNotEmpty()) {
                require(rawLines.size + timestamps.size <= MAX_LINES) {
                    "The LRC file has too many timed lyric lines."
                }
                timestamps.forEach { timestamp ->
                    rawLines += TimedLyricLine(timestamp, remainder.trimEnd())
                }
                return@forEach
            }

            val metadataMatch = metadataLine.matchEntire(line) ?: return@forEach
            val key = metadataMatch.groupValues[1].lowercase()
            val value = metadataMatch.groupValues[2].trim()
            when (key) {
                "ti" -> title = value
                "ar" -> artist = value
                "al" -> album = value
                "by" -> by = value
                "offset" -> offsetMs = value.toLongOrNull()
                    ?.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS) ?: offsetMs
                else -> extras[key] = value
            }
        }

        require(rawLines.isNotEmpty()) { "No timed lyric lines were found in this LRC file." }

        val adjusted = rawLines.map { line ->
            val adjustedTimestamp = try {
                Math.addExact(line.timestampMs, offsetMs)
            } catch (_: ArithmeticException) {
                throw IllegalArgumentException("An LRC timestamp plus its offset is too large.")
            }
            line.copy(timestampMs = adjustedTimestamp.coerceAtLeast(0L))
        }.sortedBy { it.timestampMs }

        return ParsedLyrics(
            metadata = LyricsMetadata(
                title = title,
                artist = artist,
                album = album,
                by = by,
                offsetMs = offsetMs,
                extras = extras.toMap()
            ),
            lines = adjusted
        )
    }
}

/** Returns the last line whose timestamp is not later than the playback position. */
object LyricTimeline {
    fun currentIndex(lines: List<TimedLyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timestampMs) return -1

        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val middle = low + (high - low) / 2
            if (lines[middle].timestampMs <= positionMs) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }
}
