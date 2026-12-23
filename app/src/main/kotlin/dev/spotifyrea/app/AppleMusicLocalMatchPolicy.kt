package dev.spotifyrea.app

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

internal enum class AppleMusicMatchConfidence(val label: String) {
    HIGH("High confidence"),
    MEDIUM("Medium confidence"),
    LOW("Low confidence")
}

internal data class AppleMusicLocalMatch(
    val track: LocalLibraryTrack,
    val score: Int,
    val confidence: AppleMusicMatchConfidence
)

/** Heuristic suggestions only; never changes or replaces a user's local files. */
internal object AppleMusicLocalMatchPolicy {
    fun rank(
        tracks: List<LocalLibraryTrack>,
        result: AppleMusicResult,
        maxResults: Int = 5
    ): List<AppleMusicLocalMatch> {
        if (result.type != AppleMusicEntityType.SONG || maxResults <= 0) return emptyList()
        val remoteTitle = normalize(result.title) ?: return emptyList()
        val remoteArtist = normalize(result.artist)
        val remoteAlbum = normalize(result.album)
        if (remoteArtist == null && remoteAlbum == null) return emptyList()

        return tracks.distinctBy(LocalLibraryTrack::uri).mapNotNull { track ->
            val titleSource = track.title?.takeIf(String::isNotBlank)
                ?: track.displayName.substringBeforeLast('.', track.displayName)
            val localTitle = normalize(titleSource) ?: return@mapNotNull null
            val titleScore = similarity(localTitle, remoteTitle)
            if (titleScore < MIN_TITLE_SIMILARITY) return@mapNotNull null

            val components = mutableListOf(titleScore to TITLE_WEIGHT)
            val localArtist = normalize(track.artist)
            if (localArtist != null && remoteArtist != null) {
                components += similarity(localArtist, remoteArtist) to ARTIST_WEIGHT
            }
            val localAlbum = normalize(track.album)
            if (localAlbum != null && remoteAlbum != null) {
                components += similarity(localAlbum, remoteAlbum) to ALBUM_WEIGHT
            }
            if (components.size == 1 ||
                components.drop(1).maxOf { it.first } < MIN_SECONDARY_SIMILARITY
            ) return@mapNotNull null

            val score = (
                components.sumOf { (value, weight) -> value * weight } /
                    components.sumOf { it.second }.toDouble() * 100.0
                ).roundToInt().coerceIn(0, 100)
            if (score < MIN_DISPLAY_SCORE) return@mapNotNull null
            val confidence = when {
                score >= HIGH_CONFIDENCE_SCORE -> AppleMusicMatchConfidence.HIGH
                score >= MEDIUM_CONFIDENCE_SCORE -> AppleMusicMatchConfidence.MEDIUM
                else -> AppleMusicMatchConfidence.LOW
            }
            AppleMusicLocalMatch(track, score, confidence)
        }.sortedWith(
            compareByDescending<AppleMusicLocalMatch> { it.score }
                .thenBy { it.track.displayTitle.lowercase(Locale.ROOT) }
                .thenBy { it.track.uri }
        ).take(maxResults)
    }

    private fun normalize(value: String?): String? {
        if (value.isNullOrBlank()) return null
        return Normalizer.normalize(value, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
            .takeIf(String::isNotBlank)
    }

    private fun similarity(first: String, second: String): Double {
        if (first == second) return 1.0
        val longest = maxOf(first.length, second.length)
        if (longest == 0 || absLengthDifference(first, second) > longest * (1.0 - MIN_TITLE_SIMILARITY)) {
            return 0.0
        }
        var previous = IntArray(second.length + 1) { it }
        var current = IntArray(second.length + 1)
        for (i in first.indices) {
            current[0] = i + 1
            for (j in second.indices) {
                val substitution = if (first[i] == second[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + substitution
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return (longest - previous[second.length]).toDouble() / longest
    }

    private fun absLengthDifference(first: String, second: String) =
        kotlin.math.abs(first.length - second.length)

    private const val TITLE_WEIGHT = 65
    private const val ARTIST_WEIGHT = 25
    private const val ALBUM_WEIGHT = 10
    private const val MIN_TITLE_SIMILARITY = 0.68
    private const val MIN_SECONDARY_SIMILARITY = 0.55
    private const val MIN_DISPLAY_SCORE = 65
    private const val HIGH_CONFIDENCE_SCORE = 92
    private const val MEDIUM_CONFIDENCE_SCORE = 78
}
