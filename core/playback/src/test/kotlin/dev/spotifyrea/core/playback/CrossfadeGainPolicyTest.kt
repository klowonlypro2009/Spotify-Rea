package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class CrossfadeGainPolicyTest {

    @Test
    fun startKeepsOutgoingAudioAtFullGain() {
        assertEquals(
            CrossfadeGainPolicy.Gains(outgoing = 1f, incoming = 0f),
            CrossfadeGainPolicy.at(0f)
        )
    }

    @Test
    fun endKeepsIncomingAudioAtFullGain() {
        assertEquals(
            CrossfadeGainPolicy.Gains(outgoing = 0f, incoming = 1f),
            CrossfadeGainPolicy.at(1f)
        )
    }

    @Test
    fun midpointUsesEqualPowerGains() {
        val gains = CrossfadeGainPolicy.at(0.5f)
        val expected = (1.0 / sqrt(2.0)).toFloat()

        assertEquals(expected, gains.outgoing, 0.00001f)
        assertEquals(expected, gains.incoming, 0.00001f)
    }

    @Test
    fun squaredGainsRemainApproximatelyOneThroughoutTheOverlap() {
        for (step in 0..100) {
            val progress = step / 100f
            val gains = CrossfadeGainPolicy.at(progress)
            val power = gains.outgoing * gains.outgoing +
                gains.incoming * gains.incoming

            assertEquals("progress=$progress", 1f, power, 0.00001f)
        }
    }

    @Test
    fun gainsStayBoundedAndMoveInOppositeDirections() {
        var previousOutgoing = 1f
        var previousIncoming = 0f

        for (step in 0..100) {
            val gains = CrossfadeGainPolicy.at(step / 100f)
            assertTrue(gains.outgoing in 0f..1f)
            assertTrue(gains.incoming in 0f..1f)
            assertTrue(gains.outgoing <= previousOutgoing + 0.000001f)
            assertTrue(gains.incoming >= previousIncoming - 0.000001f)
            previousOutgoing = gains.outgoing
            previousIncoming = gains.incoming
        }
    }

    @Test
    fun progressIsClampedAtBothEnds() {
        assertEquals(
            CrossfadeGainPolicy.at(0f),
            CrossfadeGainPolicy.at(-0.5f)
        )
        assertEquals(
            CrossfadeGainPolicy.at(1f),
            CrossfadeGainPolicy.at(1.5f)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun nanProgressIsRejected() {
        CrossfadeGainPolicy.at(Float.NaN)
    }

    @Test(expected = IllegalArgumentException::class)
    fun positiveInfiniteProgressIsRejected() {
        CrossfadeGainPolicy.at(Float.POSITIVE_INFINITY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeInfiniteProgressIsRejected() {
        CrossfadeGainPolicy.at(Float.NEGATIVE_INFINITY)
    }
}
