package dev.spotifyrea.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

internal enum class MusicBrainzEntityType(
    val endpoint: String,
    val resultKey: String,
    val label: String
) {
    RECORDING("recording", "recordings", "Songs"),
    RELEASE_GROUP("release-group", "release-groups", "Albums"),
    ARTIST("artist", "artists", "Artists")
}

internal data class MusicBrainzResult(
    val id: String,
    val type: MusicBrainzEntityType,
    val title: String,
    val subtitle: String?,
    val detail: String?,
    val webUrl: String
)

internal data class MusicBrainzTrack(
    val position: String,
    val title: String,
    val artist: String?,
    val durationMs: Long?,
    val recordingId: String?
)

internal data class MusicBrainzDetail(
    val id: String,
    val type: MusicBrainzEntityType,
    val title: String,
    val subtitle: String?,
    val detail: String?,
    val webUrl: String,
    val albums: List<MusicBrainzResult> = emptyList(),
    val tracks: List<MusicBrainzTrack> = emptyList(),
    val releases: List<MusicBrainzRecordingRelease> = emptyList(),
    val durationMs: Long? = null,
    val isrcs: List<String> = emptyList()
)

internal data class MusicBrainzRecordingRelease(
    val id: String,
    val title: String,
    val date: String?,
    val country: String?,
    val status: String?,
    val webUrl: String
)

internal data class MusicBrainzSearchPage(
    val results: List<MusicBrainzResult>,
    val totalCount: Int,
    val offset: Int
) {
    val nextOffset: Int get() = offset + results.size
    val hasMore: Boolean get() = nextOffset < totalCount
}

