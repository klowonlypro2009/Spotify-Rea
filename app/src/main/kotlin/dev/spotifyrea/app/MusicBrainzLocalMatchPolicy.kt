package dev.spotifyrea.app

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class MusicBrainzMatchConfidence(val label: String) {
    HIGH("High confidence"),
    MEDIUM("Medium confidence"),
    LOW("Low confidence")
}

internal data class MusicBrainzLocalMatch(
    val track: LocalLibraryTrack,
    val score: Int,
    val confidence: MusicBrainzMatchConfidence
)

/**
 * Produces ranked suggestions only. A score is a heuristic, not a probability
 * or proof of identity; callers must let the user choose what to do.
 */
internal object MusicBrainzLocalMatchPolicy {
    fun rank(
        tracks: List<LocalLibraryTrack>,
        recording: MusicBrainzDetail,
        maxResults: Int = 5
    ): List<MusicBrainzLocalMatch> {
        if (recording.type != MusicBrainzEntityType.RECORDING || maxResults <= 0) return emptyList()
        val remoteTitle = normalize(recording.title) ?: return emptyList()
        val remoteArtist = normalize(recording.subtitle)
        val remoteAlbum = normalize(recording.releases.firstOrNull()?.title)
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
            if (components.size == 1) return@mapNotNull null
            if (components.drop(1).maxOf { it.first } < MIN_SECONDARY_SIMILARITY) {
                return@mapNotNull null
            }

            val totalWeight = components.sumOf { it.second }
            val score = (
                components.sumOf { (value, weight) -> value * weight } /
                    totalWeight.toDouble() * 100.0
                ).roundToInt().coerceIn(0, 100)
            if (score < MIN_DISPLAY_SCORE) return@mapNotNull null

            val confidence = when {
                score >= HIGH_CONFIDENCE_SCORE -> MusicBrainzMatchConfidence.HIGH
                score >= MEDIUM_CONFIDENCE_SCORE -> MusicBrainzMatchConfidence.MEDIUM
                else -> MusicBrainzMatchConfidence.LOW
            }
            MusicBrainzLocalMatch(track, score, confidence)
        }.sortedWith(
            compareByDescending<MusicBrainzLocalMatch> { it.score }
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
        if (longest == 0) return 1.0
        if (abs(first.length - second.length) > longest * (1.0 - MIN_TITLE_SIMILARITY)) {
            return 0.0
        }

        var previous = IntArray(second.length + 1) { it }
        var current = IntArray(second.length + 1)
        for (i in first.indices) {
            current[0] = i + 1
            for (j in second.indices) {
                val substitutionCost = if (first[i] == second[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + substitutionCost
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return (longest - previous[second.length]).toDouble() / longest
    }

    private const val TITLE_WEIGHT = 65
    private const val ARTIST_WEIGHT = 25
    private const val ALBUM_WEIGHT = 10
    private const val MIN_TITLE_SIMILARITY = 0.68
    private const val MIN_SECONDARY_SIMILARITY = 0.55
    private const val MIN_DISPLAY_SCORE = 65
    private const val HIGH_CONFIDENCE_SCORE = 92
    private const val MEDIUM_CONFIDENCE_SCORE = 78
}
