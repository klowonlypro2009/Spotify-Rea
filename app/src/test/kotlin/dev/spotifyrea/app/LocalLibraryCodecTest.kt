package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibraryCodecTest {

    @Test
    fun roundTripPreservesTrackNamesAndPlaylistOrder() {
        val snapshot = LocalLibrarySnapshot(
            tracks = listOf(
                LocalLibraryTrack("content://audio/one", "Song | One\nLive"),
                LocalLibraryTrack("content://audio/two", "二つ目")
            ),
            playlists = listOf(
                SavedPlaylist(
                    id = "playlist-1",
                    name = "Road trip, night",
                    trackUris = listOf("content://audio/two", "content://audio/one")
                )
            )
        )

        assertEquals(snapshot, LocalLibraryCodec.decode(LocalLibraryCodec.encode(snapshot)))
    }

    @Test
    fun duplicateUrisInPlaylistAreRemovedWithoutChangingFirstSeenOrder() {
        val snapshot = LocalLibrarySnapshot(
            tracks = emptyList(),
            playlists = listOf(
                SavedPlaylist(
                    id = "p",
                    name = "Mix",
                    trackUris = listOf("uri-a", "uri-b", "uri-a")
                )
            )
        )

        val decoded = LocalLibraryCodec.decode(LocalLibraryCodec.encode(snapshot))

        assertEquals(listOf("uri-a", "uri-b"), decoded.playlists.single().trackUris)
    }

    @Test
    fun emptyPlaylistRoundTrips() {
        val snapshot = LocalLibrarySnapshot(
            tracks = emptyList(),
            playlists = listOf(SavedPlaylist("p", "Empty", emptyList()))
        )

        assertEquals(snapshot, LocalLibraryCodec.decode(LocalLibraryCodec.encode(snapshot)))
    }

    @Test
    fun unknownVersionReturnsEmptyLibrary() {
        val decoded = LocalLibraryCodec.decode("future-library-format\nT\tx\ty")

        assertTrue(decoded.tracks.isEmpty())
        assertTrue(decoded.playlists.isEmpty())
    }

    @Test
    fun searchMatchesTrackNamesAndPlaylistsContainingThoseTracks() {
        val snapshot = LocalLibrarySnapshot(
            tracks = listOf(
                LocalLibraryTrack("uri-a", "Midnight Drive.mp3"),
                LocalLibraryTrack("uri-b", "Morning Light.mp3"),
                LocalLibraryTrack("uri-c", "Quiet Rain.mp3")
            ),
            playlists = listOf(
                SavedPlaylist("p1", "Night Mix", listOf("uri-a", "uri-c")),
                SavedPlaylist("p2", "Morning", listOf("uri-b"))
            )
        )

        val filtered = LocalLibraryFilter.filter(snapshot, "midnight")

        assertEquals(listOf("uri-a"), filtered.tracks.map { it.uri })
        assertEquals(listOf("p1"), filtered.playlists.map { it.id })
    }

    @Test
    fun searchIsCaseInsensitiveAndBlankSearchReturnsAll() {
        val snapshot = LocalLibrarySnapshot(
            tracks = listOf(LocalLibraryTrack("uri-a", "SONG.mp3")),
            playlists = emptyList()
        )

        assertEquals(snapshot, LocalLibraryFilter.filter(snapshot, "  "))
        assertEquals(1, LocalLibraryFilter.filter(snapshot, "song").tracks.size)
    }

    @Test
    fun playlistTrackCanBeRemovedWithoutRemovingLibraryTrack() {
        val snapshot = LocalLibrarySnapshot(
            tracks = listOf(LocalLibraryTrack("uri-a", "Track A")),
            playlists = listOf(SavedPlaylist("p1", "Mix", listOf("uri-a")))
        )

        val updated = LocalLibraryEditor.removeTrack(snapshot, "p1", "uri-a")

        assertEquals(emptyList<String>(), updated.playlists.single().trackUris)
        assertEquals(snapshot.tracks, updated.tracks)
    }

    @Test
    fun playlistTrackCanBeMovedAndInvalidIndexesAreIgnored() {
        val snapshot = LocalLibrarySnapshot(
            tracks = emptyList(),
            playlists = listOf(SavedPlaylist("p1", "Mix", listOf("a", "b", "c")))
        )

        val moved = LocalLibraryEditor.moveTrack(snapshot, "p1", 0, 2)
        val unchanged = LocalLibraryEditor.moveTrack(snapshot, "p1", -1, 2)

        assertEquals(listOf("b", "c", "a"), moved.playlists.single().trackUris)
        assertEquals(snapshot, unchanged)
    }

    @Test
    fun playlistCanBeRenamedButBlankNameIsIgnored() {
        val snapshot = LocalLibrarySnapshot(
            tracks = emptyList(),
            playlists = listOf(SavedPlaylist("p1", "Old", emptyList()))
        )

        val renamed = LocalLibraryEditor.renamePlaylist(snapshot, "p1", "  New name ")
        val unchanged = LocalLibraryEditor.renamePlaylist(snapshot, "p1", "  ")

        assertEquals("New name", renamed.playlists.single().name)
        assertEquals(snapshot, unchanged)
    }

    @Test
    fun malformedRecordsAreSkippedWithoutLosingValidOnes() {
        val encoded = LocalLibraryCodec.encode(
            LocalLibrarySnapshot(
                tracks = listOf(LocalLibraryTrack("uri-a", "Track A")),
                playlists = emptyList()
            )
        ) + "\nT\t@@not-base64@@\tbroken"

        val decoded = LocalLibraryCodec.decode(encoded)

        assertEquals(listOf(LocalLibraryTrack("uri-a", "Track A")), decoded.tracks)
    }
}
