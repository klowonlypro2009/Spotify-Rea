package dev.spotifyrea.core.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Ten centre frequencies used by the graphic equalizer, in Hz. */
object EqualizerBands {
    val FREQUENCIES_HZ: List<Float> = listOf(
        31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f
    )
    const val COUNT = 10
    const val MIN_DB = -12f
    const val MAX_DB = 12f
    const val PREAMP_MIN_DB = -12f
    const val PREAMP_MAX_DB = 12f
}

/**
 * Standard listening curves. They are independent REA presets; users can edit any band
 * and the preamp to create a Custom curve.
 */
enum class EqualizerPreset(
    val gainsDb: List<Float>,
    val preampDb: Float
) {
    FLAT(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0f),
    BASS_BOOST(listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f), -5f),
    BASS_CUT(listOf(-6f, -5f, -4f, -2f, 0f, 0f, 0f, 0f, 0f, 0f), 0f),
    TREBLE_BOOST(listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f), -5f),
    TREBLE_CUT(listOf(0f, 0f, 0f, 0f, 0f, -1f, -2f, -4f, -5f, -6f), 0f),
    VOCAL(listOf(-2f, -2f, -1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f), -3f),
    ROCK(listOf(5f, 4f, 2f, -1f, -2f, -1f, 1f, 3f, 4f, 5f), -4f),
    POP(listOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f), -3f),
    JAZZ(listOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f), -2f),
    CLASSICAL(listOf(3f, 2f, 1f, 0f, 0f, 0f, -1f, -1f, 1f, 2f), -2f),
    ELECTRONIC(listOf(5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f), -4f),
    HIP_HOP(listOf(5f, 4f, 2f, 3f, -1f, -1f, 1f, -1f, 2f, 3f), -4f),
    ACOUSTIC(listOf(4f, 4f, 3f, 1f, 2f, 1f, 3f, 3f, 3f, 2f), -4f),
    SPOKEN_WORD(listOf(-4f, -3f, 0f, 1f, 3f, 4f, 4f, 3f, 1f, -2f), -3f),
    CUSTOM(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0f)
}

/** Immutable, range-checked equalizer settings published atomically to the audio thread. */
class EqualizerTuning(gainsDb: List<Float>, preampDb: Float) {
    val gainsDb: List<Float> = List(EqualizerBands.COUNT) { index ->
        (gainsDb.getOrNull(index) ?: 0f).takeIf(Float::isFinite)?.coerceIn(
            EqualizerBands.MIN_DB, EqualizerBands.MAX_DB
        ) ?: 0f
    }
    val preampDb: Float = preampDb.takeIf(Float::isFinite)?.coerceIn(
        EqualizerBands.PREAMP_MIN_DB, EqualizerBands.PREAMP_MAX_DB
    ) ?: 0f

    val isFlat: Boolean
        get() = kotlin.math.abs(preampDb) < FLAT_EPSILON &&
            gainsDb.all { kotlin.math.abs(it) < FLAT_EPSILON }

    companion object {
        const val FLAT_EPSILON = 0.001f
        val FLAT = EqualizerTuning(EqualizerPreset.FLAT.gainsDb, 0f)
    }
}

/** The UI/storage thread replaces this whole immutable value; the PCM thread only reads it. */
object EqualizerRuntime {
    @Volatile
    var current: EqualizerTuning? = null
}

/** Normalized direct-form-I biquad coefficients for a peaking-EQ section. */
data class BiquadCoefficients(
    val b0: Float,
    val b1: Float,
    val b2: Float,
    val a1: Float,
    val a2: Float
) {
    companion object {
        val IDENTITY = BiquadCoefficients(1f, 0f, 0f, 0f, 0f)

        /**
         * RBJ peaking-EQ design. Frequencies at/above Nyquist are safely clamped below it.
         * A gain of exactly 0 dB returns identity coefficients without floating-point drift.
         */
        fun peaking(
            frequencyHz: Float,
            sampleRateHz: Int,
            gainDb: Float,
            q: Float = 1.0f
        ): BiquadCoefficients {
            if (sampleRateHz <= 0 || !frequencyHz.isFinite() || !gainDb.isFinite() ||
                !q.isFinite() || q <= 0f || kotlin.math.abs(gainDb) < EqualizerTuning.FLAT_EPSILON
            ) return IDENTITY

            val nyquistSafe = (sampleRateHz * 0.45f).coerceAtLeast(1f)
            val frequency = frequencyHz.coerceIn(1f, nyquistSafe)
            val gain = gainDb.coerceIn(EqualizerBands.MIN_DB, EqualizerBands.MAX_DB)
            val amplitude = 10.0.pow((gain / 40.0).toDouble()).toFloat()
            val omega = (2.0 * PI * frequency / sampleRateHz).toFloat()
            val cosine = cos(omega)
            val alpha = sin(omega) / (2f * q)

            val a0 = 1f + alpha / amplitude
            if (!a0.isFinite() || kotlin.math.abs(a0) < 1e-12f) return IDENTITY

            return BiquadCoefficients(
                b0 = (1f + alpha * amplitude) / a0,
                b1 = (-2f * cosine) / a0,
                b2 = (1f - alpha * amplitude) / a0,
                a1 = (-2f * cosine) / a0,
                a2 = (1f - alpha / amplitude) / a0
            )
        }
    }
}
