package dev.spotifyrea.app

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

data class LocalLibraryTrack(
    val uri: String, val displayName: String, val title: String? = null,
    val artist: String? = null, val album: String? = null,
    val artworkKey: String? = null, val metadataIndexed: Boolean = false
) {
    val displayTitle: String get() = title?.takeIf(String::isNotBlank) ?: displayName
}
data class SavedPlaylist(val id: String, val name: String, val trackUris: List<String>)
data class LocalLibrarySnapshot(val tracks: List<LocalLibraryTrack>, val playlists: List<SavedPlaylist>)
data class LibraryGroup(val name: String, val tracks: List<LocalLibraryTrack>)

internal const val LIKED_SONGS_PLAYLIST_ID = "spotify-rea-system-liked-songs"

internal object LocalLibraryCodec {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(snapshot: LocalLibrarySnapshot): String = buildList {
        add(VERSION_2)
        snapshot.tracks.forEach { track ->
            add(listOf("T", encodeField(track.uri), encodeField(track.displayName),
                encodeField(track.title.orEmpty()), encodeField(track.artist.orEmpty()),
                encodeField(track.album.orEmpty()), encodeField(track.artworkKey.orEmpty()),
                if (track.metadataIndexed) "1" else "0").joinToString("\t"))
        }
        snapshot.playlists.forEach { playlist ->
            val uris = playlist.trackUris.joinToString(",") { encodeField(it) }.ifEmpty { EMPTY_LIST }
            add(listOf("P", encodeField(playlist.id), encodeField(playlist.name), uris).joinToString("\t"))
        }
    }.joinToString("\n")

    fun decode(encoded: String?): LocalLibrarySnapshot {
        if (encoded.isNullOrBlank()) return LocalLibrarySnapshot(emptyList(), emptyList())
        val lines = encoded.lineSequence().toList()
        val version = lines.firstOrNull()
        if (version != VERSION_1 && version != VERSION_2) return LocalLibrarySnapshot(emptyList(), emptyList())
        val tracks = linkedMapOf<String, LocalLibraryTrack>()
        val playlists = linkedMapOf<String, SavedPlaylist>()
        lines.drop(1).forEach { line ->
            val fields = line.split("\t")
            when (fields.firstOrNull()) {
                "T" -> {
                    val track = when {
                        version == VERSION_1 && fields.size == 3 -> {
                            val uri = decodeField(fields[1])
                            val name = decodeField(fields[2])
                            if (!uri.isNullOrBlank() && name != null) LocalLibraryTrack(uri, name) else null
                        }
                        version == VERSION_2 && fields.size == 8 -> {
                            val uri = decodeField(fields[1])
                            val name = decodeField(fields[2])
                            if (uri.isNullOrBlank() || name == null) null else LocalLibraryTrack(
                                uri = uri, displayName = name,
                                title = decodeField(fields[3])?.takeIf(String::isNotEmpty),
                                artist = decodeField(fields[4])?.takeIf(String::isNotEmpty),
                                album = decodeField(fields[5])?.takeIf(String::isNotEmpty),
                                artworkKey = decodeField(fields[6])?.takeIf(String::isNotEmpty),
                                metadataIndexed = fields[7] == "1"
                            )
                        }
                        else -> null
                    }
                    if (track != null) tracks[track.uri] = track
                }
                "P" -> if (fields.size == 4) {
                    val id = decodeField(fields[1])
                    val name = decodeField(fields[2])
                    val uris = if (fields[3] == EMPTY_LIST) emptyList() else fields[3]
                        .split(',').mapNotNull(::decodeField).filter(String::isNotBlank).distinct()
                    if (!id.isNullOrBlank() && !name.isNullOrBlank()) playlists[id] = SavedPlaylist(id, name, uris)
                }
            }
        }
        return LocalLibrarySnapshot(tracks.values.toList(), playlists.values.toList())
    }

    private fun encodeField(value: String) = encoder.encodeToString(value.toByteArray(Charsets.UTF_8))
    private fun decodeField(value: String): String? = runCatching { String(decoder.decode(value), Charsets.UTF_8) }.getOrNull()
    private const val VERSION_1 = "spotify-rea-library-v1"
    private const val VERSION_2 = "spotify-rea-library-v2"
    private const val EMPTY_LIST = "-"
}

