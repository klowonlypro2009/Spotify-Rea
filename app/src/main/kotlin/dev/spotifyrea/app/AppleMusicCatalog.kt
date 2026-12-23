package dev.spotifyrea.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Metadata-only adapter for Apple's public iTunes Search API.
 *
 * Artwork and preview URLs are deliberately not exposed: Apple's promotional-content terms
 * restrict those assets to promoting the corresponding Apple Store content alongside a store
 * badge. Search results here contain descriptive metadata and an Apple Store destination only.
 */
internal class AppleMusicCatalog(
    private val country: String = DEFAULT_COUNTRY,
    private val connectTimeoutMs: Int = 7_000,
    private val readTimeoutMs: Int = 7_000
) {
    init {
        require(country.matches(Regex("[a-z]{2}"))) { "Country must be a two-letter lowercase code." }
    }

    fun search(rawQuery: String, type: AppleMusicEntityType): AppleMusicSearchPage {
        val query = AppleMusicQueryPolicy.normalize(rawQuery)
            ?: throw IllegalArgumentException("Enter at least 2 characters (maximum 120).")
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url = URL(
            "$BASE_URL/search?term=$encoded&country=$country&media=music" +
                "&entity=${type.apiValue}&limit=${AppleMusicQueryPolicy.RESULT_LIMIT}"
        )
        val root = fetchJson(url)
        val results = parseResults(root.optJSONArray("results"), type)
        return AppleMusicSearchPage(
            results = results,
            totalCount = root.optInt("resultCount", results.size).coerceAtLeast(results.size)
        )
    }

    /** Returns the metadata-only track listing for an Apple album collection. */
    fun lookupAlbumTracks(albumId: Long): List<AppleMusicResult> {
        require(albumId > 0L) { "Album ID must be positive." }
        val url = URL(
            "$BASE_URL/lookup?id=$albumId&entity=song&country=$country&limit=$ALBUM_TRACK_LIMIT"
        )
        val root = fetchJson(url)
        return parseResults(
            root.optJSONArray("results"),
            AppleMusicEntityType.SONG,
            ALBUM_TRACK_LIMIT
        )
    }

    private fun fetchJson(url: URL): JSONObject {
        awaitRateLimit()
        val connection = (url.openConnection() as HttpURLConnection).apply {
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
                throw IllegalStateException("Apple's catalog is rate-limiting requests. Try again shortly.")
            }
            if (status !in 200..299) throw IllegalStateException("Apple's catalog returned HTTP $status.")
            return JSONObject(connection.inputStream.use(::readBounded))
        } finally {
            connection.disconnect()
        }
    }

    private fun awaitRateLimit() {
        val waitMs: Long
        synchronized(rateLock) {
            val now = System.currentTimeMillis()
            waitMs = AppleMusicQueryPolicy.delayUntilAllowed(now, nextAllowedAtMs)
            nextAllowedAtMs = AppleMusicQueryPolicy.nextAllowedAt(now, nextAllowedAtMs)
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
            if (total > MAX_RESPONSE_BYTES) {
                throw IllegalStateException("Apple catalog response was larger than expected.")
            }
            output.write(buffer, 0, count)
        }
        return output.toString(StandardCharsets.UTF_8.name())
    }

    private fun parseResults(
        array: JSONArray?,
        type: AppleMusicEntityType,
        resultLimit: Int = AppleMusicQueryPolicy.RESULT_LIMIT
    ): List<AppleMusicResult> {
        if (array == null) return emptyList()
        val results = ArrayList<AppleMusicResult>()
        for (index in 0 until minOf(array.length(), resultLimit)) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optLong(type.idField, -1L).takeIf { it > 0L } ?: continue
            val title = when (type) {
                AppleMusicEntityType.SONG -> item.optString("trackName")
                AppleMusicEntityType.ALBUM -> item.optString("collectionName")
                AppleMusicEntityType.ARTIST -> item.optString("artistName")
            }.takeIf(String::isNotBlank) ?: continue
            val artist = item.optString("artistName").takeIf(String::isNotBlank)
            val album = item.optString("collectionName").takeIf(String::isNotBlank)
            val duration = item.optLong("trackTimeMillis", -1L).takeIf { it >= 0L }
            val storeUrl = when (type) {
                AppleMusicEntityType.SONG -> item.optString("trackViewUrl")
                AppleMusicEntityType.ALBUM -> item.optString("collectionViewUrl")
                AppleMusicEntityType.ARTIST -> item.optString("artistViewUrl")
            }.takeIf(::isAppleStoreUrl) ?: continue
            results += AppleMusicResult(
                id = id,
                type = type,
                title = title,
                artist = artist,
                album = album,
                durationMs = duration,
                storeUrl = storeUrl
            )
        }
        return results
    }

    private fun isAppleStoreUrl(value: String): Boolean = runCatching {
        val parsed = URL(value)
        parsed.protocol == "https" && parsed.host.lowercase(Locale.US) in APPLE_STORE_HOSTS
    }.getOrDefault(false)

    private companion object {
        const val BASE_URL = "https://itunes.apple.com"
        const val DEFAULT_COUNTRY = "ph"
        const val MAX_RESPONSE_BYTES = 1024 * 1024
        const val ALBUM_TRACK_LIMIT = AppleMusicQueryPolicy.ALBUM_TRACK_LIMIT_FOR_TESTS
        const val USER_AGENT = "SpotifyREA/0.1.0 (https://github.com/klowonlypro2009/Spotify-Rea)"
        val APPLE_STORE_HOSTS = setOf("itunes.apple.com", "music.apple.com")
        val rateLock = Any()
        var nextAllowedAtMs = 0L
    }
}

internal enum class AppleMusicEntityType(val apiValue: String, val idField: String) {
    SONG("song", "trackId"),
    ALBUM("album", "collectionId"),
    ARTIST("musicArtist", "artistId")
}

internal data class AppleMusicResult(
    val id: Long,
    val type: AppleMusicEntityType,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val storeUrl: String
)

internal data class AppleMusicSearchPage(
    val results: List<AppleMusicResult>,
    val totalCount: Int
)

internal object AppleMusicQueryPolicy {
    const val MIN_QUERY_LENGTH = 2
    const val MAX_QUERY_LENGTH = 120
    const val RESULT_LIMIT = 25
    const val ALBUM_TRACK_LIMIT_FOR_TESTS = 100
    const val MIN_REQUEST_INTERVAL_MS = 3_100L

    fun normalize(query: String): String? {
        val value = query.trim().replace(Regex("\\s+"), " ")
        return value.takeIf { it.length in MIN_QUERY_LENGTH..MAX_QUERY_LENGTH }
    }

    fun delayUntilAllowed(nowMs: Long, nextAllowedAtMs: Long): Long =
        (nextAllowedAtMs - nowMs).coerceAtLeast(0L)

    fun nextAllowedAt(nowMs: Long, previousNextAllowedAtMs: Long): Long =
        maxOf(nowMs, previousNextAllowedAtMs) + MIN_REQUEST_INTERVAL_MS
}
