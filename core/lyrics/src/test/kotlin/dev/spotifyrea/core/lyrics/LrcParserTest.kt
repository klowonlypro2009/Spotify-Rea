package dev.spotifyrea.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesMetadataAndTimestampPrecision() {
        val parsed = LrcParser.parse(
            "[ti:Song]\n[ar:Artist]\n[al:Album]\n[by:Editor]\n[00:01.2]One\n[00:02.34]Two\n[00:03.456]Three"
        )

        assertEquals("Song", parsed.metadata.title)
        assertEquals("Artist", parsed.metadata.artist)
        assertEquals("Album", parsed.metadata.album)
        assertEquals("Editor", parsed.metadata.by)
        assertEquals(listOf(1_200L, 2_340L, 3_456L), parsed.lines.map { it.timestampMs })
    }

    @Test
    fun supportsMultipleTimestampsOnOneSourceLine() {
        val parsed = LrcParser.parse("[00:01.00][00:03.00]Repeated")
        assertEquals(
            listOf(
                TimedLyricLine(1_000L, "Repeated"),
                TimedLyricLine(3_000L, "Repeated")
            ),
            parsed.lines
        )
    }

    @Test
    fun sortsOutOfOrderSourceLinesByTimestamp() {
        val parsed = LrcParser.parse("[00:04.00]Later\n[00:01.00]Earlier")
        assertEquals(listOf("Earlier", "Later"), parsed.lines.map { it.text })
    }

    @Test
    fun preservesStableOrderForIdenticalTimestamps() {
        val parsed = LrcParser.parse("[00:01.00]First\n[00:01.00]Second")
        assertEquals(listOf("First", "Second"), parsed.lines.map { it.text })
    }

    @Test
    fun appliesPositiveOffset() {
        val parsed = LrcParser.parse("[offset:+250]\n[00:01.00]Line")
        assertEquals(1_250L, parsed.lines.single().timestampMs)
        assertEquals(250L, parsed.metadata.offsetMs)
    }

    @Test
    fun appliesNegativeOffsetAndClampsAtZero() {
        val parsed = LrcParser.parse("[offset:-2000]\n[00:01.00]First\n[00:03.00]Second")
        assertEquals(listOf(0L, 1_000L), parsed.lines.map { it.timestampMs })
    }

    @Test
    fun clampsUnreasonableOffset() {
        val parsed = LrcParser.parse("[offset:9999999]\n[00:00.00]Line")
        assertEquals(LrcParser.MAX_OFFSET_MS, parsed.metadata.offsetMs)
        assertEquals(LrcParser.MAX_OFFSET_MS, parsed.lines.single().timestampMs)
    }

    @Test
    fun readsAdditionalMetadataTags() {
        val parsed = LrcParser.parse("[re:Enhanced LRC]\n[ve:1.0]\n[00:00.00]Line")
        assertEquals("Enhanced LRC", parsed.metadata.extras["re"])
        assertEquals("1.0", parsed.metadata.extras["ve"])
    }

    @Test
    fun rejectsAFileWithoutTimedLines() {
        assertThrows(IllegalArgumentException::class.java) {
            LrcParser.parse("[ti:Metadata only]\n[ar:No time tags]")
        }
    }

    @Test
    fun rejectsInvalidSecondsAndDoesNotTreatThemAsTimes() {
        assertThrows(IllegalArgumentException::class.java) {
            LrcParser.parse("[00:75.00]Not a timestamp")
        }
    }

    @Test
    fun rejectsTimestampThatWouldOverflowLongMilliseconds() {
        assertThrows(IllegalArgumentException::class.java) {
            LrcParser.parse("[153722867280913:00]Too far")
        }
    }

    @Test
    fun positiveOffsetSaturatesInsteadOfOverflowing() {
        val parsed = LrcParser.parse(
            "[offset:600000]\n[153722867280912:00]Far future"
        )
        assertEquals(Long.MAX_VALUE, parsed.lines.single().timestampMs)
    }

    @Test
    fun capsExpandedTimedLinesEvenWhenTheyShareOneSourceLine() {
        val repeatedTimestampLine = "[00:01]".repeat(LrcParser.MAX_TIMED_LINES + 1) + "Repeated"
        assertThrows(IllegalArgumentException::class.java) {
            LrcParser.parse(repeatedTimestampLine)
        }
    }

    @Test
    fun enforcesSourceSizeLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            LrcParser.parse("x".repeat(LrcParser.MAX_SOURCE_CHARS + 1))
        }
    }

    @Test
    fun timelineFindsLastLineAtOrBeforePosition() {
        val lines = listOf(
            TimedLyricLine(1_000L, "One"),
            TimedLyricLine(2_000L, "Two"),
            TimedLyricLine(4_000L, "Four")
        )

        assertEquals(-1, LyricTimeline.currentIndex(lines, 999L))
        assertEquals(0, LyricTimeline.currentIndex(lines, 1_500L))
        assertEquals(1, LyricTimeline.currentIndex(lines, 3_999L))
        assertEquals(2, LyricTimeline.currentIndex(lines, 4_000L))
        assertEquals(2, LyricTimeline.currentIndex(lines, 9_000L))
    }

    @Test
    fun handlesEmptyTimeline() {
        assertEquals(-1, LyricTimeline.currentIndex(emptyList(), 10_000L))
    }
}
