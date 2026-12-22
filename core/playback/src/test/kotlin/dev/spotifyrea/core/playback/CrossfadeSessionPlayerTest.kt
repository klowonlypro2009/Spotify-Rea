package dev.spotifyrea.core.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossfadeSessionPlayerTest {

    private class TestPlayer(
        looper: Looper,
        mediaItem: MediaItem
    ) : SimpleBasePlayer(looper) {
        var released = false
            private set

        private val playerState = SimpleBasePlayer.State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaybackState(Player.STATE_READY)
            .setPlaylist(
                listOf(
                    SimpleBasePlayer.MediaItemData.Builder(mediaItem.mediaId)
                        .setMediaItem(mediaItem)
                        .build()
                )
            )
            .setCurrentMediaItemIndex(0)
            .build()

        override fun getState(): SimpleBasePlayer.State = playerState

        override fun handleRelease(): ListenableFuture<*> {
            released = true
            return Futures.immediateVoidFuture()
        }
    }

    private fun testPlayer(mediaId: String): TestPlayer {
        val mediaItem = MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri("https://example.invalid/$mediaId.mp3")
            .build()
        return TestPlayer(Looper.getMainLooper(), mediaItem)
    }

    @Test
    fun promotionChangesTheLogicalCurrentItem() {
        val outgoing = testPlayer("outgoing")
        val incoming = testPlayer("incoming")
        val sessionPlayer = CrossfadeSessionPlayer(outgoing)

        assertEquals("outgoing", sessionPlayer.currentMediaItem?.mediaId)

        sessionPlayer.promoteTo(incoming)

        assertEquals("incoming", sessionPlayer.currentMediaItem?.mediaId)
        sessionPlayer.release()
        outgoing.release()
    }

    @Test
    fun delegatePromotionPublishesQueuedLogicalMediaItemTransition() {
        val outgoing = testPlayer("outgoing")
        val incoming = testPlayer("incoming")
        val sessionPlayer = CrossfadeSessionPlayer(outgoing)
        // Establish the pre-promotion state before observing state-change callbacks.
        assertEquals("outgoing", sessionPlayer.currentMediaItem?.mediaId)

        val transitions = mutableListOf<String>()
        sessionPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.mediaId?.let(transitions::add)
            }
        })

        sessionPlayer.promoteTo(incoming)
        // Listener notifications are queued on the application looper.
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("incoming", sessionPlayer.currentMediaItem?.mediaId)
        assertEquals(listOf("incoming"), transitions)
        sessionPlayer.release()
        outgoing.release()
    }

    @Test
    fun releasingFacadeReleasesOnlyCurrentDelegate() {
        val outgoing = testPlayer("outgoing")
        val incoming = testPlayer("incoming")
        val sessionPlayer = CrossfadeSessionPlayer(outgoing)

        sessionPlayer.promoteTo(incoming)
        sessionPlayer.release()

        assertTrue(incoming.released)
        assertFalse(outgoing.released)
        outgoing.release()
    }

    @Test(expected = IllegalArgumentException::class)
    fun promotingCurrentDelegateIsRejected() {
        val active = testPlayer("active")
        val sessionPlayer = CrossfadeSessionPlayer(active)

        try {
            sessionPlayer.promoteTo(active)
        } finally {
            sessionPlayer.release()
        }
    }

    @Test
    fun promotionAfterReleaseIsRejected() {
        val active = testPlayer("active")
        val standby = testPlayer("standby")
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
