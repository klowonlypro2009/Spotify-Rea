package dev.spotifyrea.core.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistPreloadPolicyTest {

    @Test
    fun disabledByDefaultPolicyReturnsNoPreloadTarget() {
        assertNull(
            PlaylistPreloadPolicy.targetPreloadDurationUs(
                enabled = false,
                mediaItemCount = 4,
                repeatMode = Player.REPEAT_MODE_OFF
            )
        )
    }

    @Test
    fun enabledQueueWithDistinctNextItemUsesBoundedThreeSecondTarget() {
        assertEquals(
            3_000_000L,
            PlaylistPreloadPolicy.targetPreloadDurationUs(
                enabled = true,
                mediaItemCount = 4,
                repeatMode = Player.REPEAT_MODE_OFF
            )
        )
    }

    @Test
    fun singleItemOrEmptyQueueDoesNotPreloadItself() {
        assertNull(
            PlaylistPreloadPolicy.targetPreloadDurationUs(
                enabled = true,
                mediaItemCount = 1,
                repeatMode = Player.REPEAT_MODE_ALL
            )
        )
        assertNull(
            PlaylistPreloadPolicy.targetPreloadDurationUs(
                enabled = true,
                mediaItemCount = 0,
                repeatMode = Player.REPEAT_MODE_OFF
            )
        )
    }

    @Test
    fun repeatOneBypassesPreloadEvenWithMultipleQueueItems() {
        assertNull(
            PlaylistPreloadPolicy.targetPreloadDurationUs(
                enabled = true,
                mediaItemCount = 3,
                repeatMode = Player.REPEAT_MODE_ONE
            )
        )
    }

    @Test
    fun repeatAllCanPreloadTheNextTraversalItem() {
        assertEquals(
            PlaylistPreloadPolicy.TARGET_PRELOAD_DURATION_US,
            PlaylistPreloadPolicy.targetPreloadDurationUs(
                enabled = true,
                mediaItemCount = 3,
                repeatMode = Player.REPEAT_MODE_ALL
            )
        )
    }
}
