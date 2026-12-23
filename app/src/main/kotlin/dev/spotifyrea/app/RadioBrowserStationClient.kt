package dev.spotifyrea.app

import dev.spotifyrea.core.streaming.RadioBrowserStationPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets

internal data class RadioBrowserStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val codec: String?,
    val bitrateKbps: Int?,
    val country: String?,
    val language: String?,
    val tags: String?
)

internal class RadioBrowserStationClient(
    private val apiBase: URI = URI("https://de1.api.radio-browser.info"),
    private val connectTimeoutMs: Int = 7_000,
    private val readTimeoutMs: Int = 7_000
) {
    init {
        require(RadioBrowserStationPolicy.isAllowedApiBase(apiBase)) {
            "Radio Browser API must use an official HTTPS host."
        }
    }

    fun search(rawQuery: String): List<RadioBrowserStation> {
        val requestUri = RadioBrowserStationPolicy.buildSearchUri(
            apiBase, rawQuery, RadioBrowserStationPolicy.DEFAULT_LIMIT
        )
        val connection = (URL(requestUri.toString()).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
            useCaches = false
        }
        try {
            val status = connection.responseCode
            if (status == 429 || status == HttpURLConnection.HTTP_UNAVAILABLE) {
                throw IllegalStateException("Radio Browser is busy. Try again shortly.")
            }
            if (status !in 200..299) {
                throw IllegalStateException("Radio Browser returned HTTP $status.")
            }
            val payload = connection.inputStream.use(::readBounded)
            return parseStations(JSONArray(payload))
        } finally {
            connection.disconnect()
        }
    }

    internal fun parseStations(array: JSONArray): List<RadioBrowserStation> {
        val stations = LinkedHashMap<String, RadioBrowserStation>()
        for (index in 0 until minOf(array.length(), RadioBrowserStationPolicy.MAX_LIMIT)) {
            val item = array.optJSONObject(index) ?: continue
            // JSONObject.optString can stringify JSON null as the literal "null". Read only
            // actual, nonblank strings so malformed provider records cannot become fake stations.
            val id = item.nonBlankString("stationuuid") ?: continue
            val name = item.nonBlankString("name") ?: continue
            val stream = item.nonBlankString("url_resolved")
                ?: item.nonBlankString("url")
                ?: continue
            val streamUri = runCatching { URI(stream) }.getOrNull() ?: continue
            if (!RadioBrowserStationPolicy.isAllowedStreamUrl(streamUri)) continue
            val station = RadioBrowserStation(
                id = id,
                name = name.take(160),
                streamUrl = streamUri.toASCIIString(),
                codec = item.nonBlankString("codec")?.take(32),
                bitrateKbps = item.optInt("bitrate", 0).takeIf { it in 1..100_000 },
                country = item.nonBlankString("country")?.take(80),
                language = item.nonBlankString("language")?.take(80),
                tags = item.nonBlankString("tags")?.take(160)
            )
            stations.putIfAbsent(id, station)
        }
        return stations.values.toList()
    }

    private fun JSONObject.nonBlankString(name: String): String? =
        (opt(name) as? String)?.trim()?.takeIf(String::isNotEmpty)

    private fun readBounded(input: java.io.InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_RESPONSE_BYTES) {
                throw IllegalStateException("Radio Browser response was larger than expected.")
            }
            output.write(buffer, 0, count)
        }
        return output.toString(StandardCharsets.UTF_8.name())
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 1024 * 1024
        const val USER_AGENT = "SpotifyREA/0.1.0 (https://github.com/klowonlypro2009/Spotify-Rea)"
    }
}
