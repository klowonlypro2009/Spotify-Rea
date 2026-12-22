package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSearchFilterPolicyTest {

    private val matchingResults = LocalLibrarySnapshot(
        tracks = listOf(
            LocalLibraryTrack("uri-a", "Midnight Drive.mp3"),
            LocalLibraryTrack("uri-b", "Midnight Rain.mp3")
        ),
        playlists = listOf(
            SavedPlaylist("p1", "Night Mix", listOf("uri-a", "uri-b")),
            SavedPlaylist("p2", "Midnight Favorites", listOf("uri-a"))
        )
    )

    @Test
    fun allKeepsMatchingSongsAndPlaylistsInOriginalOrder() {
        assertEquals(
            matchingResults,
            LocalSearchFilterPolicy.apply(matchingResults, LocalSearchFilter.ALL)
        )
    }

    @Test
    fun songsFilterRemovesPlaylistsWithoutChangingTrackOrder() {
        val filtered = LocalSearchFilterPolicy.apply(matchingResults, LocalSearchFilter.SONGS)

        assertEquals(listOf("uri-a", "uri-b"), filtered.tracks.map { it.uri })
        assertEquals(emptyList<SavedPlaylist>(), filtered.playlists)
    }

    @Test
    fun playlistsFilterRemovesSongsWithoutChangingPlaylistOrder() {
        val filtered = LocalSearchFilterPolicy.apply(matchingResults, LocalSearchFilter.PLAYLISTS)

        assertEquals(emptyList<LocalLibraryTrack>(), filtered.tracks)
        assertEquals(listOf("p1", "p2"), filtered.playlists.map { it.id })
    }

    @Test
    fun filtersPreserveEmptyResultSets() {
        val empty = LocalLibrarySnapshot(emptyList(), emptyList())

        LocalSearchFilter.entries.forEach { filter ->
            assertEquals(empty, LocalSearchFilterPolicy.apply(empty, filter))
        }
    }

    @Test
    fun filteringDoesNotMutateTheOriginalSearchResults() {
        val originalTracks = matchingResults.tracks
        val originalPlaylists = matchingResults.playlists

        LocalSearchFilterPolicy.apply(matchingResults, LocalSearchFilter.SONGS)
        LocalSearchFilterPolicy.apply(matchingResults, LocalSearchFilter.PLAYLISTS)

        assertEquals(originalTracks, matchingResults.tracks)
        assertEquals(originalPlaylists, matchingResults.playlists)
    }
}
