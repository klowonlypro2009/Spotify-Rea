package dev.spotifyrea.app

import android.content.Context
import android.content.SharedPreferences
import java.util.Base64
import java.util.UUID

data class LocalLibraryTrack(
    val uri: String,
    val displayName: String
)

data class SavedPlaylist(
    val id: String,
    val name: String,
    val trackUris: List<String>
)

data class LocalLibrarySnapshot(
    val tracks: List<LocalLibraryTrack>,
    val playlists: List<SavedPlaylist>
)

/**
 * Small versioned persistence format backed by app-private preferences.
 * It stores document references, not copies of the user's audio files.
 */
internal object LocalLibraryCodec {

    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(snapshot: LocalLibrarySnapshot): String = buildList {
        add(VERSION)
        snapshot.tracks.forEach { track ->
            add(listOf("T", encodeField(track.uri), encodeField(track.displayName)).joinToString("\t"))
        }
        snapshot.playlists.forEach { playlist ->
            val encodedUris = playlist.trackUris.joinToString(",") { encodeField(it) }
                .ifEmpty { EMPTY_LIST }
            add(
                listOf(
                    "P",
                    encodeField(playlist.id),
                    encodeField(playlist.name),
                    encodedUris
                ).joinToString("\t")
            )
        }
    }.joinToString("\n")

    fun decode(encoded: String?): LocalLibrarySnapshot {
        if (encoded.isNullOrBlank()) return LocalLibrarySnapshot(emptyList(), emptyList())
        val lines = encoded.lineSequence().toList()
        if (lines.firstOrNull() != VERSION) {
            return LocalLibrarySnapshot(emptyList(), emptyList())
        }

        val tracks = linkedMapOf<String, LocalLibraryTrack>()
        val playlists = linkedMapOf<String, SavedPlaylist>()
        lines.drop(1).forEach { line ->
            val fields = line.split("\t")
            when (fields.firstOrNull()) {
                "T" -> if (fields.size == 3) {
                    val uri = decodeField(fields[1])
                    val name = decodeField(fields[2])
                    if (!uri.isNullOrBlank() && name != null) {
                        tracks[uri] = LocalLibraryTrack(uri, name)
                    }
                }
                "P" -> if (fields.size == 4) {
                    val id = decodeField(fields[1])
                    val name = decodeField(fields[2])
                    val uris = if (fields[3] == EMPTY_LIST) {
                        emptyList()
                    } else {
                        fields[3]
                            .split(',')
                            .mapNotNull(::decodeField)
                            .filter { it.isNotBlank() }
                            .distinct()
                    }
                    if (!id.isNullOrBlank() && !name.isNullOrBlank()) {
                        playlists[id] = SavedPlaylist(id, name, uris)
                    }
                }
            }
        }
        return LocalLibrarySnapshot(tracks.values.toList(), playlists.values.toList())
    }

    private fun encodeField(value: String): String =
        encoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun decodeField(value: String): String? = runCatching {
        String(decoder.decode(value), Charsets.UTF_8)
    }.getOrNull()

    private const val VERSION = "spotify-rea-library-v1"
    private const val EMPTY_LIST = "-"
}

internal object LocalLibraryFilter {

    fun filter(snapshot: LocalLibrarySnapshot, query: String): LocalLibrarySnapshot {
        val normalized = query.trim()
        if (normalized.isEmpty()) return snapshot

        val matchingTracks = snapshot.tracks.filter {
            it.displayName.contains(normalized, ignoreCase = true)
        }
        val matchingUris = matchingTracks.mapTo(mutableSetOf()) { it.uri }
        val matchingPlaylists = snapshot.playlists.filter { playlist ->
            playlist.name.contains(normalized, ignoreCase = true) ||
                playlist.trackUris.any { it in matchingUris }
        }
        return LocalLibrarySnapshot(
            tracks = matchingTracks,
            playlists = matchingPlaylists
        )
    }
}

internal object LocalLibraryEditor {

