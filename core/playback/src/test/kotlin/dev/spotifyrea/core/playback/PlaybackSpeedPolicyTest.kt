package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSpeedPolicyTest {

    @Test
    fun exposesExpectedPresetsInAscendingOrder() {
        assertEquals(
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f),
            PlaybackSpeedPolicy.PRESETS
        )
        assertTrue(PlaybackSpeedPolicy.PRESETS.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun normalSpeedIsTheDefault() {
        assertEquals(1.0f, PlaybackSpeedPolicy.DEFAULT_SPEED)
        assertEquals(1.0f, PlaybackSpeedPolicy.normalize(1.0f)!!)
    }

    @Test
    fun acceptsOnlySupportedFinitePresets() {
        PlaybackSpeedPolicy.PRESETS.forEach { assertEquals(it, PlaybackSpeedPolicy.normalize(it)!!) }
        assertNull(PlaybackSpeedPolicy.normalize(0.0f))
        assertNull(PlaybackSpeedPolicy.normalize(-1.0f))
        assertNull(PlaybackSpeedPolicy.normalize(1.1f))
        assertNull(PlaybackSpeedPolicy.normalize(Float.NaN))
        assertNull(PlaybackSpeedPolicy.normalize(Float.POSITIVE_INFINITY))
    }

    @Test
    fun formatsAllPresetLabels() {
        assertEquals("0.5×", PlaybackSpeedPolicy.formatLabel(0.5f))
        assertEquals("0.75×", PlaybackSpeedPolicy.formatLabel(0.75f))
        assertEquals("1×", PlaybackSpeedPolicy.formatLabel(1.0f))
        assertEquals("1.25×", PlaybackSpeedPolicy.formatLabel(1.25f))
        assertEquals("1.5×", PlaybackSpeedPolicy.formatLabel(1.5f))
        assertEquals("1.75×", PlaybackSpeedPolicy.formatLabel(1.75f))
        assertEquals("2×", PlaybackSpeedPolicy.formatLabel(2.0f))
    }
}
