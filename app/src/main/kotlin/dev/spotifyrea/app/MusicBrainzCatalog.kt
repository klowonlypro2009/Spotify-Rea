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

internal class MusicBrainzCatalog(
    private val connectTimeoutMs: Int = 7_000,
    private val readTimeoutMs: Int = 7_000
) {
    fun search(rawQuery: String, type: MusicBrainzEntityType): List<MusicBrainzResult> {
        val query = MusicBrainzQueryPolicy.normalize(rawQuery)
            ?: throw IllegalArgumentException("Enter at least 2 characters (maximum 120).")
        awaitRateLimit()
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val address = URL("$BASE_URL/${type.endpoint}?query=$encoded&fmt=json&limit=$RESULT_LIMIT")
        val connection = address.openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.useCaches = true
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_TOO_MANY_REQUESTS ||
                status == HttpURLConnection.HTTP_UNAVAILABLE
            ) throw IllegalStateException("MusicBrainz is rate-limiting requests. Try again shortly.")
            if (status !in 200..299) throw IllegalStateException("MusicBrainz returned HTTP $status.")
            val body = connection.inputStream.use(::readBounded)
            return parseResults(JSONObject(body).optJSONArray(type.resultKey), type)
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
        const val RESULT_LIMIT = 20
        const val MAX_RESPONSE_BYTES = 1024 * 1024
        const val USER_AGENT = "SpotifyREA/0.1.0 (https://github.com/klowonlypro2009/Spotify-Rea)"
        val rateLock = Any()
        var nextAllowedAtMs = 0L
    }
}
