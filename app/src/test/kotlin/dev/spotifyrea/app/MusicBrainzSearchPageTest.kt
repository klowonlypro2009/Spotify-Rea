package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicBrainzSearchPageTest {
    private fun result(index: Int) = MusicBrainzResult(
        id = "recording-$index",
        type = MusicBrainzEntityType.RECORDING,
        title = "Track $index",
        subtitle = null,
        detail = null,
        webUrl = "https://musicbrainz.org/recording/recording-$index"
    )

    @Test
    fun firstPageExposesNextOffsetWhenMoreMatchesExist() {
        val page = MusicBrainzSearchPage(
            results = List(MusicBrainzQueryPolicy.SEARCH_PAGE_SIZE, ::result),
            totalCount = 45,
            offset = 0
        )
        assertEquals(20, page.nextOffset)
        assertTrue(page.hasMore)
    }

    @Test
    fun finalPartialPageDoesNotOfferAnotherPage() {
        val page = MusicBrainzSearchPage(
            results = List(5, ::result),
            totalCount = 45,
            offset = 40
        )
        assertEquals(45, page.nextOffset)
        assertFalse(page.hasMore)
    }

    @Test
    fun exactFinalPageDoesNotOfferAnEmptyExtraPage() {
        val page = MusicBrainzSearchPage(
            results = List(20, ::result),
            totalCount = 40,
            offset = 20
        )
        assertEquals(40, page.nextOffset)
        assertFalse(page.hasMore)
    }

    @Test(expected = IllegalArgumentException::class)
    fun catalogRejectsNegativeOffsetBeforeNetworkAccess() {
        MusicBrainzCatalog().search("Daft Punk", MusicBrainzEntityType.RECORDING, -1)
    }
}
