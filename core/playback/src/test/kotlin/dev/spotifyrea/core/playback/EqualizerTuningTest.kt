package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerTuningTest {

    @Test
    fun exposesTenAscendingStandardBands() {
        assertEquals(10, EqualizerBands.COUNT)
        assertEquals(
            listOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f),
            EqualizerBands.FREQUENCIES_HZ
        )
        assertTrue(EqualizerBands.FREQUENCIES_HZ.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun presetsContainTenInRangeBandsAndSafePreamp() {
        EqualizerPreset.entries.forEach { preset ->
            assertEquals(preset.name, 10, preset.gainsDb.size)
            assertTrue(preset.gainsDb.all { it in EqualizerBands.MIN_DB..EqualizerBands.MAX_DB })
            assertTrue(preset.preampDb in EqualizerBands.PREAMP_MIN_DB..EqualizerBands.PREAMP_MAX_DB)
        }
    }

    @Test
    fun tuningDefensivelyCopiesAndClampsItsInput() {
        val input = MutableList(10) { 0f }
        input[0] = 50f
        val tuning = EqualizerTuning(input, -40f)
        input[1] = 10f

        assertEquals(12f, tuning.gainsDb[0])
        assertEquals(0f, tuning.gainsDb[1])
        assertEquals(-12f, tuning.preampDb)
    }

    @Test
    fun detectsFlatCurveAndNonFlatGain() {
        assertTrue(EqualizerTuning.FLAT.isFlat)
        assertFalse(EqualizerTuning(listOf(0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0f).isFlat)
        assertFalse(EqualizerTuning(List(10) { 0f }, -1f).isFlat)
    }

    @Test
    fun zeroGainProducesIdentityCoefficientsExactly() {
        assertEquals(BiquadCoefficients.IDENTITY, BiquadCoefficients.peaking(1_000f, 48_000, 0f))
    }

    @Test
    fun peakingCoefficientsAreFiniteAndStableAcrossBandsAndSampleRates() {
        val sampleRates = listOf(22_050, 44_100, 48_000, 96_000)
        for (sampleRate in sampleRates) {
            for (frequency in EqualizerBands.FREQUENCIES_HZ) {
                for (gain in listOf(-12f, -6f, 6f, 12f)) {
                    val coefficients = BiquadCoefficients.peaking(frequency, sampleRate, gain)
                    val values = listOf(
                        coefficients.b0, coefficients.b1, coefficients.b2,
                        coefficients.a1, coefficients.a2
                    )
                    assertTrue("sampleRate=$sampleRate frequency=$frequency gain=$gain", values.all(Float::isFinite))
                    assertTrue("a2 inside unit circle", kotlin.math.abs(coefficients.a2) < 1f)
                    assertTrue("positive denominator at z=1", 1f + coefficients.a1 + coefficients.a2 > 0f)
                    assertTrue("positive denominator at z=-1", 1f - coefficients.a1 + coefficients.a2 > 0f)
                }
            }
        }
    }

    @Test
    fun nearNyquistBandIsClampedToAValidFrequency() {
        val highBandAtLowRate = BiquadCoefficients.peaking(16_000f, 22_050, 8f)
        val clampedBand = BiquadCoefficients.peaking(9_922.5f, 22_050, 8f)
        assertEquals(clampedBand, highBandAtLowRate)
        assertNotNull(highBandAtLowRate)
        assertNotEquals(BiquadCoefficients.IDENTITY, highBandAtLowRate)
    }
}
