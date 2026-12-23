package dev.spotifyrea.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsOffsetPolicyTest {

    @Test
    fun positiveOffsetMovesLinesLater() {
        val parsed = LrcParser.parse("[00:01.00]One\n[00:02.00]Two")
        val adjusted = LyricsOffsetPolicy.applyManualOffset(parsed, 250L)

        assertEquals(listOf(1_250L, 2_250L), adjusted.lines.map { it.timestampMs })
        assertEquals(listOf(1_000L, 2_000L), parsed.lines.map { it.timestampMs })
    }

    @Test
    fun negativeOffsetMovesLinesEarlierAndClampsAtZero() {
        val parsed = LrcParser.parse("[00:01.00]One\n[00:02.00]Two")
        val adjusted = LyricsOffsetPolicy.applyManualOffset(parsed, -1_500L)

        assertEquals(listOf(0L, 500L), adjusted.lines.map { it.timestampMs })
    }

    @Test
    fun stableSortPreservesOrderWhenOffsetClampsMultipleLinesToZero() {
        val parsed = LrcParser.parse("[00:01.00]First\n[00:01.20]Second")
        val adjusted = LyricsOffsetPolicy.applyManualOffset(parsed, -5_000L)

        assertEquals(listOf("First", "Second"), adjusted.lines.map { it.text })
        assertEquals(listOf(0L, 0L), adjusted.lines.map { it.timestampMs })
    }

    @Test
    fun offsetAdjustmentClampsToTenMinutesInEitherDirection() {
        assertEquals(
            LyricsOffsetPolicy.MAX_MANUAL_OFFSET_MS,
            LyricsOffsetPolicy.adjustOffset(Long.MAX_VALUE, Long.MAX_VALUE)
        )
        assertEquals(
            -LyricsOffsetPolicy.MAX_MANUAL_OFFSET_MS,
            LyricsOffsetPolicy.adjustOffset(Long.MIN_VALUE, Long.MIN_VALUE)
        )
    }

    @Test
    fun timestampAdditionSaturatesInsteadOfWrapping() {
        val parsed = LrcParser.parse("[153722867280912:00]Far future")
        val adjusted = LyricsOffsetPolicy.applyManualOffset(
            parsed,
            LyricsOffsetPolicy.MAX_MANUAL_OFFSET_MS
        )

        assertEquals(Long.MAX_VALUE, adjusted.lines.single().timestampMs)
    }

    @Test
    fun zeroOffsetReturnsOriginalTimeline() {
        val parsed = LrcParser.parse("[00:01.00]One")
        assertEquals(parsed, LyricsOffsetPolicy.applyManualOffset(parsed, 0L))
    }
}