internal object LocalLibraryFilter {
    fun filter(snapshot: LocalLibrarySnapshot, query: String, artist: String? = null, album: String? = null): LocalLibrarySnapshot {
        val normalized = query.trim()
        val matches = snapshot.tracks.filter { track ->
            val textMatch = normalized.isEmpty() ||
                listOfNotNull(track.displayName, track.title, track.artist, track.album)
                    .any { it.contains(normalized, ignoreCase = true) }
            textMatch && (artist == null || track.artist.equals(artist, ignoreCase = true)) &&
                (album == null || track.album.equals(album, ignoreCase = true))
        }
        val uris = matches.mapTo(mutableSetOf()) { it.uri }
        val playlists = if (normalized.isEmpty() && artist == null && album == null) snapshot.playlists else
            snapshot.playlists.filter { playlist ->
                (normalized.isNotEmpty() && playlist.name.contains(normalized, ignoreCase = true)) ||
                    playlist.trackUris.any { it in uris }
            }
        return LocalLibrarySnapshot(matches, playlists)
    }

    fun groupByArtist(tracks: List<LocalLibraryTrack>) = group(tracks) { it.artist }
    fun groupByAlbum(tracks: List<LocalLibraryTrack>) = group(tracks) { it.album }
    private fun group(tracks: List<LocalLibraryTrack>, key: (LocalLibraryTrack) -> String?): List<LibraryGroup> =
        tracks.mapNotNull { track -> key(track)?.trim()?.takeIf(String::isNotEmpty)?.let { it to track } }
            .groupBy({ it.first }, { it.second }).map { (name, entries) -> LibraryGroup(name, entries) }
            .sortedBy { it.name.lowercase() }
}

internal object LocalLibraryEditor {
    fun removeTrack(snapshot: LocalLibrarySnapshot, playlistId: String, uri: String) =
        snapshot.copy(playlists = snapshot.playlists.map { p ->
            if (p.id == playlistId) p.copy(trackUris = p.trackUris.filterNot { it == uri }) else p
        })
    fun moveTrack(snapshot: LocalLibrarySnapshot, playlistId: String, fromIndex: Int, toIndex: Int): LocalLibrarySnapshot {
        val target = snapshot.playlists.firstOrNull { it.id == playlistId } ?: return snapshot
        if (fromIndex !in target.trackUris.indices || toIndex !in target.trackUris.indices || fromIndex == toIndex) return snapshot
        val moved = target.trackUris.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        return snapshot.copy(playlists = snapshot.playlists.map { if (it.id == playlistId) it.copy(trackUris = moved) else it })
    }
    fun renamePlaylist(snapshot: LocalLibrarySnapshot, playlistId: String, newName: String): LocalLibrarySnapshot {
        val normalized = newName.trim()
        if (normalized.isEmpty()) return snapshot
        return snapshot.copy(playlists = snapshot.playlists.map { if (it.id == playlistId) it.copy(name = normalized) else it })
    }
}

