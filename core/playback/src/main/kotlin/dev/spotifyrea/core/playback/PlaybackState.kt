package dev.spotifyrea.core.playback

/**
 * App-facing playback states. These types deliberately do not expose
 * ExoPlayer classes, so the rest of the app can remain player-implementation
 * agnostic.
 */
sealed interface PlaybackState {

    data object Idle : PlaybackState

    data class Buffering(
        val positionMs: Long
    ) : PlaybackState {
        init {
            require(positionMs >= 0L) { "positionMs must not be negative" }
        }
    }

    data class Playing(
        val positionMs: Long,
        val durationMs: Long?
    ) : PlaybackState {
        init {
            require(positionMs >= 0L) { "positionMs must not be negative" }
            require(durationMs == null || durationMs >= 0L) {
                "durationMs must be null or non-negative"
            }
        }
    }

    data class Paused(
        val positionMs: Long,
        val durationMs: Long?
    ) : PlaybackState {
        init {
            require(positionMs >= 0L) { "positionMs must not be negative" }
            require(durationMs == null || durationMs >= 0L) {
                "durationMs must be null or non-negative"
            }
        }
    }

    data object Ended : PlaybackState

    data class Failed(
        val message: String,
        val errorCode: Int
    ) : PlaybackState {
        init {
            require(message.isNotBlank()) { "message must not be blank" }
        }
    }
}

fun interface PlaybackStateListener {
    fun onStateChanged(state: PlaybackState)
}
