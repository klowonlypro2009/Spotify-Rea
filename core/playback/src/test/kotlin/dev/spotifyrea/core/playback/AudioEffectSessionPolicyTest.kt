package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEffectSessionPolicyTest {

    private val open = AudioEffectSessionPolicy.ActionType.OPEN
    private val close = AudioEffectSessionPolicy.ActionType.CLOSE

    @Test
    fun opensOnlyWhenSessionIdAndPlaybackAreBothActive() {
        val policy = AudioEffectSessionPolicy()

        assertTrue(policy.onAudioSessionIdChanged(41).isEmpty())
        assertEquals(
            listOf(AudioEffectSessionPolicy.Action(open, 41)),
            policy.onPlaybackActiveChanged(true)
        )
    }

    @Test
    fun playbackCanBecomeActiveBeforeSessionIdArrives() {
        val policy = AudioEffectSessionPolicy()

        assertTrue(policy.onPlaybackActiveChanged(true).isEmpty())
        assertEquals(
            listOf(AudioEffectSessionPolicy.Action(open, 52)),
            policy.onAudioSessionIdChanged(52)
        )
    }

    @Test
    fun pauseClosesAndResumeReopensExactlyOnce() {
        val policy = AudioEffectSessionPolicy()
        policy.onAudioSessionIdChanged(63)

        assertEquals(listOf(AudioEffectSessionPolicy.Action(open, 63)),
            policy.onPlaybackActiveChanged(true))
        assertEquals(listOf(AudioEffectSessionPolicy.Action(close, 63)),
            policy.onPlaybackActiveChanged(false))
        assertTrue(policy.onPlaybackActiveChanged(false).isEmpty())
        assertEquals(listOf(AudioEffectSessionPolicy.Action(open, 63)),
            policy.onPlaybackActiveChanged(true))
    }

    @Test
    fun changingSessionWhilePlayingClosesOldBeforeOpeningNew() {
        val policy = AudioEffectSessionPolicy()
        policy.onAudioSessionIdChanged(74)
        policy.onPlaybackActiveChanged(true)

        assertEquals(
            listOf(
                AudioEffectSessionPolicy.Action(close, 74),
                AudioEffectSessionPolicy.Action(open, 75)
            ),
            policy.onAudioSessionIdChanged(75)
        )
    }

    @Test
    fun invalidSessionIdClosesExistingSessionAndDoesNotOpenAnother() {
        val policy = AudioEffectSessionPolicy()
        policy.onAudioSessionIdChanged(86)
        policy.onPlaybackActiveChanged(true)

        assertEquals(
            listOf(AudioEffectSessionPolicy.Action(close, 86)),
            policy.onAudioSessionIdChanged(0)
        )
        assertTrue(policy.onAudioSessionIdChanged(-1).isEmpty())
    }

    @Test
    fun closeIsIdempotentAndAllowsFreshLifecycle() {
        val policy = AudioEffectSessionPolicy()
        policy.onAudioSessionIdChanged(97)
        policy.onPlaybackActiveChanged(true)

        assertEquals(listOf(AudioEffectSessionPolicy.Action(close, 97)), policy.close())
        assertTrue(policy.close().isEmpty())
        assertTrue(policy.onPlaybackActiveChanged(true).isEmpty())
        assertEquals(listOf(AudioEffectSessionPolicy.Action(open, 98)),
            policy.onAudioSessionIdChanged(98))
    }

    @Test
    fun duplicateSessionAndPlaybackEventsAreIgnored() {
        val policy = AudioEffectSessionPolicy()

        assertTrue(policy.onAudioSessionIdChanged(109).isEmpty())
        assertTrue(policy.onAudioSessionIdChanged(109).isEmpty())
        assertEquals(listOf(AudioEffectSessionPolicy.Action(open, 109)),
            policy.onPlaybackActiveChanged(true))
        assertTrue(policy.onPlaybackActiveChanged(true).isEmpty())
    }
}