internal class MusicBrainzCatalog(
    private val connectTimeoutMs: Int = 7_000,
    private val readTimeoutMs: Int = 7_000
) {
    fun search(
        rawQuery: String,
        type: MusicBrainzEntityType,
        offset: Int = 0
    ): MusicBrainzSearchPage {
        require(offset >= 0) { "Search offset cannot be negative." }
        val query = MusicBrainzQueryPolicy.normalize(rawQuery)
            ?: throw IllegalArgumentException("Enter at least 2 characters (maximum 120).")
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val root = fetchJson(
            "/${type.endpoint}?query=$encoded&fmt=json&limit=${MusicBrainzQueryPolicy.SEARCH_PAGE_SIZE}&offset=$offset"
        )
        val results = parseResults(root.optJSONArray(type.resultKey), type)
        return MusicBrainzSearchPage(
            results = results,
            totalCount = root.optInt("count", offset + results.size).coerceAtLeast(0),
            offset = root.optInt("offset", offset).coerceAtLeast(0)
        )
    }

    fun lookupRecording(id: String): MusicBrainzDetail {
        requireValidMbid(id)
        val root = fetchJson("/recording/$id?inc=artist-credits+isrcs+releases&fmt=json")
        val title = root.optString("title").ifBlank { "Untitled recording" }
        val artist = artistCredit(root.optJSONArray("artist-credit"))
        val disambiguation = root.optString("disambiguation").takeIf(String::isNotBlank)
        val duration = root.optLong("length", -1L).takeIf { it >= 0L }
        val isrcs = stringArray(root.optJSONArray("isrcs"))
        val releases = parseRecordingReleases(root.optJSONArray("releases"))
        return MusicBrainzDetail(
            id = id,
            type = MusicBrainzEntityType.RECORDING,
            title = title,
            subtitle = artist,
            detail = disambiguation,
            webUrl = "$WEB_BASE/recording/$id",
            releases = releases,
            durationMs = duration,
            isrcs = isrcs
        )
    }

    private fun parseRecordingReleases(array: JSONArray?): List<MusicBrainzRecordingRelease> {
        if (array == null) return emptyList()
        val releases = ArrayList<MusicBrainzRecordingRelease>()
        for (index in 0 until minOf(array.length(), MAX_LINKED_RELEASES)) {
            val release = array.optJSONObject(index) ?: continue
            val id = release.optString("id").takeIf(String::isNotBlank) ?: continue
            releases += MusicBrainzRecordingRelease(
                id = id,
                title = release.optString("title").ifBlank { "Untitled release" },
                date = release.optString("date").takeIf(String::isNotBlank),
                country = release.optString("country").takeIf(String::isNotBlank),
                status = release.optString("status").takeIf(String::isNotBlank),
                webUrl = "$WEB_BASE/release/$id"
            )
        }
        return releases
    }

    fun lookupArtist(id: String): MusicBrainzDetail {
        requireValidMbid(id)
        val root = fetchJson("/artist/$id?inc=release-groups&fmt=json")
        val albums = parseResults(root.optJSONArray("release-groups"), MusicBrainzEntityType.RELEASE_GROUP)
        val title = root.optString("name").ifBlank { "Unknown artist" }
        val country = root.optString("country").takeIf(String::isNotBlank)
        val kind = root.optString("type").takeIf(String::isNotBlank)
        val disambiguation = root.optString("disambiguation").takeIf(String::isNotBlank)
        return MusicBrainzDetail(
            id, MusicBrainzEntityType.ARTIST, title, disambiguation,
            listOfNotNull(kind, country).joinToString(" · ").ifBlank { null },
            "$WEB_BASE/artist/$id", albums = albums
        )
    }

    fun lookupReleaseGroup(id: String): MusicBrainzDetail {
        requireValidMbid(id)
        val group = fetchJson("/release-group/$id?inc=releases+artist-credits&fmt=json")
        val title = group.optString("title").ifBlank { "Untitled album" }
        val artist = artistCredit(group.optJSONArray("artist-credit"))
        val date = group.optString("first-release-date").takeIf(String::isNotBlank)
        val primaryType = group.optString("primary-type").takeIf(String::isNotBlank)
        val release = chooseRelease(group.optJSONArray("releases"))
        val tracks = release?.optString("id")?.takeIf(String::isNotBlank)
            ?.let(::lookupReleaseTracks).orEmpty()
        val country = release?.optString("country")?.takeIf(String::isNotBlank)
        return MusicBrainzDetail(
            id, MusicBrainzEntityType.RELEASE_GROUP, title, artist,
            listOfNotNull(primaryType, date, country).joinToString(" · ").ifBlank { null },
            "$WEB_BASE/release-group/$id", tracks = tracks
        )
    }

    private fun lookupReleaseTracks(releaseId: String): List<MusicBrainzTrack> {
        val release = fetchJson("/release/$releaseId?inc=recordings+artist-credits&fmt=json")
        val media = release.optJSONArray("media") ?: return emptyList()
        val tracks = ArrayList<MusicBrainzTrack>()
        for (mediumIndex in 0 until media.length()) {
            val medium = media.optJSONObject(mediumIndex) ?: continue
            val mediumNumber = medium.optInt("position", mediumIndex + 1)
            val mediumTracks = medium.optJSONArray("tracks") ?: continue
            for (trackIndex in 0 until mediumTracks.length()) {
                val track = mediumTracks.optJSONObject(trackIndex) ?: continue
                val recording = track.optJSONObject("recording")
                val title = track.optString("title").takeIf(String::isNotBlank)
                    ?: recording?.optString("title")?.takeIf(String::isNotBlank)
                    ?: "Untitled track"
                val position = track.optString("number").takeIf(String::isNotBlank)
                    ?: track.optInt("position", trackIndex + 1).toString()
                val duration = track.optLong("length", -1L).takeIf { it >= 0L }
                    ?: recording?.optLong("length", -1L)?.takeIf { it >= 0L }
                tracks += MusicBrainzTrack(
                    if (media.length() > 1) "$mediumNumber.$position" else position,
                    title,
                    artistCredit(recording?.optJSONArray("artist-credit")),
                    duration,
                    recording?.optString("id")?.takeIf(String::isNotBlank)
                )
            }
        }
        return tracks
    }

    private fun chooseRelease(releases: JSONArray?): JSONObject? {
        if (releases == null || releases.length() == 0) return null
        var first: JSONObject? = null
        for (i in 0 until releases.length()) {
            val release = releases.optJSONObject(i) ?: continue
            if (first == null) first = release
            if (release.optString("status").equals("Official", ignoreCase = true)) return release
        }
        return first
    }

    private fun requireValidMbid(id: String) {
        require(MBID_REGEX.matches(id)) { "Invalid MusicBrainz identifier." }
    }

    private fun fetchJson(pathAndQuery: String): JSONObject {
        awaitRateLimit()
        val connection = (URL(BASE_URL + pathAndQuery).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
            useCaches = true
        }
        try {
            val status = connection.responseCode
            if (status == 429 || status == HttpURLConnection.HTTP_UNAVAILABLE) {
                throw IllegalStateException("MusicBrainz is rate-limiting requests. Try again shortly.")
            }
            if (status !in 200..299) throw IllegalStateException("MusicBrainz returned HTTP $status.")
            return JSONObject(connection.inputStream.use(::readBounded))
        } finally {
            connection.disconnect()
        }
    }

    private fun awaitRateLimit() {
        val waitMs: Long
        synchronized(rateLock) {
            val now = System.currentTimeMillis()
            waitMs = MusicBrainzQueryPolicy.delayUntilAllowed(now, nextAllowedAtMs)
            nextAllowedAtMs = MusicBrainzQueryPolicy.nextAllowedAt(now, nextAllowedAtMs)
        }
        if (waitMs > 0L) Thread.sleep(waitMs)
    }

    private fun readBounded(input: java.io.InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_RESPONSE_BYTES) throw IllegalStateException("Catalog response was larger than expected.")
            output.write(buffer, 0, count)
        }
        return output.toString(StandardCharsets.UTF_8.name())
    }

    private fun parseResults(array: JSONArray?, type: MusicBrainzEntityType): List<MusicBrainzResult> {
        if (array == null) return emptyList()
        val items = ArrayList<MusicBrainzResult>(array.length())
        for (index in 0 until minOf(array.length(), RESULT_LIMIT)) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").takeIf(String::isNotBlank) ?: continue
            items += when (type) {
                MusicBrainzEntityType.RECORDING -> parseRecording(item, id)
                MusicBrainzEntityType.RELEASE_GROUP -> parseReleaseGroup(item, id)
                MusicBrainzEntityType.ARTIST -> parseArtist(item, id)
            }
        }
        return items
    }

    private fun parseRecording(item: JSONObject, id: String): MusicBrainzResult {
        val title = item.optString("title").ifBlank { "Untitled recording" }
        val artist = artistCredit(item.optJSONArray("artist-credit"))
        val release = item.optJSONArray("releases")?.optJSONObject(0)
        val album = release?.optString("title")?.takeIf(String::isNotBlank)
        val duration = item.optLong("length", -1L).takeIf { it >= 0L }?.let(::formatDuration)
        return MusicBrainzResult(
            id, MusicBrainzEntityType.RECORDING, title, artist,
            listOfNotNull(album, duration).joinToString(" · ").ifBlank { null },
            "$WEB_BASE/recording/$id"
        )
    }

    private fun parseReleaseGroup(item: JSONObject, id: String): MusicBrainzResult {
        val title = item.optString("title").ifBlank { "Untitled album" }
        val artist = artistCredit(item.optJSONArray("artist-credit"))
        val date = item.optString("first-release-date").takeIf(String::isNotBlank)
        val primary = item.optString("primary-type").takeIf(String::isNotBlank)
        val secondary = item.optJSONArray("secondary-types")
            ?.let(::stringArray)?.takeIf { it.isNotEmpty() }?.joinToString(", ")
        return MusicBrainzResult(
            id, MusicBrainzEntityType.RELEASE_GROUP, title, artist,
            listOfNotNull(primary, secondary, date).joinToString(" · ").ifBlank { null },
            "$WEB_BASE/release-group/$id"
        )
    }

    private fun parseArtist(item: JSONObject, id: String): MusicBrainzResult {
        val title = item.optString("name").ifBlank { "Unknown artist" }
        val disambiguation = item.optString("disambiguation").takeIf(String::isNotBlank)
        val country = item.optString("country").takeIf(String::isNotBlank)
        val kind = item.optString("type").takeIf(String::isNotBlank)
        val begin = item.optJSONObject("life-span")?.optString("begin")?.takeIf(String::isNotBlank)
        return MusicBrainzResult(
            id, MusicBrainzEntityType.ARTIST, title, disambiguation,
            listOfNotNull(kind, country, begin).joinToString(" · ").ifBlank { null },
            "$WEB_BASE/artist/$id"
        )
    }

    private fun artistCredit(credit: JSONArray?): String? {
        if (credit == null) return null
        val names = ArrayList<String>()
        for (index in 0 until credit.length()) {
            val part = credit.optJSONObject(index) ?: continue
            val name = part.optJSONObject("artist")?.optString("name")?.takeIf(String::isNotBlank)
                ?: part.optString("name").takeIf(String::isNotBlank)
            if (name != null) names += name
        }
        return names.joinToString(", ").ifBlank { null }
    }

    private fun stringArray(array: JSONArray): List<String> =
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }

    private fun formatDuration(durationMs: Long): String {
        val seconds = durationMs / 1_000L
        return String.format(Locale.US, "%d:%02d", seconds / 60L, seconds % 60L)
    }

    private companion object {
        const val BASE_URL = "https://musicbrainz.org/ws/2"
        const val WEB_BASE = "https://musicbrainz.org"
        const val RESULT_LIMIT = MusicBrainzQueryPolicy.SEARCH_PAGE_SIZE
        const val MAX_LINKED_RELEASES = 25
        const val MAX_RESPONSE_BYTES = 1024 * 1024
        val MBID_REGEX = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
        const val USER_AGENT = "SpotifyREA/0.1.0 (https://github.com/klowonlypro2009/Spotify-Rea)"
        val rateLock = Any()
        var nextAllowedAtMs = 0L
    }
}
