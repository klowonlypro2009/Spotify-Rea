package dev.spotifyrea.core.streaming

import java.net.URI

/**
 * Orders a configured set of authorized HTTPS streaming endpoints.
 *
 * The first endpoint is used until one succeeds. Thereafter, the most recently
 * successful endpoint is tried first, followed by the remaining endpoints in
 * their configured order. A failed request never changes the preferred endpoint.
 *
 * This class only selects endpoint order; callers own HTTP requests, timeouts,
 * response validation, cancellation, and retry limits.
 */
data class StreamingEndpoint(
    val id: String,
    val uri: URI
) {
    init {
        require(id.isNotBlank()) { "Endpoint id must not be blank" }
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            "Streaming endpoints must use an absolute HTTPS URI"
        }
    }
}

class StickyEndpointSelector(endpoints: List<StreamingEndpoint>) {
    private val configuredEndpoints = endpoints.toList()
    private var preferredEndpointId: String? = null

    init {
        require(configuredEndpoints.isNotEmpty()) { "At least one endpoint is required" }
        require(configuredEndpoints.map { it.id }.distinct().size == configuredEndpoints.size) {
            "Endpoint ids must be unique"
        }
    }

    @Synchronized
    fun orderedCandidates(): List<StreamingEndpoint> {
        val preferredIndex = configuredEndpoints.indexOfFirst {
            it.id == preferredEndpointId
        }
        if (preferredIndex <= 0) return configuredEndpoints.toList()

        return buildList(configuredEndpoints.size) {
            add(configuredEndpoints[preferredIndex])
            configuredEndpoints.forEachIndexed { index, endpoint ->
                if (index != preferredIndex) add(endpoint)
            }
        }
    }

    /** Call only after the endpoint has returned a response accepted by the caller. */
    @Synchronized
    fun recordSuccess(endpointId: String) {
        require(configuredEndpoints.any { it.id == endpointId }) {
            "Unknown endpoint id: $endpointId"
        }
        preferredEndpointId = endpointId
    }

    @Synchronized
    fun preferredEndpoint(): StreamingEndpoint? =
        configuredEndpoints.firstOrNull { it.id == preferredEndpointId }

    @Synchronized
    fun reset() {
        preferredEndpointId = null
    }
}
