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
    fun versionTwoRoundTripPreservesMetadataAndArtworkKey() {
        val snapshot = LocalLibrarySnapshot(
            listOf(LocalLibraryTrack(
                "content://audio/one", "renamed.mp3", "Song title", "Artist name",
                "Album name", "a".repeat(64) + ".jpg", true
            )), emptyList()
        )
        assertEquals(snapshot, LocalLibraryCodec.decode(LocalLibraryCodec.encode(snapshot)))
    }

    @Test
    fun legacyVersionOneRecordsRemainReadable() {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        val legacy = "spotify-rea-library-v1\nT\t" +
            encoder.encodeToString("content://audio/old".toByteArray()) + "\t" +
            encoder.encodeToString("Old track.mp3".toByteArray())
        val track = LocalLibraryCodec.decode(legacy).tracks.single()
        assertEquals(LocalLibraryTrack("content://audio/old", "Old track.mp3"), track)
        assertEquals(false, track.metadataIndexed)
    }

    @Test
    fun searchMatchesEmbeddedArtistAndAlbum() {
        val snapshot = LocalLibrarySnapshot(listOf(
            LocalLibraryTrack("a", "one.mp3", "First Song", "Artist A", "Album X"),
            LocalLibraryTrack("b", "two.mp3", "Second Song", "Artist B", "Album Y")
        ), emptyList())
        assertEquals(listOf("a"), LocalLibraryFilter.filter(snapshot, "artist a").tracks.map { it.uri })
        assertEquals(listOf("b"), LocalLibraryFilter.filter(snapshot, "album y").tracks.map { it.uri })
    }

    @Test
    fun artistAndAlbumGroupsAreSorted() {
        val tracks = listOf(
            LocalLibraryTrack("a", "one.mp3", artist = "Zulu", album = "B"),
            LocalLibraryTrack("b", "two.mp3", artist = "Alpha", album = "A"),
            LocalLibraryTrack("c", "three.mp3", artist = "Zulu", album = "A")
        )
        assertEquals(listOf("Alpha", "Zulu"), LocalLibraryFilter.groupByArtist(tracks).map { it.name })
        assertEquals(listOf("A", "B"), LocalLibraryFilter.groupByAlbum(tracks).map { it.name })
    }

    @Test
    fun blankSearchKeepsEmptyPlaylistsVisible() {
        val snapshot = LocalLibrarySnapshot(emptyList(), listOf(SavedPlaylist("p", "Empty", emptyList())))
        assertEquals(snapshot.playlists, LocalLibraryFilter.filter(snapshot, "").playlists)
    }

    @Test
    fun artistAndAlbumFiltersCanBeCombinedWithSearch() {
        val snapshot = LocalLibrarySnapshot(listOf(
            LocalLibraryTrack("a", "one.mp3", "First Song", "Artist A", "Album X"),
            LocalLibraryTrack("b", "two.mp3", "Second Song", "Artist A", "Album Y")
        ), emptyList())
        val filtered = LocalLibraryFilter.filter(snapshot, "song", "Artist A", "Album Y")
        assertEquals(listOf("b"), filtered.tracks.map { it.uri })
    }

    @Test
    fun playbackSnapshotRoundTripsQueuePositionAndModes() {
        val snapshot = PlaybackSnapshot(
            listOf("content://audio/one", "content://audio/two"), 1, 91_250L, true, 2, true
        )
        assertEquals(snapshot, PlaybackSnapshotCodec.decode(PlaybackSnapshotCodec.encode(snapshot)))
    }


    @Test
    fun playbackSnapshotRoundTripsExactShuffleTraversal() {
        val snapshot = PlaybackSnapshot(
            queueUris = listOf("uri-a", "uri-b", "uri-c", "uri-d"),
            currentIndex = 2,
            positionMs = 1200L,
            shuffleEnabled = true,
            repeatMode = 2,
            wasPlaying = true,
            shuffleOrder = listOf(2, 0, 3, 1)
        )

        assertEquals(snapshot, PlaybackSnapshotCodec.decode(PlaybackSnapshotCodec.encode(snapshot)))
    }

    @Test
    fun playbackSnapshotRejectsMalformedShuffleTraversal() {
        val valid = PlaybackSnapshotCodec.encode(PlaybackSnapshot(
            queueUris = listOf("uri-a", "uri-b", "uri-c"),
            currentIndex = 1,
            positionMs = 0L,
            shuffleEnabled = true,
            repeatMode = 0,
            wasPlaying = false,
            shuffleOrder = listOf(1, 2, 0)
        ))
        val fields = valid.split("\\n").toMutableList()
        fields[7] = "1,1,2"

        assertEquals(null, PlaybackSnapshotCodec.decode(fields.joinToString("\\n")))
    }

    @Test
    fun legacyPlaybackSnapshotVersionOneRemainsReadable() {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        val legacy = listOf(
            "spotify-rea-playback-v1",
            "1",
            "2500",
            "1",
            "2",
            "1",
            listOf("uri-a", "uri-b", "uri-c").joinToString(",") {
                encoder.encodeToString(it.toByteArray())
            }
        ).joinToString("\\n")

        val restored = PlaybackSnapshotCodec.decode(legacy)

        assertEquals(listOf("uri-a", "uri-b", "uri-c"), restored?.queueUris)
        assertEquals(1, restored?.currentIndex)
        assertEquals(true, restored?.shuffleEnabled)
        assertEquals(null, restored?.shuffleOrder)
    }

    @Test
    fun playbackSnapshotClampsIndexAndPreservesDuplicates() {
        val snapshot = PlaybackSnapshot(
            listOf("content://audio/one", "content://audio/one"), 99, 10L, false, 1, false
        )
        val decoded = PlaybackSnapshotCodec.decode(PlaybackSnapshotCodec.encode(snapshot))
        assertEquals(1, decoded?.currentIndex)
        assertEquals(snapshot.queueUris, decoded?.queueUris)
    }

    @Test
    fun playbackSnapshotRejectsMalformedModesAndQueueEntries() {
        val valid = PlaybackSnapshotCodec.encode(
            PlaybackSnapshot(listOf("content://audio/one"), 0, 0L, false, 0, false)
        )
        val fields = valid.split("\n")

        fun withField(index: Int, value: String) =
            fields.toMutableList().apply { this[index] = value }.joinToString("\n")

        assertEquals(null, PlaybackSnapshotCodec.decode(withField(3, "yes")))
        assertEquals(null, PlaybackSnapshotCodec.decode(withField(4, "9")))
        assertEquals(null, PlaybackSnapshotCodec.decode(withField(5, "yes")))
        assertEquals(null, PlaybackSnapshotCodec.decode(withField(2, "-1")))
        assertEquals(null, PlaybackSnapshotCodec.decode(withField(6, "@@not-base64@@")))
        assertEquals(null, PlaybackSnapshotCodec.decode(withField(6, "")))
    }

    @Test
    fun reorderedQueueAndCurrentTrackIndexSurviveSnapshotRestore() {
        val reorderedQueue = listOf(
            "content://audio/one",
            "content://audio/three",
            "content://audio/four",
            "content://audio/two"
        )
        val snapshot = PlaybackSnapshot(
            queueUris = reorderedQueue,
            currentIndex = 1,
            positionMs = 42_500L,
            shuffleEnabled = false,
            repeatMode = 1,
            wasPlaying = true
        )

        val restored = PlaybackSnapshotCodec.decode(PlaybackSnapshotCodec.encode(snapshot))

        assertEquals(snapshot, restored)
        assertEquals("content://audio/three", restored?.let { it.queueUris[it.currentIndex] })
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
