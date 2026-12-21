package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackStateTest {

    @Test
    fun bufferingRetainsPlaybackPosition() {
        assertEquals(
            PlaybackState.Buffering(positionMs = 1250L),
            PlaybackState.Buffering(positionMs = 1250L)
        )
    }

    @Test
    fun playingAllowsUnknownDuration() {
        assertEquals(
            PlaybackState.Playing(positionMs = 0L, durationMs = null),
            PlaybackState.Playing(positionMs = 0L, durationMs = null)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun bufferingRejectsNegativePosition() {
        PlaybackState.Buffering(positionMs = -1L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun failedRejectsBlankMessage() {
        PlaybackState.Failed(message = " ", errorCode = 1)
    }
}
