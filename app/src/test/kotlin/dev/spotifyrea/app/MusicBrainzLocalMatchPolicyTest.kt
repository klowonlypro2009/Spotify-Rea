package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicBrainzLocalMatchPolicyTest {
    private fun recording(
        title: String = "Midnight City",
        artist: String? = "M83",
        album: String? = "Hurry Up, We're Dreaming"
    ) = MusicBrainzDetail(
        id = "12345678-1234-1234-1234-123456789abc",
        type = MusicBrainzEntityType.RECORDING,
        title = title,
        subtitle = artist,
        detail = null,
        webUrl = "https://musicbrainz.org/recording/12345678-1234-1234-1234-123456789abc",
        releases = album?.let {
            listOf(MusicBrainzRecordingRelease(
                id = "22345678-1234-1234-1234-123456789abc",
                title = it,
                date = null,
                country = null,
                status = null,
                webUrl = "https://musicbrainz.org/release/22345678-1234-1234-1234-123456789abc"
            ))
        }.orEmpty()
    )

    @Test
    fun exactTitleArtistAndAlbumRankAsHighConfidence() {
        val local = LocalLibraryTrack("content://audio/one", "one.mp3",
            "Midnight City", "M83", "Hurry Up, We're Dreaming")
        val match = MusicBrainzLocalMatchPolicy.rank(listOf(local), recording()).single()
        assertEquals(100, match.score)
        assertEquals(MusicBrainzMatchConfidence.HIGH, match.confidence)
    }

    @Test
    fun normalizationIgnoresDiacriticsAndPunctuation() {
        val local = LocalLibraryTrack("content://audio/beyonce", "beyonce.mp3",
            "Halo!", "Beyonce")
        val match = MusicBrainzLocalMatchPolicy.rank(
            listOf(local), recording("Halo", "Beyoncé", null)
        ).single()
        assertTrue(match.score >= 95)
    }

    @Test
    fun filenameCanBeUsedWhenEmbeddedTitleIsMissing() {
        val local = LocalLibraryTrack("content://audio/one", "Midnight City.mp3", artist = "M83")
        val match = MusicBrainzLocalMatchPolicy.rank(
            listOf(local), recording(album = null)
        ).single()
        assertEquals(100, match.score)
    }

    @Test
    fun candidatesAreRankedByScoreAndUrisAreDeduplicated() {
        val exact = LocalLibraryTrack("uri-a", "a.mp3", "Midnight City", "M83")
        val weaker = LocalLibraryTrack("uri-b", "b.mp3", "Midnight Ctiy", "M83")
        val duplicate = exact.copy(displayName = "another-name.mp3")
        val matches = MusicBrainzLocalMatchPolicy.rank(
            listOf(weaker, exact, duplicate), recording(album = null)
        )
        assertEquals(listOf("uri-a", "uri-b"), matches.map { it.track.uri })
        assertTrue(matches.first().score >= matches.last().score)
    }

    @Test
    fun titleOnlyMetadataIsNotEnoughToSuggestAMatch() {
        val local = LocalLibraryTrack("content://audio/one", "Midnight City.mp3")
        assertTrue(
            MusicBrainzLocalMatchPolicy.rank(
                listOf(local), recording(artist = null, album = null)
            ).isEmpty()
        )
    }

    @Test
    fun unrelatedTitleIsFilteredOut() {
        val local = LocalLibraryTrack("content://audio/one", "Morning Coffee.mp3", artist = "M83")
        assertTrue(MusicBrainzLocalMatchPolicy.rank(
            listOf(local), recording(album = null)
        ).isEmpty())
    }

    @Test
    fun onlyRecordingEntitiesCanBeMatched() {
        val artist = recording().copy(type = MusicBrainzEntityType.ARTIST)
        val local = LocalLibraryTrack("uri", "Midnight City.mp3", artist = "M83")
        assertTrue(MusicBrainzLocalMatchPolicy.rank(listOf(local), artist).isEmpty())
    }

    @Test
    fun resultCountIsBoundedByCallerLimit() {
        val tracks = (1..8).map { index ->
            LocalLibraryTrack("uri-$index", "$index.mp3", "Midnight City", "M83")
        }
        assertEquals(3, MusicBrainzLocalMatchPolicy.rank(
            tracks, recording(album = null), 3
        ).size)
    }
}
