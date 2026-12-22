package dev.spotifyrea.core.playback

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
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
class CrossfadeSessionCommandInterceptorTest {

    private class Recorder(
        private val onVolume: (Float, Int) -> Unit = { _, _ -> }
    ) : CrossfadeSessionCommandInterceptor {
        val events = mutableListOf<String>()

        override fun onPlayRequested() {
            events += "play"
        }

        override fun onPauseRequested() {
            events += "pause"
        }

        override fun onStopRequested() {
            events += "stop"
        }

        override fun onSeekRequested() {
            events += "seek"
        }

        override fun onQueueMutationRequested() {
            events += "queue"
        }

        override fun onTraversalChanged() {
            events += "traversal"
        }

        override fun onPlaybackParametersRequested(parameters: PlaybackParameters) {
            events += "speed:${parameters.speed}"
        }

        override fun onTrackSelectionParametersRequested(parameters: TrackSelectionParameters) {
            events += "track-selection"
        }

        override fun onVolumeRequested(volume: Float, volumeOperationType: Int) {
            events += "volume:$volume:$volumeOperationType"
            onVolume(volume, volumeOperationType)
        }
    }

    private fun withPair(block: (CrossfadeExoPlayerPair) -> Unit) {
        val pair = CrossfadeExoPlayerPair(
            RuntimeEnvironment.getApplication(),
            Looper.getMainLooper()
        )
        try {
            block(pair)
        } finally {
            pair.close()
        }
    }

    @Test
    fun playAndPauseAreRoutedToThePairHandlerInsteadOfSingleDelegate() = withPair { pair ->
        val recorder = Recorder()
        pair.sessionPlayer.setCommandInterceptor(recorder)

        pair.sessionPlayer.play()
        assertEquals(listOf("play"), recorder.events)
        assertFalse(pair.activePlayer.playWhenReady)
        assertFalse(pair.standbyPlayer.playWhenReady)

        pair.sessionPlayer.pause()
        assertEquals(listOf("play", "pause"), recorder.events)
        assertFalse(pair.activePlayer.playWhenReady)
        assertFalse(pair.standbyPlayer.playWhenReady)
    }

    @Test
    fun stopIsInterceptedBeforeTheActiveDelegateStops() = withPair { pair ->
        val recorder = Recorder()
        pair.sessionPlayer.setCommandInterceptor(recorder)
        pair.sessionPlayer.stop()

        assertEquals(listOf("stop"), recorder.events)
        assertEquals(Player.STATE_IDLE, pair.activePlayer.playbackState)
    }

    @Test
    fun seekAndQueueChangesAreAnnouncedBeforeDelegation() = withPair { pair ->
        val recorder = Recorder()
        pair.sessionPlayer.setCommandInterceptor(recorder)
        pair.sessionPlayer.setMediaItems(
            listOf(
                MediaItem.Builder()
                    .setMediaId("track-a")
                    .setUri("file:///music/track-a.mp3")
                    .build(),
                MediaItem.Builder()
                    .setMediaId("track-b")
                    .setUri("file:///music/track-b.mp3")
                    .build()
            ),
            /* startIndex= */ 0,
            /* startPositionMs= */ 0L
        )

        assertEquals(listOf("queue"), recorder.events)
        assertEquals(2, pair.activePlayer.mediaItemCount)

        pair.sessionPlayer.seekTo(0, 100L)
        assertEquals(listOf("queue", "seek"), recorder.events)

        pair.sessionPlayer.addMediaItem(
            MediaItem.Builder()
                .setMediaId("track-c")
                .setUri("file:///music/track-c.mp3")
                .build()
        )
        assertEquals(listOf("queue", "seek", "queue"), recorder.events)
        assertEquals(3, pair.activePlayer.mediaItemCount)
    }


    @Test
    fun mediaItemReplacementProducesOnlyOneQueueInvalidation() = withPair { pair ->
        val recorder = Recorder()
        pair.sessionPlayer.setCommandInterceptor(recorder)
        pair.sessionPlayer.setMediaItems(
            listOf(
                MediaItem.Builder()
                    .setMediaId("original")
                    .setUri("file:///music/original.mp3")
                    .build()
            ),
            /* startIndex= */ 0,
            /* startPositionMs= */ 0L
        )
        recorder.events.clear()

        pair.sessionPlayer.replaceMediaItem(
            0,
            MediaItem.Builder()
                .setMediaId("replacement")
                .setUri("file:///music/replacement.mp3")
                .build()
        )

        assertEquals(listOf("queue"), recorder.events)
        assertEquals("replacement", pair.activePlayer.getMediaItemAt(0).mediaId)
    }

