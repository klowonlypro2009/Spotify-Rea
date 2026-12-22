package dev.spotifyrea.core.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossfadeQueueSynchronizerTest {

    private fun items(vararg ids: String): List<MediaItem> = ids.map { id ->
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse("file:///music/$id.mp3"))
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Title $id").build())
            .build()
    }

    private fun withPair(block: (CrossfadeExoPlayerPair) -> Unit) {
        val pair = CrossfadeExoPlayerPair(RuntimeEnvironment.getApplication(), Looper.getMainLooper())
        try {
            block(pair)
        } finally {
            pair.close()
        }
    }

    @Test
    fun captureAndApplyPreserveFullShuffleOrderAndNextItem() = withPair { pair ->
        val source = pair.activePlayer
        val queue = items("track-a", "track-b", "track-c", "track-d")
        val order = intArrayOf(2, 0, 3, 1)
        source.setMediaItems(queue, /* startIndex= */ 0, /* startPositionMs= */ 0L)
        source.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, 7L))
        source.shuffleModeEnabled = true
        source.repeatMode = Player.REPEAT_MODE_OFF
        source.playbackParameters = PlaybackParameters(1.25f)
        source.setPlaylistMetadata(MediaMetadata.Builder().setTitle("Current playlist").build())
        source.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus= */ false
        )
        source.setSkipSilenceEnabled(true)

        val snapshot = CrossfadeQueueSynchronizer.capture(source, queueRevision = 12L)
        assertNotNull(snapshot)
        assertEquals(listOf(2, 0, 3, 1), snapshot?.traversalOrder)
        assertEquals(0, snapshot?.currentIndex)
        assertEquals(3, snapshot?.nextIndex)

        CrossfadeQueueSynchronizer.applyToStandby(snapshot!!, pair.standbyPlayer)

        assertEquals(queue.map { it.mediaId }, (0 until pair.standbyPlayer.mediaItemCount)
            .map { pair.standbyPlayer.getMediaItemAt(it).mediaId })
        assertEquals(3, pair.standbyPlayer.currentMediaItemIndex)
        assertEquals(true, pair.standbyPlayer.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_OFF, pair.standbyPlayer.repeatMode)
        assertEquals(1, pair.standbyPlayer.nextMediaItemIndex)
        assertEquals(1.25f, pair.standbyPlayer.playbackParameters.speed, 0.00001f)
        assertEquals("Current playlist", pair.standbyPlayer.playlistMetadata.title)
        assertEquals(C.USAGE_MEDIA, pair.standbyPlayer.audioAttributes.usage)
        assertEquals(C.AUDIO_CONTENT_TYPE_MUSIC, pair.standbyPlayer.audioAttributes.contentType)
        assertTrue(pair.standbyPlayer.skipSilenceEnabled)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
        assertFalse(pair.standbyPlayer.playWhenReady)
        assertEquals(Player.STATE_IDLE, pair.standbyPlayer.playbackState)
    }


    @Test
    fun applyRejectsSnapshotWhoseNextIndexDoesNotMatchTraversal() = withPair { pair ->
        val source = pair.activePlayer
        source.setMediaItems(items("track-a", "track-b", "track-c"))
        val snapshot = CrossfadeQueueSynchronizer.capture(source, queueRevision = 41L)
        assertNotNull(snapshot)

        val invalidSnapshot = snapshot!!.copy(nextIndex = 2)
        try {
            CrossfadeQueueSynchronizer.applyToStandby(invalidSnapshot, pair.standbyPlayer)
        } catch (expected: IllegalArgumentException) {
            assertEquals(0, pair.standbyPlayer.mediaItemCount)
            return@withPair
        }
        throw AssertionError("The synchronizer must reject a mismatched next index")
    }

    @Test
    fun repeatAllWraparoundSelectsTheSameTraversalNextItem() = withPair { pair ->
        val source = pair.activePlayer
        val queue = items("track-a", "track-b", "track-c")
        source.setMediaItems(queue, /* startIndex= */ 1, /* startPositionMs= */ 0L)
        source.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(intArrayOf(2, 0, 1), 9L))
        source.shuffleModeEnabled = true
        source.repeatMode = Player.REPEAT_MODE_ALL

        val snapshot = CrossfadeQueueSynchronizer.capture(source, queueRevision = 22L)
        assertNotNull(snapshot)
        assertEquals(listOf(2, 0, 1), snapshot?.traversalOrder)
        assertEquals(2, snapshot?.nextIndex)

        CrossfadeQueueSynchronizer.applyToStandby(snapshot!!, pair.standbyPlayer)

        assertEquals(2, pair.standbyPlayer.currentMediaItemIndex)
        assertEquals(Player.REPEAT_MODE_ALL, pair.standbyPlayer.repeatMode)
        assertTrue(pair.standbyPlayer.shuffleModeEnabled)
        assertEquals(0, pair.standbyPlayer.nextMediaItemIndex)
    }

    @Test
    fun repeatOneIsIneligibleAndSynchronizeClearsStaleStandby() = withPair { pair ->
        val source = pair.activePlayer
        source.setMediaItems(items("track-a", "track-b"))
        pair.standbyPlayer.setMediaItems(items("old-standby-track"))
        pair.standbyPlayer.setPauseAtEndOfMediaItems(true)
        source.repeatMode = Player.REPEAT_MODE_ONE

        assertNull(CrossfadeQueueSynchronizer.capture(source, queueRevision = 1L))
        assertNull(CrossfadeQueueSynchronizer.synchronize(source, pair.standbyPlayer, queueRevision = 1L))

        assertEquals(0, pair.standbyPlayer.mediaItemCount)
        assertFalse(pair.standbyPlayer.pauseAtEndOfMediaItems)
        assertFalse(pair.standbyPlayer.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_OFF, pair.standbyPlayer.repeatMode)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun duplicateMediaIdsFailClosedBecauseTransitionCallbacksWouldBeAmbiguous() = withPair { pair ->
        val source = pair.activePlayer
        source.setMediaItems(items("same-track", "same-track", "other-track"))

        assertNull(CrossfadeQueueSynchronizer.capture(source, queueRevision = 3L))
    }

    @Test
    fun singleItemAndFinalRepeatOffQueueDoNotCreateAStandbySnapshot() = withPair { pair ->
        val source = pair.activePlayer

        source.setMediaItems(items("only-track"))
        assertNull(CrossfadeQueueSynchronizer.capture(source, queueRevision = 1L))

        source.setMediaItems(items("track-a", "track-b"), /* startIndex= */ 1, 0L)
        source.repeatMode = Player.REPEAT_MODE_OFF
        assertNull(CrossfadeQueueSynchronizer.capture(source, queueRevision = 2L))
    }
}
