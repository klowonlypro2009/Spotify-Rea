package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeAudioFocusPolicyTest {

    private val policy get() = CrossfadeAudioFocusPolicy

    @Test
    fun initialStateIsIdleWithoutPlaybackIntent() {
        assertEquals(
            CrossfadeAudioFocusPolicy.Snapshot(
                phase = CrossfadeAudioFocusPolicy.Phase.IDLE,
                playbackRequested = false,
                ducked = false
            ),
            policy.snapshot
        )
    }

    @Test
    fun playRequestsFocusBeforeEitherPlayerCanStart() {
        assertEquals(
            listOf(CrossfadeAudioFocusPolicy.Command.RequestFocus),
            policy.play()
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.WAITING_FOR_FOCUS, policy.snapshot.phase)
        assertEquals(true, policy.snapshot.playbackRequested)
    }

    @Test
    fun repeatedPlayWhileWaitingDoesNotRequestFocusTwice() {
        policy.play()

        assertEquals(emptyList< CrossfadeAudioFocusPolicy.Command >(), policy.play())
    }

    @Test
    fun grantedFocusStartsThePlayerPair() {
        policy.play()

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers
            ),
            policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.FOCUSED, policy.snapshot.phase)
    }

    @Test
    fun delayedFocusDoesNotStartAudioUntilGainCallback() {
        policy.play()

        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.DELAYED)
        )
        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers
            ),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN)
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.FOCUSED, policy.snapshot.phase)
    }

    @Test
    fun failedFocusRequestRejectsPlaybackIntent() {
        policy.play()

        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.FAILED)
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.IDLE, policy.snapshot.phase)
        assertEquals(false, policy.snapshot.playbackRequested)
        assertEquals(emptyList< CrossfadeAudioFocusPolicy.Command >(), policy.onFocusChange(
            CrossfadeAudioFocusPolicy.FocusChange.GAIN
        ))
    }

    @Test
    fun transientLossPausesBothButPreservesIntentForRegain() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)

        assertEquals(
            listOf(CrossfadeAudioFocusPolicy.Command.PausePlayers),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT)
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.TRANSIENT_LOSS, policy.snapshot.phase)
        assertEquals(true, policy.snapshot.playbackRequested)

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers
            ),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN)
        )
    }

    @Test
    fun transientDuckingLowersBothPlayersWithoutPausing() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)

        assertEquals(
            listOf(CrossfadeAudioFocusPolicy.Command.SetDucked(true)),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT_CAN_DUCK)
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.FOCUSED, policy.snapshot.phase)
        assertEquals(true, policy.snapshot.ducked)

        assertEquals(
            listOf(CrossfadeAudioFocusPolicy.Command.SetDucked(false)),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN)
        )
        assertEquals(false, policy.snapshot.ducked)
    }

    @Test
    fun duplicateDuckAndGainCallbacksAreIdempotent() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)
        policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT_CAN_DUCK)

        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT_CAN_DUCK)
        )
        policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN)
        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN)
        )
    }

    @Test
    fun permanentLossPausesRestoresAndAbandonsFocus() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)
        policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT_CAN_DUCK)

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.PausePlayers,
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.AbandonFocus
            ),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS)
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.IDLE, policy.snapshot.phase)
        assertEquals(false, policy.snapshot.playbackRequested)
    }

    @Test
    fun userPauseWhileFocusIsDelayedAbandonsAndIgnoresLateGain() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.DELAYED)

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.PausePlayers,
                CrossfadeAudioFocusPolicy.Command.AbandonFocus
            ),
            policy.pause()
        )
        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.GAIN)
        )
    }

    @Test
    fun userPauseWhileDuckedRestoresVolumesBeforeAbandoningFocus() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)
        policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS_TRANSIENT_CAN_DUCK)

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.PausePlayers,
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.AbandonFocus
            ),
            policy.pause()
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.IDLE, policy.snapshot.phase)
    }

    @Test
    fun playbackCanBeRequestedAgainAfterPermanentLoss() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)
        policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS)

        assertEquals(
            listOf(CrossfadeAudioFocusPolicy.Command.RequestFocus),
            policy.play()
        )
    }

    @Test
    fun callbacksAreIgnoredWithoutAnOutstandingPlaybackIntent() {
        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onFocusChange(CrossfadeAudioFocusPolicy.FocusChange.LOSS)
        )
        assertEquals(
            emptyList< CrossfadeAudioFocusPolicy.Command >(),
            policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)
        )
    }

    @Test
    fun stopUsesTheSameSafeCancellationAsUserPause() {
        policy.play()
        policy.onRequestResult(CrossfadeAudioFocusPolicy.RequestResult.GRANTED)

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.PausePlayers,
                CrossfadeAudioFocusPolicy.Command.AbandonFocus
            ),
            policy.stop()
        )
    }
}
