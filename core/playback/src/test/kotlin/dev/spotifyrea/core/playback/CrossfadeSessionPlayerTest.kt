package dev.spotifyrea.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.test.utils.FakePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossfadeSessionPlayerTest {

    private fun fakePlayer(mediaId: String): FakePlayer {
        val mediaItem = MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri("https://example.invalid/$mediaId.mp3")
            .build()
        val mediaItemData = SimpleBasePlayer.MediaItemData.Builder(mediaId)
            .setMediaItem(mediaItem)
            .build()

        return FakePlayer(
            playbackState = Player.STATE_READY,
            playlist = listOf(mediaItemData),
            bufferingDelayMs = 0L
        )
    }

    @Test
    fun promotionChangesTheLogicalCurrentItem() {
        val outgoing = fakePlayer("outgoing")
        val incoming = fakePlayer("incoming")
        val sessionPlayer = CrossfadeSessionPlayer(outgoing)

        assertEquals("outgoing", sessionPlayer.currentMediaItem?.mediaId)

        sessionPlayer.promoteTo(incoming)

        assertEquals("incoming", sessionPlayer.currentMediaItem?.mediaId)
        sessionPlayer.release()
        outgoing.release()
    }

    @Test
    fun releasingFacadeReleasesOnlyCurrentDelegate() {
        val outgoing = fakePlayer("outgoing")
        val incoming = fakePlayer("incoming")
        val sessionPlayer = CrossfadeSessionPlayer(outgoing)

        sessionPlayer.promoteTo(incoming)
        sessionPlayer.release()

        assertTrue(incoming.released)
        assertFalse(outgoing.released)
        outgoing.release()
    }

    @Test(expected = IllegalArgumentException::class)
    fun promotingCurrentDelegateIsRejected() {
        val active = fakePlayer("active")
        val sessionPlayer = CrossfadeSessionPlayer(active)

        try {
            sessionPlayer.promoteTo(active)
        } finally {
            sessionPlayer.release()
        }
    }

    @Test
    fun promotionAfterReleaseIsRejected() {
        val active = fakePlayer("active")
        val standby = fakePlayer("standby")
        val sessionPlayer = CrossfadeSessionPlayer(active)
        sessionPlayer.release()

        try {
            sessionPlayer.promoteTo(standby)
        } catch (expected: IllegalStateException) {
            assertTrue(standby.playbackState == Player.STATE_READY)
            assertFalse(standby.released)
            standby.release()
            return
        }
        throw AssertionError("A released logical player must not accept promotion")
    }
}
