package dev.spotifyrea.core.playback

/**
 * Shared playback-speed presets and validation.
 *
 * Media3 owns the actual time-stretch/resampling implementation. This policy
 * only constrains values persisted by the app and displayed by the UI.
 */
object PlaybackSpeedPolicy {
    const val DEFAULT_SPEED = 1.0f
    const val DEFAULT_INDEX = 2

    val PRESETS: List<Float> = listOf(
        0.5f,
        0.75f,
        1.0f,
        1.25f,
        1.5f,
        1.75f,
        2.0f
    )

    fun normalize(speed: Float): Float? {
        if (!speed.isFinite()) return null
        return PRESETS.firstOrNull { it == speed }
    }

    fun formatLabel(speed: Float): String {
        val normalized = normalize(speed) ?: DEFAULT_SPEED
        val number = if (normalized % 1f == 0f) {
            normalized.toInt().toString()
        } else {
            normalized.toString().removeSuffix("0")
        }
        return number + "×"
    }
}
