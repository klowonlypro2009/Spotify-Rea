package dev.spotifyrea.core.playback

/**
 * Coordinates lifecycle events for Android's external audio-effect control session.
 *
 * A positive audio-session ID is published only while playback is active. Session changes
 * close the previously published ID before opening the replacement. A zero or negative ID
 * means that no usable platform audio session is currently available.
 *
 * This class only emits actions; the Android application layer owns the broadcasts.
 */
class AudioEffectSessionPolicy {

    enum class ActionType {
        OPEN,
        CLOSE
    }

    data class Action(
        val type: ActionType,
        val audioSessionId: Int
    )

    private var audioSessionId = 0
    private var playbackActive = false
    private var publishedSessionId = 0

    @Synchronized
    fun onAudioSessionIdChanged(newAudioSessionId: Int): List<Action> {
        val normalizedId = newAudioSessionId.takeIf { it > 0 } ?: 0
        if (normalizedId == audioSessionId) return emptyList()

        val actions = mutableListOf<Action>()
        closePublishedSession(actions)
        audioSessionId = normalizedId
        publishIfRequired(actions)
        return actions
    }

    @Synchronized
    fun onPlaybackActiveChanged(active: Boolean): List<Action> {
        if (playbackActive == active) return emptyList()

        playbackActive = active
        val actions = mutableListOf<Action>()
        if (active) {
            publishIfRequired(actions)
        } else {
            closePublishedSession(actions)
        }
        return actions
    }

    /** Closes any published session and resets the policy for service teardown. */
    @Synchronized
    fun close(): List<Action> {
        val actions = mutableListOf<Action>()
        closePublishedSession(actions)
        audioSessionId = 0
        playbackActive = false
        return actions
    }

    private fun publishIfRequired(actions: MutableList<Action>) {
        if (!playbackActive || audioSessionId <= 0 || publishedSessionId == audioSessionId) {
            return
        }
        closePublishedSession(actions)
        publishedSessionId = audioSessionId
        actions += Action(ActionType.OPEN, audioSessionId)
    }

    private fun closePublishedSession(actions: MutableList<Action>) {
        val previousSessionId = publishedSessionId
        if (previousSessionId > 0) {
            actions += Action(ActionType.CLOSE, previousSessionId)
        }
        publishedSessionId = 0
    }
}
