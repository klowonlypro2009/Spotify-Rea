package dev.spotifyrea.core.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Independent real-time 10-band PCM equalizer for the local ExoPlayer audio path.
 *
 * Ten RBJ peaking sections run once per channel. Settings are read as an immutable volatile
 * snapshot, smoothed over short audio blocks to avoid zipper noise, and processed in the
 * AudioTrack PCM path. Unsupported encodings are left to Media3's normal path.
 *
 * When disabled or flat, the input bytes are copied unchanged. This avoids changing audio
 * samples merely because the processor is installed in the sink.
 */
@UnstableApi
class TenBandEqualizerProcessor(
    private val source: () -> EqualizerTuning? = { EqualizerRuntime.current }
) : BaseAudioProcessor() {

    private var channelCount = 0
    private var sampleRateHz = 0
    private var floatPcm = false
    private var stateOne = FloatArray(0)
    private var stateTwo = FloatArray(0)
    private val currentGains = FloatArray(EqualizerBands.COUNT)
    private val coefficients = Array(EqualizerBands.COUNT) { BiquadCoefficients.IDENTITY }
    private var currentPreampDb = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supportedEncoding || inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) {
            channelCount = 0
            sampleRateHz = 0
            return AudioProcessor.AudioFormat.NOT_SET
        }

        channelCount = inputAudioFormat.channelCount
        sampleRateHz = inputAudioFormat.sampleRate
        floatPcm = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        stateOne = FloatArray(channelCount * EqualizerBands.COUNT)
        stateTwo = FloatArray(channelCount * EqualizerBands.COUNT)
        return inputAudioFormat
    }

    override fun onFlush() {
        stateOne.fill(0f)
        stateTwo.fill(0f)
        val initial = source()?.takeUnless { it.isFlat }
        for (band in 0 until EqualizerBands.COUNT) {
            currentGains[band] = initial?.gainsDb?.get(band) ?: 0f
            updateCoefficient(band)
        }
        currentPreampDb = initial?.preampDb ?: 0f
    }

    override fun onReset() {
        channelCount = 0
        sampleRateHz = 0
        stateOne = FloatArray(0)
        stateTwo = FloatArray(0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining() || channelCount <= 0 || sampleRateHz <= 0) return

        val target = source()?.takeUnless { it.isFlat }
        if (target == null && isSettledFlat()) {
            stateOne.fill(0f)
            stateTwo.fill(0f)
            val passthrough = replaceOutputBuffer(inputBuffer.remaining())
            passthrough.put(inputBuffer)
            passthrough.flip()
            return
        }

        val bytesPerSample = if (floatPcm) 4 else 2
        val bytesPerFrame = bytesPerSample * channelCount
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount <= 0) return

        inputBuffer.order(ByteOrder.nativeOrder())
        val output = replaceOutputBuffer(frameCount * bytesPerFrame)
        val targetGains = target?.gainsDb
        val targetPreamp = target?.preampDb ?: 0f

        var processedFrames = 0
        while (processedFrames < frameCount) {
            val blockFrames = min(BLOCK_FRAMES, frameCount - processedFrames)
            smoothToward(targetGains, targetPreamp, blockFrames)
            val preampLinear = 10.0.pow((currentPreampDb / 20.0)).toFloat()

            repeat(blockFrames) {
                for (channel in 0 until channelCount) {
                    var sample = if (floatPcm) {
                        inputBuffer.float
                    } else {
                        inputBuffer.short.toFloat() / 32768f
                    }

                    for (band in 0 until EqualizerBands.COUNT) {
                        val index = channel * EqualizerBands.COUNT + band
                        val c = coefficients[band]
                        val outputSample = c.b0 * sample + stateOne[index]
                        stateOne[index] = c.b1 * sample - c.a1 * outputSample + stateTwo[index]
                        stateTwo[index] = c.b2 * sample - c.a2 * outputSample
                        sample = outputSample
                    }

                    sample = softLimit(sample * preampLinear)
                    if (floatPcm) {
                        output.putFloat(sample)
                    } else {
                        output.putShort((sample * 32768f).toInt().coerceIn(-32768, 32767).toShort())
                    }
                }
            }
            processedFrames += blockFrames
        }
        output.flip()
    }

    private fun smoothToward(targetGains: List<Float>?, targetPreampDb: Float, blockFrames: Int) {
        // Approx. 25 ms ramp independent of the decoded buffer size.
        val fraction = (blockFrames.toFloat() / (sampleRateHz * RAMP_SECONDS)).coerceIn(0f, 1f)
        for (band in 0 until EqualizerBands.COUNT) {
            val target = targetGains?.get(band) ?: 0f
            currentGains[band] += (target - currentGains[band]) * fraction
            updateCoefficient(band)
        }
        currentPreampDb += (targetPreampDb - currentPreampDb) * fraction
    }

    private fun updateCoefficient(band: Int) {
        coefficients[band] = BiquadCoefficients.peaking(
            frequencyHz = EqualizerBands.FREQUENCIES_HZ[band],
            sampleRateHz = sampleRateHz,
            gainDb = currentGains[band],
            q = BAND_Q
        )
    }

    private fun isSettledFlat(): Boolean =
        abs(currentPreampDb) < EqualizerTuning.FLAT_EPSILON &&
            currentGains.all { abs(it) < EqualizerTuning.FLAT_EPSILON }

    /**
     * A gentle saturator protects PCM output from hard clipping when several positive bands
     * combine. Below the knee it is an exact unity transfer; above it, the curve approaches 1.
     */
    private fun softLimit(value: Float): Float {
        val magnitude = abs(value)
        if (magnitude <= LIMIT_KNEE) return value
        val compressed = LIMIT_KNEE + LIMIT_HEADROOM *
            tanh(((magnitude - LIMIT_KNEE) / LIMIT_HEADROOM).toDouble()).toFloat()
        return sign(value) * compressed.coerceAtMost(0.9999f)
    }

    private companion object {
        const val BLOCK_FRAMES = 128
        const val RAMP_SECONDS = 0.025f
        const val BAND_Q = 1.0f
        const val LIMIT_KNEE = 0.97f
        const val LIMIT_HEADROOM = 0.03f
    }
}
