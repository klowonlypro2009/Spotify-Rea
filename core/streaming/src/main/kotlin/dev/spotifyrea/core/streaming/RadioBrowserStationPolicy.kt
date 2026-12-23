package dev.spotifyrea.core.streaming

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Validates Radio Browser search inputs and provider-controlled stream URLs.
 *
 * This is a policy layer only: callers still own HTTP execution, response
 * parsing, redirects, timeouts, cancellation, and user-facing playback state.
 */
object RadioBrowserStationPolicy {
    const val DEFAULT_LIMIT = 25
    const val MAX_LIMIT = 50
    const val MIN_QUERY_LENGTH = 2
    const val MAX_QUERY_LENGTH = 80

    private const val API_HOST_SUFFIX = ".api.radio-browser.info"
    private const val API_HOST = "api.radio-browser.info"

    fun normalizeQuery(raw: String): String {
        val normalized = raw.trim().replace(Regex("\\s+"), " ")
        require(normalized.length in MIN_QUERY_LENGTH..MAX_QUERY_LENGTH) {
            "Station search must contain 2 to 80 characters"
        }
        return normalized
    }

    fun buildSearchUri(apiBase: URI, rawQuery: String, limit: Int = DEFAULT_LIMIT): URI {
        require(isAllowedApiBase(apiBase)) { "Radio Browser API base must use an official HTTPS host" }
        require(limit in 1..MAX_LIMIT) { "Station result limit must be between 1 and 50" }

        val query = URLEncoder.encode(normalizeQuery(rawQuery), StandardCharsets.UTF_8.name())
        val separator = if (apiBase.toString().endsWith("/")) "" else "/"
        val base = apiBase.toString().removeSuffix("/")
        return URI.create(
            "$base/json/stations/search?name=$query&limit=$limit&hidebroken=true&order=clickcount&reverse=true"
        )
    }

    fun isAllowedApiBase(uri: URI): Boolean {
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            (host == API_HOST || host.endsWith(API_HOST_SUFFIX)) &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            uri.query == null &&
            uri.fragment == null
    }

    /**
     * Radio Browser results are untrusted. Only accept absolute HTTPS stream
     * URLs without embedded credentials, non-standard ports, or fragments.
     */
    fun isAllowedStreamUrl(uri: URI): Boolean =
        uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            uri.fragment == null
}