    fun removeTrack(
        snapshot: LocalLibrarySnapshot,
        playlistId: String,
        uri: String
    ): LocalLibrarySnapshot = snapshot.copy(
        playlists = snapshot.playlists.map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(trackUris = playlist.trackUris.filterNot { it == uri })
            } else playlist
        }
    )

    fun moveTrack(
        snapshot: LocalLibrarySnapshot,
        playlistId: String,
        fromIndex: Int,
        toIndex: Int
    ): LocalLibrarySnapshot {
        val target = snapshot.playlists.firstOrNull { it.id == playlistId } ?: return snapshot
        if (fromIndex !in target.trackUris.indices || toIndex !in target.trackUris.indices) {
            return snapshot
        }
        if (fromIndex == toIndex) return snapshot

        val reorderedUris = target.trackUris.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        return snapshot.copy(
            playlists = snapshot.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(trackUris = reorderedUris)
                else playlist
            }
        )
    }

    fun renamePlaylist(
        snapshot: LocalLibrarySnapshot,
        playlistId: String,
        newName: String
    ): LocalLibrarySnapshot {
        val normalizedName = newName.trim()
        if (normalizedName.isEmpty()) return snapshot
        return snapshot.copy(
            playlists = snapshot.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(name = normalizedName)
                else playlist
            }
        )
    }
}

internal class LocalLibraryStore(context: Context) {

    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun snapshot(): LocalLibrarySnapshot = LocalLibraryCodec.decode(
        preferences.getString(KEY_SNAPSHOT, null)
    )

    @Synchronized
    fun addTracks(tracks: List<LocalLibraryTrack>) {
        if (tracks.isEmpty()) return
        val current = snapshot()
        val merged = LinkedHashMap<String, LocalLibraryTrack>()
        current.tracks.forEach { merged[it.uri] = it }
        tracks.forEach { track ->
            if (track.uri.isNotBlank()) merged[track.uri] = track
        }
        persist(current.copy(tracks = merged.values.toList()))
    }

    @Synchronized
    fun createPlaylist(name: String): SavedPlaylist {
        val normalizedName = name.trim()
        require(normalizedName.isNotEmpty()) { "Playlist name must not be blank" }
        val playlist = SavedPlaylist(
            id = UUID.randomUUID().toString(),
            name = normalizedName,
            trackUris = emptyList()
        )
        val current = snapshot()
        persist(current.copy(playlists = current.playlists + playlist))
        return playlist
    }

    @Synchronized
    fun addTracksToPlaylist(playlistId: String, uris: List<String>): Boolean {
        if (uris.isEmpty()) return false
        val current = snapshot()
        var changed = false
        val updated = current.playlists.map { playlist ->
            if (playlist.id != playlistId) return@map playlist
            val merged = (playlist.trackUris + uris).filter { it.isNotBlank() }.distinct()
            if (merged != playlist.trackUris) changed = true
            playlist.copy(trackUris = merged)
        }
        if (updated.none { it.id == playlistId }) return false
        if (changed) persist(current.copy(playlists = updated))
        return true
    }

    @Synchronized
    fun removeTrackFromPlaylist(playlistId: String, uri: String): Boolean {
        val current = snapshot()
        if (current.playlists.none { it.id == playlistId && uri in it.trackUris }) return false
        persist(LocalLibraryEditor.removeTrack(current, playlistId, uri))
        return true
    }

    @Synchronized
    fun movePlaylistTrack(playlistId: String, fromIndex: Int, toIndex: Int): Boolean {
        val current = snapshot()
        val updated = LocalLibraryEditor.moveTrack(current, playlistId, fromIndex, toIndex)
        if (updated == current) return false
        persist(updated)
        return true
    }

    @Synchronized
    fun renamePlaylist(playlistId: String, name: String): Boolean {
        val normalized = name.trim()
        if (normalized.isEmpty()) return false
        val current = snapshot()
        if (current.playlists.none { it.id == playlistId }) return false
        val updated = LocalLibraryEditor.renamePlaylist(current, playlistId, normalized)
        if (updated == current) return true
        persist(updated)
        return true
    }

    @Synchronized
    fun deletePlaylist(playlistId: String) {
        val current = snapshot()
        val updated = current.playlists.filterNot { it.id == playlistId }
        if (updated.size != current.playlists.size) {
            persist(current.copy(playlists = updated))
        }
    }

    private fun persist(snapshot: LocalLibrarySnapshot) {
        preferences.edit()
            .putString(KEY_SNAPSHOT, LocalLibraryCodec.encode(snapshot))
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "spotify_rea_local_library"
        const val KEY_SNAPSHOT = "snapshot_v1"
    }
}
