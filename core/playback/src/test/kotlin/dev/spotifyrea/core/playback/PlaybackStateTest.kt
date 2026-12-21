package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackStateTest {

    @Test
    fun bufferingRetainsPlaybackPosition() {
        val state = PlaybackState.Buffering(positionMs = 1250L)
        assertEquals(1250L, state.positionMs)
    }

    @Test
    fun playingAllowsUnknownDuration() {
        val state = PlaybackState.Playing(positionMs = 0L, durationMs = null)
        assertEquals(0L, state.positionMs)
        assertNull(state.durationMs)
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
