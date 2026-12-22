package dev.spotifyrea.core.playback

import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture

/**
 * MediaSession-facing logical player for a future service-owned dual-player crossfade runtime.
 *
 * The player delegates all visible state and commands to the current active [Player]. Promotion
 * swaps that delegate through Media3's listener-aware [ForwardingSimpleBasePlayer.setPlayer].
 * This class does not create, prepare, synchronize, or release the standby player.
 *
 * The service must own both concrete players, run all operations on their shared application
 * looper, keep the standby queue/configuration synchronized, and release the standby player
 * separately. Releasing this facade releases only its current delegate.
 */
@UnstableApi
class CrossfadeSessionPlayer(initialPlayer: Player) : ForwardingSimpleBasePlayer(initialPlayer) {

    private var releaseRequested = false

    /**
     * Makes [nextActivePlayer] the one logical player exposed to MediaSession.
     *
     * Media3 migrates the forwarding listener and invalidates the wrapper state. Both players
     * must use the same application looper; Media3 enforces that requirement in [setPlayer].
     * The caller remains responsible for the old delegate's lifecycle after this method returns.
     */
    fun promoteTo(nextActivePlayer: Player) {
        check(!releaseRequested) { "CrossfadeSessionPlayer has already been released" }
        require(nextActivePlayer !== getPlayer()) {
            "The new active player must differ from the current delegate"
        }
        setPlayer(nextActivePlayer)
    }

    /**
     * Releases the active delegate when the facade is released.
     *
     * The inactive/standby player is deliberately not released here: the service-owned pair
     * manager must release both players exactly once during teardown.
     */
    override fun handleRelease(): ListenableFuture<*> {
        releaseRequested = true
        return super.handleRelease()
    }
}
