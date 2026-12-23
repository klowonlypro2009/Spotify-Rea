package dev.spotifyrea.app

import android.content.Context
import android.content.SharedPreferences
import dev.spotifyrea.core.streaming.RadioBrowserStationPolicy
import java.net.URI
import java.util.Base64

/**
 * Private, bounded persistence for Radio Browser stations.
 *
 * Favorites are user-managed; recent stations are maintained in most-recent-first
 * order. This data never enters the local-file library or playback queue snapshot.
 */
internal class RadioBrowserStationStore(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun favoriteStations(): List<RadioBrowserStation> =
        RadioBrowserStationCodec.decode(preferences.getString(KEY_FAVORITES, null), MAX_FAVORITES)

    @Synchronized
    fun recentStations(): List<RadioBrowserStation> =
        RadioBrowserStationCodec.decode(preferences.getString(KEY_RECENTS, null), MAX_RECENTS)

    @Synchronized
    fun isFavorite(stationId: String): Boolean =
        favoriteStations().any { it.id == stationId }

    /** Returns true when the station was added, false when it was removed. */
    @Synchronized
    fun toggleFavorite(station: RadioBrowserStation): Boolean {
        val current = favoriteStations()
        val alreadySaved = current.any { it.id == station.id }
        val updated = if (alreadySaved) current.filterNot { it.id == station.id }
        else listOf(station) + current
        preferences.edit()
            .putString(KEY_FAVORITES, RadioBrowserStationCodec.encode(updated.take(MAX_FAVORITES)))
            .apply()
        return !alreadySaved
    }

    @Synchronized
    fun recordRecent(station: RadioBrowserStation) {
        val updated = (listOf(station) + recentStations().filterNot { it.id == station.id })
            .take(MAX_RECENTS)
        preferences.edit()
            .putString(KEY_RECENTS, RadioBrowserStationCodec.encode(updated))
            .apply()
    }

    @Synchronized
    fun radioQueueStations(): List<RadioBrowserStation> =
        RadioBrowserStationCodec.decode(preferences.getString(KEY_QUEUE, null), MAX_QUEUE)

    /** Returns false when the station is already queued or the bounded queue is full. */
    @Synchronized
    fun addToRadioQueue(station: RadioBrowserStation): Boolean {
        val current = radioQueueStations()
        if (current.any { it.id == station.id } || current.size >= MAX_QUEUE) return false
        preferences.edit()
            .putString(KEY_QUEUE, RadioBrowserStationCodec.encode(current + station))
            .apply()
        return true
    }

    @Synchronized
    fun removeFromRadioQueue(stationId: String): Boolean {
        val current = radioQueueStations()
        val updated = current.filterNot { it.id == stationId }
        if (updated.size == current.size) return false
        preferences.edit()
            .putString(KEY_QUEUE, RadioBrowserStationCodec.encode(updated))
            .apply()
        return true
    }

    /** Moves an existing station to a valid destination index. */
    @Synchronized
    fun moveRadioQueueStation(fromIndex: Int, toIndex: Int): Boolean {
        val current = radioQueueStations()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
            return false
        }
        val updated = current.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        preferences.edit()
            .putString(KEY_QUEUE, RadioBrowserStationCodec.encode(updated))
            .apply()
        return true
    }

    @Synchronized
    fun clearRadioQueue() {
        preferences.edit().remove(KEY_QUEUE).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "spotify_rea_radio_browser"
        const val KEY_FAVORITES = "favorites_v1"
        const val KEY_RECENTS = "recent_v1"
        const val KEY_QUEUE = "radio_queue_v1"
        const val MAX_FAVORITES = 500
        const val MAX_RECENTS = 25
        const val MAX_QUEUE = 50
    }
}

internal object RadioBrowserStationCodec {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(stations: List<RadioBrowserStation>): String = buildList {
        add(VERSION)
        stations.asSequence()
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.id }
            .take(MAX_FAVORITES)
            .forEach { station ->
                add(
                    listOf(
                        station.id,
                        station.name,
                        station.streamUrl,
                        station.codec.orEmpty(),
                        station.bitrateKbps?.toString().orEmpty(),
                        station.country.orEmpty(),
                        station.language.orEmpty(),
                        station.tags.orEmpty()
                    ).joinToString("\t", transform = ::encodeField)
                )
            }
    }.joinToString("\n")

    fun decode(encoded: String?, maxEntries: Int): List<RadioBrowserStation> {
        if (encoded.isNullOrBlank() || encoded.length > MAX_ENCODED_BYTES ||
            maxEntries !in 1..MAX_FAVORITES
        ) return emptyList()
        val lines = encoded.lineSequence().take(MAX_FAVORITES + 2).toList()
        if (lines.firstOrNull() != VERSION) return emptyList()
        val stations = LinkedHashMap<String, RadioBrowserStation>()
        lines.drop(1).take(maxEntries).forEach { line ->
            val fields = line.split('\t')
            if (fields.size != FIELD_COUNT) return@forEach
            val values = fields.mapNotNull(::decodeField)
            if (values.size != FIELD_COUNT) return@forEach
            val id = values[0].trim().take(128)
            val name = values[1].trim().take(160)
            val stream = values[2].trim().take(2048)
            if (id.isBlank() || name.isBlank() || stream.isBlank()) return@forEach
            val uri = runCatching { URI(stream) }.getOrNull() ?: return@forEach
            if (!RadioBrowserStationPolicy.isAllowedStreamUrl(uri)) return@forEach
            val bitrate = values[4].toIntOrNull()?.takeIf { it in 1..100_000 }
            val station = RadioBrowserStation(
                id = id,
                name = name,
                streamUrl = uri.toASCIIString(),
                codec = values[3].trim().take(32).takeIf(String::isNotEmpty),
                bitrateKbps = bitrate,
                country = values[5].trim().take(80).takeIf(String::isNotEmpty),
                language = values[6].trim().take(80).takeIf(String::isNotEmpty),
                tags = values[7].trim().take(160).takeIf(String::isNotEmpty)
            )
            stations.putIfAbsent(id, station)
        }
        return stations.values.toList()
    }

    private fun encodeField(value: String): String =
        encoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun decodeField(value: String): String? =
        runCatching { String(decoder.decode(value), Charsets.UTF_8) }.getOrNull()

    private const val VERSION = "spotify-rea-radio-stations-v1"
    private const val FIELD_COUNT = 8
    private const val MAX_FAVORITES = 500
    private const val MAX_ENCODED_BYTES = 2 * 1024 * 1024
}
