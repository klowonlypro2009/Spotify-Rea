package dev.spotifyrea.core.playback

import android.os.Looper
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossfadeExoPlayerPairTest {

    @Test
    fun createsTwoDistinctPlayersOnTheSameApplicationLooper() {
        val looper = Looper.getMainLooper()
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication(), looper)

        try {
            assertNotSame(pair.activePlayer, pair.standbyPlayer)
            assertSame(looper, pair.activePlayer.applicationLooper)
            assertSame(looper, pair.standbyPlayer.applicationLooper)
            assertSame(looper, pair.sessionPlayer.applicationLooper)
            assertEquals(0, pair.sessionPlayer.mediaItemCount)
        } finally {
            pair.close()
        }
    }

    @Test
    fun activeStartsAtUnityAndStandbyStartsMuted() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            assertEquals(1f, pair.activePlayer.volume, 0.00001f)
            assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
        } finally {
            pair.close()
        }
    }

    @Test
    fun gainUpdatesApplyToTheCurrentActiveAndStandbyPlayers() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            pair.setGains(outgoing = 0.6f, incoming = 0.8f)

            assertEquals(0.6f, pair.activePlayer.volume, 0.00001f)
            assertEquals(0.8f, pair.standbyPlayer.volume, 0.00001f)
        } finally {
            pair.close()
        }
    }

    @Test
    fun invalidGainIsRejectedWithoutChangingCurrentVolumes() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            val active = pair.activePlayer.volume
            val standby = pair.standbyPlayer.volume

            try {
                pair.setGains(outgoing = Float.NaN, incoming = 0.5f)
            } catch (expected: IllegalArgumentException) {
                assertEquals(active, pair.activePlayer.volume, 0.00001f)
                assertEquals(standby, pair.standbyPlayer.volume, 0.00001f)
                return
            }
            throw AssertionError("Non-finite gains must be rejected")
        } finally {
            pair.close()
        }
    }

    @Test
    fun boundaryHoldTargetsOnlyTheCurrentOutgoingPlayer() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            pair.setOutgoingPauseAtEnd(true)

            assertTrue(pair.activePlayer.pauseAtEndOfMediaItems)
            assertFalse(pair.standbyPlayer.pauseAtEndOfMediaItems)
        } finally {
            pair.close()
        }
    }

    @Test
    fun cancellingIncomingClearsAndMutesOnlyStandby() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            pair.standbyPlayer.setMediaItem(
                androidx.media3.common.MediaItem.fromUri("https://example.invalid/incoming.mp3")
            )
            pair.standbyPlayer.volume = 0.4f
            pair.cancelIncoming()

            assertEquals(0, pair.standbyPlayer.mediaItemCount)
            assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
            assertEquals(1f, pair.activePlayer.volume, 0.00001f)
        } finally {
            pair.close()
        }
    }


    @Test
    fun outgoingPlayerIsClearedBeforeItsBoundaryHoldIsResetForReuse() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            pair.standbyPlayer.setMediaItem(
                androidx.media3.common.MediaItem.fromUri("https://example.invalid/old-outgoing.mp3")
            )
            pair.standbyPlayer.setPauseAtEndOfMediaItems(true)

            pair.prepareOutgoingForReuse()

            assertEquals(0, pair.standbyPlayer.mediaItemCount)
            assertFalse(pair.standbyPlayer.pauseAtEndOfMediaItems)
            assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
        } finally {
            pair.close()
        }
    }

    @Test
    fun cancelIncomingAlsoResetsStandbyBoundaryHold() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())

        try {
            pair.standbyPlayer.setMediaItem(
                androidx.media3.common.MediaItem.fromUri("https://example.invalid/incoming.mp3")
            )
            pair.standbyPlayer.setPauseAtEndOfMediaItems(true)

            pair.cancelIncoming()

            assertEquals(0, pair.standbyPlayer.mediaItemCount)
            assertFalse(pair.standbyPlayer.pauseAtEndOfMediaItems)
        } finally {
            pair.close()
        }
    }

    @Test
    fun closeIsIdempotentAndRejectsFurtherPairOperations() {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication())
        pair.close()
        pair.close()

        try {
            pair.setGains(1f, 0f)
        } catch (expected: IllegalStateException) {
            return
        }
        throw AssertionError("A closed player pair must reject further use")
    }
}
