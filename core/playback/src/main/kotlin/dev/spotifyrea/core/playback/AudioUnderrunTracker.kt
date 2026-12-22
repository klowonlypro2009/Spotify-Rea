package dev.spotifyrea.core.playback

/**
 * Thread-safe, service-lifetime summary of Media3 audio output underrun callbacks.
 *
 * The count records callback events, not the duration of audible glitches or a normalized
 * underrun rate. Buffer-duration metadata may be absent for non-PCM output.
 */
class AudioUnderrunTracker {

    data class Snapshot(
        val totalCount: Long,
        val lastBufferSizeBytes: Int?,
        val lastBufferDurationMs: Long?,
        val lastElapsedSinceLastFeedMs: Long?
    )

    private var totalCount = 0L
    private var lastBufferSizeBytes: Int? = null
    private var lastBufferDurationMs: Long? = null
    private var lastElapsedSinceLastFeedMs: Long? = null

    @Synchronized
    fun record(
        bufferSizeBytes: Int,
        bufferDurationMs: Long,
        elapsedSinceLastFeedMs: Long
    ) {
        totalCount++
        lastBufferSizeBytes = bufferSizeBytes.takeIf { it >= 0 }
        lastBufferDurationMs = bufferDurationMs.takeIf { it >= 0L }
        lastElapsedSinceLastFeedMs = elapsedSinceLastFeedMs.takeIf { it >= 0L }
    }

    @Synchronized
    fun snapshot(): Snapshot = Snapshot(
        totalCount = totalCount,
        lastBufferSizeBytes = lastBufferSizeBytes,
        lastBufferDurationMs = lastBufferDurationMs,
        lastElapsedSinceLastFeedMs = lastElapsedSinceLastFeedMs
    )

    @Synchronized
    fun reset() {
        totalCount = 0L
        lastBufferSizeBytes = null
        lastBufferDurationMs = null
        lastElapsedSinceLastFeedMs = null
    }
}
