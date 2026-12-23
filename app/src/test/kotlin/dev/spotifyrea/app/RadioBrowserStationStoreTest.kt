package dev.spotifyrea.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RadioBrowserStationStoreTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun station(
        id: String,
        name: String = "Station $id",
        stream: String = "https://radio.example/$id"
    ) = RadioBrowserStation(
        id = id,
        name = name,
        streamUrl = stream,
        codec = "MP3",
        bitrateKbps = 128,
        country = "PH",
        language = "English",
        tags = "music,pop"
    )

    @Test
    fun favoritesToggleAndPersistIndependently() {
        val store = RadioBrowserStationStore(context)
        val item = station("favorite-test-one")
        assertTrue(store.toggleFavorite(item))
        assertTrue(store.isFavorite(item.id))
        assertEquals(listOf(item), store.favoriteStations())

        val reloaded = RadioBrowserStationStore(context)
        assertEquals(listOf(item), reloaded.favoriteStations())
        assertFalse(reloaded.toggleFavorite(item))
        assertTrue(reloaded.favoriteStations().isEmpty())
    }

    @Test
    fun recentStationsAreNewestFirstAndDeduplicated() {
        val store = RadioBrowserStationStore(context)
        val first = station("recent-test-one")
        val second = station("recent-test-two")
        store.recordRecent(first)
        store.recordRecent(second)
        store.recordRecent(first)

        assertEquals(listOf(first.id, second.id), store.recentStations().map { it.id })
    }

    @Test
    fun radioQueuePersistsInOrderAndRejectsDuplicates() {
        val store = RadioBrowserStationStore(context)
        val first = station("queue-one")
        val second = station("queue-two")

        assertTrue(store.addToRadioQueue(first))
        assertTrue(store.addToRadioQueue(second))
        assertFalse(store.addToRadioQueue(first))

        val reloaded = RadioBrowserStationStore(context)
        assertEquals(listOf(first.id, second.id), reloaded.radioQueueStations().map { it.id })
        assertTrue(reloaded.removeFromRadioQueue(first.id))
        assertEquals(listOf(second.id), reloaded.radioQueueStations().map { it.id })
        reloaded.clearRadioQueue()
        assertTrue(reloaded.radioQueueStations().isEmpty())
    }

    @Test
    fun radioQueueCanReorderAndRejectsInvalidIndexes() {
        val store = RadioBrowserStationStore(context)
        val stations = listOf(station("move-a"), station("move-b"), station("move-c"))
        stations.forEach { assertTrue(store.addToRadioQueue(it)) }

        assertTrue(store.moveRadioQueueStation(0, 2))
        assertEquals(listOf("move-b", "move-c", "move-a"), store.radioQueueStations().map { it.id })
        assertFalse(store.moveRadioQueueStation(-1, 0))
        assertFalse(store.moveRadioQueueStation(0, 3))
        assertFalse(store.moveRadioQueueStation(1, 1))
    }

    @Test
    fun radioQueueIsBoundedAtFiftyStations() {
        val store = RadioBrowserStationStore(context)
        repeat(50) { index -> assertTrue(store.addToRadioQueue(station("radio-queue-$index"))) }
        assertFalse(store.addToRadioQueue(station("radio-queue-overflow")))
        assertEquals(50, store.radioQueueStations().size)
    }

    @Test
    fun codecRoundTripsMetadataAndRejectsUnsafeStreams() {
        val original = station("codec-safe")
        val decoded = RadioBrowserStationCodec.decode(
            RadioBrowserStationCodec.encode(
                listOf(original, station("codec-insecure", stream = "http://radio.example/live"))
            ),
            25
        )

        assertEquals(listOf(original), decoded)
    }

    @Test
    fun codecRejectsUnknownVersionsAndMalformedRows() {
        assertTrue(RadioBrowserStationCodec.decode("unknown-version\nabc", 25).isEmpty())
        assertTrue(
            RadioBrowserStationCodec.decode(
                "spotify-rea-radio-stations-v1\nnot\tenough\tfields",
                25
            ).isEmpty()
        )
    }

    @Test
    fun recentHistoryIsBounded() {
        val store = RadioBrowserStationStore(context)
        repeat(30) { index -> store.recordRecent(station("bounded-$index")) }

        assertEquals(25, store.recentStations().size)
        assertEquals("bounded-29", store.recentStations().first().id)
        assertEquals("bounded-5", store.recentStations().last().id)
    }
}
