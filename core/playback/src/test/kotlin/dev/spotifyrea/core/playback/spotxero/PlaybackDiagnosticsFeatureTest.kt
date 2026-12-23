package dev.spotifyrea.core.playback.spotxero

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackDiagnosticsFeatureTest {
    @Test
    fun recordsPlayerEventsAndDetachesOnShutdown() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        val feature = PlaybackDiagnosticsFeature(player)
        try {
            feature.initialize()
            player.setMediaItem(MediaItem.fromUri("content://local/first-track"))
            shadowOf(android.os.Looper.getMainLooper()).idle()

            val beforeShutdown = feature.snapshot()
            assertEquals(1L, beforeShutdown.mediaItemTransitions)

            feature.shutdown()
            player.setMediaItem(MediaItem.fromUri("content://local/second-track"))
            shadowOf(android.os.Looper.getMainLooper()).idle()

            assertEquals(beforeShutdown, feature.snapshot())
        } finally {
            feature.shutdown()
            player.release()
        }
    }

    @Test
    fun startsWithEmptyPrivacyPreservingSnapshot() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        val feature = PlaybackDiagnosticsFeature(player)
        try {
            val snapshot = feature.snapshot()
            assertEquals(0L, snapshot.playbackStateChanges)
            assertEquals(0L, snapshot.playingStateChanges)
            assertEquals(0L, snapshot.mediaItemTransitions)
            assertEquals(0L, snapshot.playerErrors)
            assertNull(snapshot.lastErrorMessage)
        } finally {
            player.release()
        }
    }
}
