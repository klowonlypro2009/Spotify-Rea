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
