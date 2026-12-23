package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleMusicLocalMatchPolicyTest {
    private fun song(
        title: String = "Midnight City",
        artist: String? = "M83",
        album: String? = "Hurry Up, We're Dreaming"
    ) = AppleMusicResult(
        id = 123L,
        type = AppleMusicEntityType.SONG,
        title = title,
        artist = artist,
        album = album,
        durationMs = 241_000L,
        storeUrl = "https://music.apple.com/us/song/midnight-city/123"
    )

    @Test
    fun exactTitleArtistAndAlbumProduceHighConfidenceMatch() {
        val local = LocalLibraryTrack(
            "content://audio/one", "one.mp3",
            "Midnight City", "M83", "Hurry Up, We're Dreaming"
        )
        val match = AppleMusicLocalMatchPolicy.rank(listOf(local), song()).single()
        assertEquals(100, match.score)
        assertEquals(AppleMusicMatchConfidence.HIGH, match.confidence)
    }

    @Test
    fun normalizationIgnoresDiacriticsAndPunctuation() {
        val local = LocalLibraryTrack("uri", "halo.mp3", "Halo!", "Beyonce")
        val match = AppleMusicLocalMatchPolicy.rank(
            listOf(local), song("Halo", "Beyoncé", null)
        ).single()
        assertTrue(match.score >= 95)
    }

    @Test
    fun filenameIsUsedWhenEmbeddedTitleIsMissing() {
        val local = LocalLibraryTrack("uri", "Midnight City.mp3", artist = "M83")
        assertEquals(100, AppleMusicLocalMatchPolicy.rank(
            listOf(local), song(album = null)
        ).single().score)
    }

    @Test
    fun resultsAreDeduplicatedAndRanked() {
        val exact = LocalLibraryTrack("uri-a", "a.mp3", "Midnight City", "M83")
        val weaker = LocalLibraryTrack("uri-b", "b.mp3", "Midnight Ctiy", "M83")
        val duplicate = exact.copy(displayName = "duplicate.mp3")
        val matches = AppleMusicLocalMatchPolicy.rank(
            listOf(weaker, exact, duplicate), song(album = null)
        )
        assertEquals(listOf("uri-a", "uri-b"), matches.map { it.track.uri })
        assertTrue(matches.first().score >= matches.last().score)
    }

    @Test
    fun titleOnlyMetadataIsNotEnoughToSuggestAMatch() {
        val local = LocalLibraryTrack("uri", "Midnight City.mp3")
        assertTrue(AppleMusicLocalMatchPolicy.rank(
            listOf(local), song(artist = null, album = null)
        ).isEmpty())
    }

    @Test
    fun unrelatedTitlesAreFilteredOut() {
        val local = LocalLibraryTrack("uri", "Morning Coffee.mp3", artist = "M83")
        assertTrue(AppleMusicLocalMatchPolicy.rank(
            listOf(local), song(album = null)
        ).isEmpty())
    }

    @Test
    fun albumsAndArtistsAreNotMatchedAsLocalTracks() {
        val local = LocalLibraryTrack("uri", "Midnight City.mp3", artist = "M83")
        val album = song().copy(type = AppleMusicEntityType.ALBUM)
        val artist = song().copy(type = AppleMusicEntityType.ARTIST)
        assertTrue(AppleMusicLocalMatchPolicy.rank(listOf(local), album).isEmpty())
        assertTrue(AppleMusicLocalMatchPolicy.rank(listOf(local), artist).isEmpty())
    }

    @Test
    fun resultCountHonorsCallerLimit() {
        val tracks = (1..8).map {
            LocalLibraryTrack("uri-$it", "$it.mp3", "Midnight City", "M83")
        }
        assertEquals(3, AppleMusicLocalMatchPolicy.rank(
            tracks, song(album = null), 3
        ).size)
    }
}
