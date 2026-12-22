package dev.spotifyrea.core.playback

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossfadePairCommandControllerTest {

    private data class Fixture(
        val pair: CrossfadeExoPlayerPair,
        val controller: CrossfadePairCommandController,
        val audioManager: AudioManager
    )

    private fun fixture(): Fixture {
        val context = RuntimeEnvironment.getApplication()
        val pair = CrossfadeExoPlayerPair(context, Looper.getMainLooper())
        val controller = CrossfadePairCommandController(
            context = context,
            pair = pair,
            playerHandler = Handler(Looper.getMainLooper())
        )
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return Fixture(pair, controller, audioManager)
    }

    private fun withFixture(block: (Fixture) -> Unit) {
        val fixture = fixture()
        try {
            block(fixture)
        } finally {
            fixture.controller.close()
            fixture.pair.close()
        }
    }

    @Test
    fun delayedAudioFocusNeverStartsEitherPlayerUntilGainCallback() = withFixture { fixture ->
        val shadow = shadowOf(fixture.audioManager)
        shadow.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)

        fixture.pair.sessionPlayer.play()

        assertFalse(fixture.pair.activePlayer.playWhenReady)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.WAITING_FOR_FOCUS,
            fixture.controller.audioFocusSnapshot.phase
        )

        shadow.lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertTrue(fixture.pair.activePlayer.playWhenReady)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.FOCUSED,
            fixture.controller.audioFocusSnapshot.phase
        )
    }

    @Test
    fun playPauseAndFocusLossAreAppliedToThePairThroughOneController() = withFixture { fixture ->
        fixture.pair.sessionPlayer.play()

        assertTrue(fixture.pair.activePlayer.playWhenReady)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)

        val listener = shadowOf(fixture.audioManager).lastAudioFocusRequest.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        assertFalse(fixture.pair.activePlayer.playWhenReady)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertTrue(fixture.pair.activePlayer.playWhenReady)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)

        fixture.pair.sessionPlayer.pause()

        assertFalse(fixture.pair.activePlayer.playWhenReady)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.IDLE,
            fixture.controller.audioFocusSnapshot.phase
        )
    }

    @Test
    fun focusEventsDistinguishTransientAndPermanentLoss() = withFixture { fixture ->
        val events = mutableListOf<CrossfadePairCommandController.Event>()
        fixture.controller.setTransitionEventListener(events::add)
        fixture.pair.sessionPlayer.play()

        val listener = shadowOf(fixture.audioManager).lastAudioFocusRequest.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(events.contains(CrossfadePairCommandController.Event.FOCUS_TRANSIENT_LOSS))

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(events.contains(CrossfadePairCommandController.Event.FOCUS_PLAYED))

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue(events.contains(CrossfadePairCommandController.Event.FOCUS_PERMANENT_LOSS))
        assertFalse(fixture.pair.activePlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.IDLE,
            fixture.controller.audioFocusSnapshot.phase
        )
    }

    @Test
    fun stopCancelsStandbyAndBoundaryBeforeStoppingLogicalActivePlayer() = withFixture { fixture ->
        val pair = fixture.pair
        pair.activePlayer.setMediaItem(MediaItem.fromUri("file:///music/current.mp3"))
        pair.standbyPlayer.setMediaItem(MediaItem.fromUri("file:///music/next.mp3"))
        pair.setOutgoingPauseAtEnd(true)
        pair.setGains(outgoing = 0.65f, incoming = 0.35f)
        pair.sessionPlayer.stop()

        assertEquals(Player.STATE_IDLE, pair.activePlayer.playbackState)
        assertEquals(0, pair.standbyPlayer.mediaItemCount)
        assertFalse(pair.activePlayer.pauseAtEndOfMediaItems)
        assertEquals(1f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
        assertEquals(CrossfadeAudioFocusPolicy.Phase.IDLE, fixture.controller.audioFocusSnapshot.phase)
    }

    @Test
    fun seekCancelsStandbyAndReleasesOutgoingBoundaryHold() = withFixture { fixture ->
        val pair = fixture.pair
        pair.standbyPlayer.setMediaItem(MediaItem.fromUri("file:///music/next.mp3"))
        pair.setOutgoingPauseAtEnd(true)
        pair.setGains(outgoing = 0.7f, incoming = 0.3f)

        fixture.controller.onSeekRequested()

        assertEquals(0, pair.standbyPlayer.mediaItemCount)
        assertFalse(pair.activePlayer.pauseAtEndOfMediaItems)
        assertEquals(1f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun clearingBoundaryAfterExplicitUserPauseNeverResumesThePlayer() = withFixture { fixture ->
        val pair = fixture.pair
        pair.activePlayer.setMediaItem(MediaItem.fromUri("file:///music/current.mp3"))
        pair.sessionPlayer.play()
        pair.setOutgoingPauseAtEnd(true)

        pair.sessionPlayer.pause()
        assertFalse(pair.activePlayer.playWhenReady)

        fixture.controller.cancelStandbyAndBoundary(boundaryWasReachedBeforeClear = true)

        assertFalse(pair.activePlayer.playWhenReady)
        assertFalse(pair.activePlayer.pauseAtEndOfMediaItems)
        assertEquals(CrossfadeAudioFocusPolicy.Phase.IDLE, fixture.controller.audioFocusSnapshot.phase)
    }

    @Test
    fun clearingReachedBoundaryResumesOnlyWhileFocusAndPlayIntentRemainActive() = withFixture { fixture ->
        val pair = fixture.pair
        pair.activePlayer.setMediaItem(MediaItem.fromUri("file:///music/current.mp3"))
        pair.sessionPlayer.play()
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.FOCUSED,
            fixture.controller.audioFocusSnapshot.phase
        )

        pair.activePlayer.pause()
        assertFalse(pair.activePlayer.playWhenReady)

        fixture.controller.cancelStandbyAndBoundary(boundaryWasReachedBeforeClear = true)

        assertTrue(pair.activePlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.FOCUSED,
            fixture.controller.audioFocusSnapshot.phase
        )
    }

    @Test
    fun cancellingHeldBoundaryResumesOutgoingWhenFocusIsStillGranted() = withFixture { fixture ->
        val pair = fixture.pair
        pair.activePlayer.setMediaItem(MediaItem.fromUri("file:///music/current.mp3"))
        pair.sessionPlayer.play()
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.FOCUSED,
            fixture.controller.audioFocusSnapshot.phase
        )
        pair.activePlayer.pause()

        fixture.controller.cancelStandbyAndBoundary(boundaryWasReachedBeforeClear = true)

        assertTrue(pair.activePlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.FOCUSED,
            fixture.controller.audioFocusSnapshot.phase
        )
    }

    @Test
    fun clearingReachedBoundaryAfterTransientFocusLossDoesNotResume() = withFixture { fixture ->
        val pair = fixture.pair
        pair.activePlayer.setMediaItem(MediaItem.fromUri("file:///music/current.mp3"))
        pair.sessionPlayer.play()
        val listener = shadowOf(fixture.audioManager).lastAudioFocusRequest.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.TRANSIENT_LOSS,
            fixture.controller.audioFocusSnapshot.phase
        )
        assertFalse(pair.activePlayer.playWhenReady)

        fixture.controller.cancelStandbyAndBoundary(boundaryWasReachedBeforeClear = true)

        assertFalse(pair.activePlayer.playWhenReady)
        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.TRANSIENT_LOSS,
            fixture.controller.audioFocusSnapshot.phase
        )
    }

    @Test
    fun transitionObserverReceivesFocusAndExternalMutationEvents() = withFixture { fixture ->
        val events = mutableListOf<CrossfadePairCommandController.Event>()
        fixture.controller.setTransitionEventListener(events::add)

        fixture.pair.sessionPlayer.play()
        assertTrue(events.contains(CrossfadePairCommandController.Event.FOCUS_PLAYED))

        fixture.pair.sessionPlayer.pause()
        assertTrue(events.contains(CrossfadePairCommandController.Event.USER_PAUSED))

        fixture.controller.onSeekRequested()
        fixture.controller.onQueueMutationRequested()
        fixture.controller.onTraversalChanged()
        fixture.controller.onStopRequested()

        assertTrue(events.contains(CrossfadePairCommandController.Event.SEEKED))
        assertTrue(events.contains(CrossfadePairCommandController.Event.QUEUE_CHANGED))
        assertTrue(events.contains(CrossfadePairCommandController.Event.TRAVERSAL_CHANGED))
        assertTrue(events.contains(CrossfadePairCommandController.Event.STOPPED))
    }

    @Test
    fun queueAndTraversalCommandsAdvanceTheGenerationAndClearStaleStandby() = withFixture { fixture ->
        val pair = fixture.pair
        pair.standbyPlayer.setMediaItem(MediaItem.fromUri("file:///music/stale.mp3"))

        pair.sessionPlayer.setMediaItems(
            listOf(
                MediaItem.Builder().setMediaId("one")
                    .setUri("file:///music/one.mp3").build(),
                MediaItem.Builder().setMediaId("two")
                    .setUri("file:///music/two.mp3").build()
            ),
            /* startIndex= */ 0,
            /* startPositionMs= */ 0L
        )

        assertEquals(1L, fixture.controller.currentQueueRevision)
        assertEquals(0, pair.standbyPlayer.mediaItemCount)

        pair.sessionPlayer.shuffleModeEnabled = true

        assertEquals(2L, fixture.controller.currentQueueRevision)
        assertEquals(0, pair.standbyPlayer.mediaItemCount)

        pair.standbyPlayer.setMediaItem(MediaItem.fromUri("file:///music/old-next.mp3"))
        fixture.controller.onLogicalMediaItemChanged()

        assertEquals(3L, fixture.controller.currentQueueRevision)
        assertEquals(0, pair.standbyPlayer.mediaItemCount)
    }

    @Test
    fun playbackParametersAndTrackSelectionAreMirroredToMutedStandby() = withFixture { fixture ->
        val pair = fixture.pair
        val playbackParameters = PlaybackParameters(1.35f, 1.05f)
        val trackSelection = pair.activePlayer.trackSelectionParameters
            .buildUpon()
            .setPreferredAudioLanguage("fr")
            .build()

        pair.sessionPlayer.playbackParameters = playbackParameters
        pair.sessionPlayer.trackSelectionParameters = trackSelection

        assertEquals(playbackParameters, pair.activePlayer.playbackParameters)
        assertEquals(playbackParameters, pair.standbyPlayer.playbackParameters)
        assertEquals(trackSelection, pair.activePlayer.trackSelectionParameters)
        assertEquals(trackSelection, pair.standbyPlayer.trackSelectionParameters)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun mediaSessionMasterVolumeAndMuteOperationsReachBothPlayers() = withFixture { fixture ->
        val pair = fixture.pair
        pair.setGains(outgoing = 0.4f, incoming = 0.6f)

        pair.sessionPlayer.setVolume(0.5f)

        assertEquals(0.2f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.3f, pair.standbyPlayer.volume, 0.00001f)

        pair.sessionPlayer.mute()

        assertEquals(0f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0f, pair.standbyPlayer.volume, 0.00001f)

        pair.sessionPlayer.unmute()

        assertEquals(0.2f, pair.activePlayer.volume, 0.00001f)
        assertEquals(0.3f, pair.standbyPlayer.volume, 0.00001f)
        assertEquals(0.5f, pair.sessionPlayer.volume, 0.00001f)
    }

    @Test
    fun closeKeepsCommandHookFailClosedAndDoesNotReleaseCallerOwnedPair() = withFixture { fixture ->
        fixture.pair.sessionPlayer.play()
        fixture.controller.close()

        assertEquals(
            CrossfadeAudioFocusPolicy.Phase.IDLE,
            fixture.controller.audioFocusSnapshot.phase
        )
        assertNotNull(shadowOf(fixture.audioManager).lastAbandonedAudioFocusRequest)

        // A closed controller must not silently fall back to unfocused single-player playback.
        try {
            fixture.pair.sessionPlayer.play()
        } catch (expected: IllegalStateException) {
            assertFalse(fixture.pair.activePlayer.playWhenReady)
            // The pair is still alive and remains the caller's release responsibility.
            fixture.pair.setMasterVolume(0.75f)
            assertEquals(0.75f, fixture.pair.logicalMasterVolume, 0.00001f)
            return@withFixture
        }
        throw AssertionError("A closed command controller must reject further MediaSession playback")
    }
}