    @Test
    fun repeatShuffleAndPlaybackSettingsAreAnnounced() = withPair { pair ->
        val recorder = Recorder()
        pair.sessionPlayer.setCommandInterceptor(recorder)

        pair.sessionPlayer.repeatMode = Player.REPEAT_MODE_ALL
        pair.sessionPlayer.shuffleModeEnabled = true
        pair.sessionPlayer.playbackParameters = PlaybackParameters(1.5f)
        pair.sessionPlayer.trackSelectionParameters =
            pair.activePlayer.trackSelectionParameters.buildUpon().build()

        assertEquals(
            listOf("traversal", "traversal", "speed:1.5", "track-selection"),
            recorder.events
        )
        assertEquals(Player.REPEAT_MODE_ALL, pair.activePlayer.repeatMode)
        assertTrue(pair.activePlayer.shuffleModeEnabled)
        assertEquals(1.5f, pair.activePlayer.playbackParameters.speed, 0.00001f)
    }



    @Test
    fun pairMasterVolumeAlsoWorksBeforeCoordinatorInterceptorIsInstalled() = withPair { pair ->
        pair.setGains(outgoing = 0.4f, incoming = 0.6f)

        pair.sessionPlayer.setVolume(0.5f)

        assertEquals(0.5f, pair.logicalMasterVolume, 0.00001f)
        assertEquals(0.5f, pair.sessionPlayer.volume, 0.00001f)
        assertEquals(0.2f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.3f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun mediaSessionVolumeUpdatesMasterVolumeWithoutBreakingTheFadeEnvelope() = withPair { pair ->
        val recorder = Recorder(pair::applyMasterVolumeOperation)
        pair.sessionPlayer.setCommandInterceptor(recorder)
        pair.setGains(outgoing = 0.4f, incoming = 0.6f)

        pair.sessionPlayer.setVolume(0.5f)

        assertEquals(listOf("volume:0.5:${C.VOLUME_OPERATION_TYPE_SET_VOLUME}"), recorder.events)
        assertEquals(0.5f, pair.sessionPlayer.volume, 0.00001f)
        assertEquals(0.2f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.3f, pair.standbyPlayer.volume, 0.00001f)

        pair.setGains(outgoing = 0.1f, incoming = 0.9f)
        assertEquals(0.05f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.45f, pair.standbyPlayer.volume, 0.00001f)
        assertEquals(0.5f, pair.sessionPlayer.volume, 0.00001f)
    }

    @Test
    fun muteAndUnmuteAreInterceptedAsDistinctPairWideVolumeOperations() = withPair { pair ->
        val recorder = Recorder(pair::applyMasterVolumeOperation)
        pair.sessionPlayer.setCommandInterceptor(recorder)
        pair.setGains(outgoing = 0.4f, incoming = 0.6f)
        pair.sessionPlayer.setVolume(0.5f)

        pair.sessionPlayer.mute()

        assertEquals(0f, pair.logicalMasterVolume, 0.00001f)
        assertEquals(0f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)

        pair.sessionPlayer.unmute()

        assertEquals(
            listOf(
                "volume:0.5:${C.VOLUME_OPERATION_TYPE_SET_VOLUME}",
                "volume:0.0:${C.VOLUME_OPERATION_TYPE_MUTE}",
                "volume:0.5:${C.VOLUME_OPERATION_TYPE_UNMUTE}"
            ),
            recorder.events
        )
        assertEquals(0.5f, pair.logicalMasterVolume, 0.00001f)
        assertEquals(0.5f, pair.sessionPlayer.volume, 0.00001f)
        assertEquals(0.2f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.3f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun fallbackVolumeSetterPreservesLastNonZeroLevelAcrossMuteAndUnmute() = withPair { pair ->
        pair.setGains(outgoing = 0.4f, incoming = 0.6f)
        pair.sessionPlayer.setVolume(0.35f)

        pair.sessionPlayer.mute()

        assertEquals(0f, pair.logicalMasterVolume, 0.00001f)
        assertEquals(0f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)

        pair.sessionPlayer.unmute()

        assertEquals(0.35f, pair.logicalMasterVolume, 0.00001f)
        assertEquals(0.14f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.21f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun settingSliderToZeroKeepsTheLastNonZeroUnmuteLevel() = withPair { pair ->
        pair.setGains(outgoing = 0.4f, incoming = 0.6f)
        pair.sessionPlayer.setVolume(0.35f)
        pair.sessionPlayer.setVolume(0f)

        assertEquals(0f, pair.logicalMasterVolume, 0.00001f)

        pair.sessionPlayer.unmute()

        assertEquals(0.35f, pair.logicalMasterVolume, 0.00001f)
        assertEquals(0.14f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.21f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun removingInterceptorRestoresTransparentMedia3Forwarding() = withPair { pair ->
        val recorder = Recorder()
        pair.sessionPlayer.setCommandInterceptor(recorder)

        pair.sessionPlayer.play()
        pair.sessionPlayer.setCommandInterceptor(null)
        pair.sessionPlayer.play()

        assertEquals(listOf("play"), recorder.events)
        assertTrue(pair.activePlayer.playWhenReady)
    }

}
