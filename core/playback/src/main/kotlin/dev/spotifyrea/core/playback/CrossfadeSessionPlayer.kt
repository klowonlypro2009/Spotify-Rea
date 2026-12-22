package dev.spotifyrea.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Intercepts MediaSession-facing commands that must be coordinated across a player pair.
 *
 * A service coordinator installs this handler after constructing the pair. While installed,
 * Play/Pause are not forwarded directly to either ExoPlayer: the coordinator requests/abandons
 * the one pair-level audio-focus request and starts/pauses both players after the focus result.
 * Seek/queue/repeat/shuffle changes are announced before the active delegate handles them, so
 * the coordinator can cancel or invalidate a preloaded next item first.
 *
 * This hook is optional. With no handler installed, the facade forwards commands normally and
 * remains a transparent Media3 logical-player wrapper.
 */
interface CrossfadeSessionCommandInterceptor {
    fun onPlayRequested()
    fun onPauseRequested()
    fun onStopRequested()
    fun onSeekRequested()
    fun onQueueMutationRequested()
    fun onTraversalChanged()
    fun onPlaybackParametersRequested(parameters: PlaybackParameters)
    fun onTrackSelectionParametersRequested(parameters: TrackSelectionParameters)
}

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
    private var commandInterceptor: CrossfadeSessionCommandInterceptor? = null

    /**
     * Installs or removes the service-owned pair command interceptor.
     *
     * Call on the player's application looper. Passing null restores transparent forwarding.
     */
    fun setCommandInterceptor(interceptor: CrossfadeSessionCommandInterceptor?) {
        verifyApplicationThread()
        check(!releaseRequested) { "CrossfadeSessionPlayer has already been released" }
        commandInterceptor = interceptor
    }

    /**
     * Makes [nextActivePlayer] the one logical player exposed to MediaSession.
     *
     * Media3 migrates the forwarding listener and invalidates wrapper state. Both players must use
     * the same application looper; Media3 enforces that requirement in [setPlayer]. The caller
     * remains responsible for the old delegate's lifecycle after this method returns.
     */
    fun promoteTo(nextActivePlayer: Player) {
        check(!releaseRequested) { "CrossfadeSessionPlayer has already been released" }
        require(nextActivePlayer !== getPlayer()) {
            "The new active player must differ from the current delegate"
        }
        setPlayer(nextActivePlayer)
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val interceptor = commandInterceptor ?: return super.handleSetPlayWhenReady(playWhenReady)
        if (playWhenReady) {
            interceptor.onPlayRequested()
        } else {
            interceptor.onPauseRequested()
        }
        // The pair owner changes the underlying ExoPlayers only after the shared focus policy
        // returns GRANTED (or on an explicit Pause request). Do not set playWhenReady on one
        // delegate ahead of the other.
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        commandInterceptor?.onStopRequested()
        return super.handleStop()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        commandInterceptor?.onSeekRequested()
        return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ): ListenableFuture<*> {
        commandInterceptor?.onQueueMutationRequested()
        return super.handleSetMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun handleAddMediaItems(
        index: Int,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<*> {
        commandInterceptor?.onQueueMutationRequested()
        return super.handleAddMediaItems(index, mediaItems)
    }

    override fun handleMoveMediaItems(
        fromIndex: Int,
        toIndex: Int,
        newIndex: Int
    ): ListenableFuture<*> {
        commandInterceptor?.onQueueMutationRequested()
        return super.handleMoveMediaItems(fromIndex, toIndex, newIndex)
    }

    override fun handleRemoveMediaItems(
        fromIndex: Int,
        toIndex: Int
    ): ListenableFuture<*> {
        commandInterceptor?.onQueueMutationRequested()
        return super.handleRemoveMediaItems(fromIndex, toIndex)
    }

    override fun handleReplaceMediaItems(
        fromIndex: Int,
        toIndex: Int,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<*> {
        commandInterceptor?.onQueueMutationRequested()
        return super.handleReplaceMediaItems(fromIndex, toIndex, mediaItems)
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        commandInterceptor?.onTraversalChanged()
        return super.handleSetRepeatMode(repeatMode)
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        commandInterceptor?.onTraversalChanged()
        return super.handleSetShuffleModeEnabled(shuffleModeEnabled)
    }

    override fun handleSetPlaybackParameters(
        playbackParameters: PlaybackParameters
    ): ListenableFuture<*> {
        commandInterceptor?.onPlaybackParametersRequested(playbackParameters)
        return super.handleSetPlaybackParameters(playbackParameters)
    }

    override fun handleSetTrackSelectionParameters(
        trackSelectionParameters: TrackSelectionParameters
    ): ListenableFuture<*> {
        commandInterceptor?.onTrackSelectionParametersRequested(trackSelectionParameters)
        return super.handleSetTrackSelectionParameters(trackSelectionParameters)
    }

    /**
     * Releases the active delegate when the facade is released.
     *
     * The inactive/standby player is deliberately not released here: the service-owned pair
     * manager must release both players exactly once during teardown.
     */
    override fun handleRelease(): ListenableFuture<*> {
        releaseRequested = true
        commandInterceptor = null
        return super.handleRelease()
    }
}