internal class LocalLibraryStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences: SharedPreferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val artworkDirectory = File(appContext.filesDir, ARTWORK_DIRECTORY)

    @Synchronized fun snapshot() = LocalLibraryCodec.decode(preferences.getString(KEY_SNAPSHOT, null))

    @Synchronized fun ensureLikedSongsPlaylist(): SavedPlaylist {
        val current = snapshot()
        current.playlists.firstOrNull { it.id == LIKED_SONGS_PLAYLIST_ID }?.let { return it }
        val playlist = SavedPlaylist(LIKED_SONGS_PLAYLIST_ID, "Liked Songs", emptyList())
        persist(current.copy(playlists = current.playlists + playlist))
        return playlist
    }

    @Synchronized fun likedTrackUris(): Set<String> =
        snapshot().playlists.firstOrNull { it.id == LIKED_SONGS_PLAYLIST_ID }
            ?.trackUris?.toSet().orEmpty()

    @Synchronized fun toggleLikedTrack(uri: String): Boolean {
        if (uri.isBlank()) return false
        val current = snapshot()
        val liked = current.playlists.firstOrNull { it.id == LIKED_SONGS_PLAYLIST_ID }
            ?: SavedPlaylist(LIKED_SONGS_PLAYLIST_ID, "Liked Songs", emptyList())
        val isLiked = uri in liked.trackUris
        val updatedLiked = liked.copy(
            trackUris = if (isLiked) liked.trackUris.filterNot { it == uri } else liked.trackUris + uri
        )
        val playlists = if (current.playlists.any { it.id == LIKED_SONGS_PLAYLIST_ID }) {
            current.playlists.map { if (it.id == LIKED_SONGS_PLAYLIST_ID) updatedLiked else it }
        } else current.playlists + updatedLiked
        persist(current.copy(playlists = playlists))
        return !isLiked
    }
    @Synchronized fun addTracks(tracks: List<LocalLibraryTrack>) {
        if (tracks.isEmpty()) return
        val current = snapshot()
        val merged = LinkedHashMap<String, LocalLibraryTrack>()
        current.tracks.forEach { merged[it.uri] = it }
        tracks.forEach { incoming ->
            if (incoming.uri.isNotBlank()) {
                val old = merged[incoming.uri]
                merged[incoming.uri] = incoming.copy(
                    title = incoming.title ?: old?.title, artist = incoming.artist ?: old?.artist,
                    album = incoming.album ?: old?.album, artworkKey = incoming.artworkKey ?: old?.artworkKey,
                    metadataIndexed = incoming.metadataIndexed || old?.metadataIndexed == true
                )
            }
        }
        persist(current.copy(tracks = merged.values.toList()))
    }

    @Synchronized fun updateTrackMetadata(uri: String, title: String, artist: String?, album: String?, artworkKey: String?): Boolean {
        val current = snapshot()
        if (current.tracks.none { it.uri == uri }) return false
        persist(current.copy(tracks = current.tracks.map { track ->
            if (track.uri == uri) track.copy(title = title.takeIf(String::isNotBlank),
                artist = artist?.takeIf(String::isNotBlank), album = album?.takeIf(String::isNotBlank),
                artworkKey = artworkKey, metadataIndexed = true) else track
        }))
        return true
    }

    fun saveArtwork(uri: String, bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > MAX_CACHED_ARTWORK_BYTES) return null
        return runCatching {
            if (!artworkDirectory.exists() && !artworkDirectory.mkdirs()) return null
            val key = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte) } + ".jpg"
            val target = File(artworkDirectory, key)
            val temporary = File(artworkDirectory, key + ".tmp")
            FileOutputStream(temporary).use { out -> out.write(bytes); out.flush(); out.fd.sync() }
            if (!temporary.renameTo(target)) { temporary.delete(); return null }
            key
        }.getOrNull()
    }

    fun artworkFile(key: String?): File? {
        if (key.isNullOrBlank() || !key.matches(ARTWORK_KEY_PATTERN)) return null
        return File(artworkDirectory, key).takeIf { it.isFile }
    }

    @Synchronized fun createPlaylist(name: String): SavedPlaylist {
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "Playlist name must not be blank" }
        val playlist = SavedPlaylist(UUID.randomUUID().toString(), normalized, emptyList())
        val current = snapshot()
        persist(current.copy(playlists = current.playlists + playlist))
        return playlist
    }
    @Synchronized fun addTracksToPlaylist(playlistId: String, uris: List<String>): Boolean {
        if (uris.isEmpty()) return false
        val current = snapshot()
        var changed = false
        val updated = current.playlists.map { p ->
            if (p.id != playlistId) return@map p
            val merged = (p.trackUris + uris).filter(String::isNotBlank).distinct()
            if (merged != p.trackUris) changed = true
            p.copy(trackUris = merged)
        }
        if (updated.none { it.id == playlistId }) return false
        if (changed) persist(current.copy(playlists = updated))
        return true
    }
    @Synchronized fun removeTrackFromPlaylist(playlistId: String, uri: String): Boolean {
        val current = snapshot()
        if (current.playlists.none { it.id == playlistId && uri in it.trackUris }) return false
        persist(LocalLibraryEditor.removeTrack(current, playlistId, uri)); return true
    }
    @Synchronized fun movePlaylistTrack(playlistId: String, fromIndex: Int, toIndex: Int): Boolean {
        val current = snapshot(); val updated = LocalLibraryEditor.moveTrack(current, playlistId, fromIndex, toIndex)
        if (updated == current) return false
        persist(updated); return true
    }
    @Synchronized fun renamePlaylist(playlistId: String, name: String): Boolean {
        val normalized = name.trim()
        if (normalized.isEmpty()) return false
        val current = snapshot()
        if (current.playlists.none { it.id == playlistId }) return false
        val updated = LocalLibraryEditor.renamePlaylist(current, playlistId, normalized)
        if (updated == current) return true
        persist(updated); return true
    }
    @Synchronized fun deletePlaylist(playlistId: String) {
        val current = snapshot(); val updated = current.playlists.filterNot { it.id == playlistId }
        if (updated.size != current.playlists.size) persist(current.copy(playlists = updated))
    }
    @Synchronized private fun persist(snapshot: LocalLibrarySnapshot) {
        preferences.edit().putString(KEY_SNAPSHOT, LocalLibraryCodec.encode(snapshot)).apply()
    }
    private companion object {
        const val PREFERENCES_NAME = "spotify_rea_local_library"
        const val KEY_SNAPSHOT = "snapshot_v1"
        const val ARTWORK_DIRECTORY = "library-artwork"
        const val MAX_CACHED_ARTWORK_BYTES = 512 * 1024
        val ARTWORK_KEY_PATTERN = Regex("[a-f0-9]{64}\\.jpg")
    }
}

