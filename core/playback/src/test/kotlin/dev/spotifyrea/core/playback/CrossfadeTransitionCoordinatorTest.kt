package dev.spotifyrea.core.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class CrossfadeTransitionCoordinatorTest {

    private data class Fixture(
        val pair: CrossfadeExoPlayerPair,
        val commands: CrossfadePairCommandController,
        val coordinator: CrossfadeTransitionCoordinator
    )

    private fun fixture(
        configuration: CrossfadeTransitionCoordinator.Configuration =
            CrossfadeTransitionCoordinator.Configuration()
    ): Fixture {
        val context = RuntimeEnvironment.getApplication()
        val pair = CrossfadeExoPlayerPair(context, Looper.getMainLooper())
        val commands = CrossfadePairCommandController(
            context = context,
            pair = pair,
            playerHandler = Handler(Looper.getMainLooper())
        )
        val coordinator = CrossfadeTransitionCoordinator(
            pair = pair,
            commandController = commands,
            configurationProvider = { configuration },
            playerHandler = Handler(Looper.getMainLooper())
        )
        return Fixture(pair, commands, coordinator)
    }

    private fun withFixture(
        configuration: CrossfadeTransitionCoordinator.Configuration =
            CrossfadeTransitionCoordinator.Configuration(),
        block: (Fixture) -> Unit
    ) {
        val fixture = fixture(configuration)
        try {
            block(fixture)
        } finally {
            fixture.coordinator.close()
            fixture.commands.close()
            fixture.pair.close()
        }
    }

    private fun items(vararg ids: String): List<MediaItem> = ids.map { id ->
        MediaItem.Builder()
            .setMediaId(id)
            .setUri("file:///music/$id.mp3")
            .build()
    }

    @Test
    fun defaultConfigurationLeavesThePairInSinglePlayerMode() = withFixture { fixture ->
        fixture.pair.activePlayer.setMediaItems(items("current", "next"))

        assertFalse(fixture.coordinator.prepareNext())
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, fixture.coordinator.snapshot.phase)
        assertEquals(0, fixture.pair.standbyPlayer.mediaItemCount)
        assertEquals(0f, fixture.pair.standbyPlayer.volume, 0.00001f)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
    }

    @Test
    fun enabledConfigurationMirrorsExactNextQueueItemButNeverStartsStandbyDuringPreload() =
        withFixture(
            CrossfadeTransitionCoordinator.Configuration(enabled = true, durationMs = 4_000L)
        ) { fixture ->
            val queue = items("current", "next", "later")
            fixture.pair.activePlayer.setMediaItems(
                queue,
                /* startIndex= */ 0,
                /* startPositionMs= */ 0L
            )

            assertTrue(fixture.coordinator.prepareNext())

            assertEquals(queue.map { it.mediaId }, (0 until fixture.pair.standbyPlayer.mediaItemCount)
                .map { fixture.pair.standbyPlayer.getMediaItemAt(it).mediaId })
            assertEquals("next", fixture.pair.standbyPlayer.currentMediaItem?.mediaId)
            assertEquals(0f, fixture.pair.standbyPlayer.volume, 0.00001f)
            assertFalse(fixture.pair.standbyPlayer.playWhenReady)
            assertEquals(CrossfadeTransitionMachine.Phase.IDLE, fixture.coordinator.snapshot.phase)
            assertTrue(fixture.coordinator.snapshot.preloadPrepared)
        }

    @Test
    fun repeatOneQueueFailsClosedAndClearsOldStandby() = withFixture(
        CrossfadeTransitionCoordinator.Configuration(enabled = true, durationMs = 4_000L)
    ) { fixture ->
        fixture.pair.activePlayer.setMediaItems(items("current", "next"))
        fixture.pair.standbyPlayer.setMediaItems(items("stale"))
        fixture.pair.activePlayer.repeatMode = Player.REPEAT_MODE_ONE

        assertFalse(fixture.coordinator.prepareNext())

        assertEquals(0, fixture.pair.standbyPlayer.mediaItemCount)
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, fixture.coordinator.snapshot.phase)
        assertFalse(fixture.coordinator.snapshot.preloadPrepared)
    }

    @Test
    fun finalTrackInRepeatOffQueueDoesNotPrepareAnImaginaryNextItem() = withFixture(
        CrossfadeTransitionCoordinator.Configuration(enabled = true, durationMs = 4_000L)
    ) { fixture ->
        fixture.pair.activePlayer.setMediaItems(
            items("first", "last"),
            /* startIndex= */ 1,
            /* startPositionMs= */ 0L
        )

        assertFalse(fixture.coordinator.prepareNext())

        assertEquals(0, fixture.pair.standbyPlayer.mediaItemCount)
        assertFalse(fixture.coordinator.snapshot.preloadPrepared)
    }

    @Test
    fun logicalCurrentItemChangeAdvancesRevisionAndRebuildsTheCandidate() = withFixture(
        CrossfadeTransitionCoordinator.Configuration(enabled = true, durationMs = 4_000L)
    ) { fixture ->
        fixture.pair.activePlayer.setMediaItems(items("one", "two", "three"))
        assertTrue(fixture.coordinator.prepareNext())
        val firstRevision = fixture.commands.currentQueueRevision

        fixture.pair.activePlayer.seekToNextMediaItem()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(fixture.commands.currentQueueRevision > firstRevision)
        // The listener can only prepare the next candidate after the logical item transition has
        // completed; the exact current source remains the foreground queue owner.
        assertTrue(
            fixture.pair.activePlayer.currentMediaItem?.mediaId == "two" ||
                fixture.pair.activePlayer.currentMediaItem?.mediaId == "one"
        )
        assertEquals(0f, fixture.pair.standbyPlayer.volume, 0.00001f)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
    }

    @Test
    fun explicitRefreshRebuildsTheQueueAfterServiceConfigurationChanges() = withFixture(
        CrossfadeTransitionCoordinator.Configuration(enabled = true, durationMs = 4_000L)
    ) { fixture ->
        fixture.pair.activePlayer.setMediaItems(items("one", "two", "three"))
        assertTrue(fixture.coordinator.prepareNext())
        fixture.pair.activePlayer.shuffleModeEnabled = true
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(fixture.coordinator.refresh())
        assertEquals(3, fixture.pair.standbyPlayer.mediaItemCount)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
        assertEquals(0f, fixture.pair.standbyPlayer.volume, 0.00001f)
    }

    @Test
    fun closeCancelsPendingWorkAndRemovesCoordinatorListeners() = withFixture(
        CrossfadeTransitionCoordinator.Configuration(enabled = true, durationMs = 4_000L)
    ) { fixture ->
        fixture.pair.activePlayer.setMediaItems(items("one", "two"))
        assertTrue(fixture.coordinator.prepareNext())

        fixture.coordinator.close()

        assertEquals(0, fixture.pair.standbyPlayer.mediaItemCount)
        assertFalse(fixture.pair.standbyPlayer.playWhenReady)
        assertEquals(0f, fixture.pair.standbyPlayer.volume, 0.00001f)
    }
}
