package dev.spotifyrea.core.playback

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossfadeAudioFocusControllerTest {

    private data class Fixture(
        val controller: CrossfadeAudioFocusController,
        val audioManager: AudioManager,
        val commands: MutableList<CrossfadeAudioFocusPolicy.Command>
    )

    private fun fixture(): Fixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val commands = mutableListOf<CrossfadeAudioFocusPolicy.Command>()
        val controller = CrossfadeAudioFocusController(
            context = context,
            playerHandler = Handler(Looper.getMainLooper()),
            onCommands = commands::add
        )
        return Fixture(controller, audioManager, commands)
    }

    @Test
    fun grantedRequestStartsPairAndPauseAbandonsTheSameRequestInstance() {
        val fixture = fixture()
        val shadow = shadowOf(fixture.audioManager)

        fixture.controller.requestPlayback()

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers
            ),
            fixture.commands
        )
        val request = shadow.lastAudioFocusRequest.audioFocusRequest
        assertNotNull(request)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, request.focusGain)
        assertFalse(request.willPauseWhenDucked())

        fixture.controller.pausePlayback()

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers,
                CrossfadeAudioFocusPolicy.Command.PausePlayers
            ),
            fixture.commands
        )
        assertSame(request, shadow.lastAbandonedAudioFocusRequest)
    }

    @Test
    fun delayedRequestDoesNotStartUntilGainCallback() {
        val fixture = fixture()
        val shadow = shadowOf(fixture.audioManager)
        shadow.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)

        fixture.controller.requestPlayback()

        assertTrue(fixture.commands.isEmpty())
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.WAITING_FOR_FOCUS,
            fixture.controller.snapshot.phase
        )

        shadow.lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers
            ),
            fixture.commands
        )
    }

    @Test
    fun failedRequestNeverStartsEitherPlayer() {
        val fixture = fixture()
        shadowOf(fixture.audioManager).setNextFocusRequestResponse(
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        )

        fixture.controller.requestPlayback()

        assertTrue(fixture.commands.isEmpty())
        assertEquals(
            CrossfadeAudioFocusPolicy.Snapshot(
                phase = CrossfadeAudioFocusPolicy.Phase.IDLE,
                playbackRequested = false,
                ducked = false
            ),
            fixture.controller.snapshot
        )
    }

    @Test
    fun transientLossPausesAndGainResumesThePlayerPair() {
        val fixture = fixture()
        fixture.controller.requestPlayback()
        val listener = shadowOf(fixture.audioManager).lastAudioFocusRequest.listener

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(
            listOf(
                CrossfadeAudioFocusPolicy.Command.SetDucked(false),
                CrossfadeAudioFocusPolicy.Command.PlayPlayers,
                CrossfadeAudioFocusPolicy.Command.PausePlayers
            ),
            fixture.commands
        )

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(
            CrossfadeAudioFocusPolicy.Command.PlayPlayers,
            fixture.commands.last()
        )
        assertEquals(CrossfadeAudioFocusPolicy.Phase.FOCUSED, fixture.controller.snapshot.phase)
    }

    @Test
    fun automaticPlatformDuckingIsNotAppliedTwiceByTheAdapter() {
        val fixture = fixture()
        val shadow = shadowOf(fixture.audioManager)
        fixture.controller.requestPlayback()
        val request: AudioFocusRequest = shadow.lastAudioFocusRequest.audioFocusRequest

        // The request leaves platform auto-ducking enabled. If a callback is surfaced anyway,
        // the adapter ignores it rather than attenuating both players a second time.
        assertFalse(request.willPauseWhenDucked())
        val countBeforeDuck = fixture.commands.size
        shadow.lastAudioFocusRequest.listener.onAudioFocusChange(
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
        )

        assertEquals(countBeforeDuck, fixture.commands.size)
        assertEquals(CrossfadeAudioFocusPolicy.Phase.FOCUSED, fixture.controller.snapshot.phase)
    }

    @Test
    fun userPauseCancelsDelayedGainAndIgnoresTheLateCallback() {
        val fixture = fixture()
        val shadow = shadowOf(fixture.audioManager)
        shadow.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        fixture.controller.requestPlayback()
        val listener = shadow.lastAudioFocusRequest.listener

        fixture.controller.pausePlayback()
        val countAfterPause = fixture.commands.size
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(countAfterPause, fixture.commands.size)
        assertEquals(CrossfadeAudioFocusPolicy.Phase.IDLE, fixture.controller.snapshot.phase)
        assertNotNull(shadow.lastAbandonedAudioFocusRequest)
    }

    @Test
    fun closeIsIdempotentAndRejectsFurtherUse() {
        val fixture = fixture()
        fixture.controller.requestPlayback()

        fixture.controller.close()
        val countAfterClose = fixture.commands.size
        fixture.controller.close()

        assertEquals(countAfterClose, fixture.commands.size)
        assertTrue(fixture.controller.snapshot.phase == CrossfadeAudioFocusPolicy.Phase.IDLE)
        try {
            fixture.controller.requestPlayback()
        } catch (expected: IllegalStateException) {
            return
        }
        throw AssertionError("A closed audio-focus controller must reject new playback requests")
    }
}