internal data class PlaybackSnapshot(
    val queueUris: List<String>, val currentIndex: Int, val positionMs: Long,
    val shuffleEnabled: Boolean, val repeatMode: Int, val wasPlaying: Boolean,
    val shuffleOrder: List<Int>? = null
)

internal object PlaybackSnapshotCodec {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(s: PlaybackSnapshot): String {
        val validOrder = s.shuffleOrder?.takeIf {
            s.shuffleEnabled && isValidShuffleOrder(s.queueUris.size, it)
        }
        return listOf(
            VERSION, s.currentIndex.coerceIn(0, s.queueUris.lastIndex.coerceAtLeast(0)).toString(),
            s.positionMs.coerceAtLeast(0L).toString(), if (s.shuffleEnabled) "1" else "0",
            s.repeatMode.coerceIn(0, 2).toString(), if (s.wasPlaying) "1" else "0",
            s.queueUris.joinToString(",") { encoder.encodeToString(it.toByteArray(Charsets.UTF_8)) },
            validOrder?.joinToString(",") ?: NO_SHUFFLE_ORDER
        ).joinToString("\n")
    }

    fun decode(encoded: String?): PlaybackSnapshot? {
        if (encoded.isNullOrBlank()) return null
        val fields = encoded.split("\n")
        val isLegacy = fields.size == 7 && fields[0] == LEGACY_VERSION
        val isCurrent = fields.size == 8 && fields[0] == VERSION
        if (!isLegacy && !isCurrent) return null

        // Treat malformed persisted state as invalid rather than silently changing
        // queue contents or playback modes during a restore.
        val shuffleEnabled = when (fields[3]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val repeat = fields[4].toIntOrNull()?.takeIf { it in 0..2 } ?: return null
        val wasPlaying = when (fields[5]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val index = fields[1].toIntOrNull() ?: return null
        val position = fields[2].toLongOrNull()?.takeIf { it >= 0L } ?: return null
        val encodedUris = fields[6].split(',')
        if (encodedUris.isEmpty() || encodedUris.any(String::isBlank)) return null
        val uris = encodedUris.map { value ->
            runCatching { String(decoder.decode(value), Charsets.UTF_8) }.getOrNull()
                ?.takeIf(String::isNotBlank) ?: return null
        }
        val shuffleOrder = if (isCurrent && fields[7] != NO_SHUFFLE_ORDER) {
            val order = fields[7].split(',').map { it.toIntOrNull() ?: return null }
            if (!isValidShuffleOrder(uris.size, order)) return null
            order
        } else null
        return PlaybackSnapshot(
            uris, index.coerceIn(0, uris.lastIndex), position,
            shuffleEnabled, repeat, wasPlaying, shuffleOrder
        )
    }

    private fun isValidShuffleOrder(itemCount: Int, order: List<Int>): Boolean =
        itemCount == order.size && order.toSet().size == order.size &&
            order.all { it in 0 until itemCount }

    private const val LEGACY_VERSION = "spotify-rea-playback-v1"
    private const val VERSION = "spotify-rea-playback-v2"
    private const val NO_SHUFFLE_ORDER = "-"
}
internal class PlaybackSnapshotStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun snapshot() = PlaybackSnapshotCodec.decode(preferences.getString(KEY, null))
    fun save(snapshot: PlaybackSnapshot) { preferences.edit().putString(KEY, PlaybackSnapshotCodec.encode(snapshot)).apply() }
    fun clear() { preferences.edit().remove(KEY).apply() }
    private companion object { const val PREFS = "spotify_rea_playback"; const val KEY = "snapshot_v1" }
}
internal object LocalMediaItemFactory {
    fun create(uri: Uri, track: LocalLibraryTrack?): MediaItem {
        val fallback = track?.displayName ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Selected audio"
        val metadata = MediaMetadata.Builder().setTitle(track?.title?.takeIf(String::isNotBlank) ?: fallback).apply {
            track?.artist?.takeIf(String::isNotBlank)?.let(::setArtist)
            track?.album?.takeIf(String::isNotBlank)?.let(::setAlbumTitle)
        }.build()
        return MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).setMediaMetadata(metadata).build()
    }
}
