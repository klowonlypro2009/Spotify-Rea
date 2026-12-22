package dev.spotifyrea.core.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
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
    fun onVolumeRequested(volume: Float, volumeOperationType: Int)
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
    private var logicalVolumeProvider: (() -> Float)? = null
    private var logicalUnmuteVolumeProvider: (() -> Float)? = null
    private var logicalVolumeSetter: ((Float, Int) -> Unit)? = null
    private var queueMutationDepth = 0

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
     * Supplies the app's master volume separately from the per-player crossfade gains.
     *
     * MediaSession reads the logical volume through this provider while the concrete ExoPlayers
     * receive masterVolume × outgoing/incomingGain. Passing null restores delegate volume reads.
     */
    fun setLogicalVolumeProvider(
        provider: (() -> Float)?,
        unmuteVolumeProvider: (() -> Float)? = null,
        onSetVolume: ((Float, Int) -> Unit)? = null
    ) {
        verifyApplicationThread()
        check(!releaseRequested) { "CrossfadeSessionPlayer has already been released" }
        logicalVolumeProvider = provider
        logicalUnmuteVolumeProvider = unmuteVolumeProvider
        logicalVolumeSetter = onSetVolume
        invalidateState()
    }

    override fun getState(): SimpleBasePlayer.State {
        val state = super.getState()
        val builder = state.buildUpon()
        logicalVolumeProvider?.invoke()?.let { volume ->
            builder.setVolume(volume.coerceIn(0f, 1f))
        }
        logicalUnmuteVolumeProvider?.invoke()?.let { volume ->
            builder.setUnmuteVolume(volume.coerceIn(0f, 1f))
        }
        return builder.build()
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

    private fun handleQueueMutation(
        operation: () -> ListenableFuture<*>
    ): ListenableFuture<*> {
        if (queueMutationDepth == 0) {
            commandInterceptor?.onQueueMutationRequested()
        }
        queueMutationDepth++
        return try {
            operation()
        } finally {
            queueMutationDepth--
        }
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ): ListenableFuture<*> = handleQueueMutation {
        super.handleSetMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun handleAddMediaItems(
        index: Int,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<*> = handleQueueMutation {
        super.handleAddMediaItems(index, mediaItems)
    }

    override fun handleMoveMediaItems(
        fromIndex: Int,
        toIndex: Int,
        newIndex: Int
    ): ListenableFuture<*> = handleQueueMutation {
        super.handleMoveMediaItems(fromIndex, toIndex, newIndex)
    }

    override fun handleRemoveMediaItems(
        fromIndex: Int,
        toIndex: Int
    ): ListenableFuture<*> = handleQueueMutation {
        super.handleRemoveMediaItems(fromIndex, toIndex)
    }

    override fun handleReplaceMediaItems(
        fromIndex: Int,
        toIndex: Int,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<*> = handleQueueMutation {
        super.handleReplaceMediaItems(fromIndex, toIndex, mediaItems)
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

    override fun handleSetVolume(
        volume: Float,
        volumeOperationType: Int
    ): ListenableFuture<*> {
        val interceptor = commandInterceptor
        if (interceptor != null) {
            interceptor.onVolumeRequested(volume, volumeOperationType)
            return Futures.immediateVoidFuture()
        }
        val volumeSetter = logicalVolumeSetter
        if (volumeSetter != null) {
            volumeSetter(volume, volumeOperationType)
            return Futures.immediateVoidFuture()
        }
        return super.handleSetVolume(volume, volumeOperationType)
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
        logicalVolumeProvider = null
        logicalUnmuteVolumeProvider = null
        logicalVolumeSetter = null
        return super.handleRelease()
    }
}
