package dev.spotifyrea.app

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RadioBrowserStationClientTest {
    private val client = RadioBrowserStationClient()

    @Test
    fun ignoresJsonNullAndNonStringRequiredFields() {
        val stations = client.parseStations(
            JSONArray(
                """
                [
                  {"stationuuid":null,"name":"Null ID","url":"https://radio.example/live"},
                  {"stationuuid":"number-id","name":42,"url":"https://radio.example/live"},
                  {"stationuuid":"valid","name":"  Valid Station  ","url_resolved":null,
                   "url":"https://radio.example/live","codec":null,"country":null}
                ]
                """.trimIndent()
            )
        )

        assertEquals(1, stations.size)
        assertEquals("valid", stations.single().id)
        assertEquals("Valid Station", stations.single().name)
        assertEquals("https://radio.example/live", stations.single().streamUrl)
        assertNull(stations.single().codec)
        assertNull(stations.single().country)
    }

    @Test
    fun rejectsUnsafeStreamsAndKeepsFirstDuplicateStationId() {
        val stations = client.parseStations(
            JSONArray(
                """
                [
                  {"stationuuid":"insecure","name":"HTTP","url":"http://radio.example/live"},
                  {"stationuuid":"credential","name":"Credentials","url":"https://user:pass@radio.example/live"},
                  {"stationuuid":"same","name":"First","url":"https://radio.example/first"},
                  {"stationuuid":"same","name":"Duplicate","url":"https://radio.example/second"}
                ]
                """.trimIndent()
            )
        )

        assertEquals(1, stations.size)
        assertEquals("First", stations.single().name)
        assertTrue(stations.single().streamUrl.endsWith("/first"))
    }

    @Test
    fun boundsDisplayFieldsAndAcceptsResolvedStreamBeforeFallbackUrl() {
        val longName = "n".repeat(200)
        val stations = client.parseStations(
            JSONArray(
                """
                [{
                  "stationuuid":"bounded",
                  "name":"$longName",
                  "url_resolved":"https://radio.example/resolved",
                  "url":"https://radio.example/fallback",
                  "codec":"cccccccccccccccccccccccccccccccccccccccccccccccccc",
                  "country":"xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx",
                  "language":"llllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllllll",
                  "tags":"tttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttttt",
                  "bitrate":128
                }]
                """.trimIndent()
            )
        )

        val station = stations.single()
        assertEquals(160, station.name.length)
        assertEquals("https://radio.example/resolved", station.streamUrl)
        assertEquals(32, station.codec!!.length)
        assertEquals(80, station.country!!.length)
        assertEquals(80, station.language!!.length)
        assertEquals(160, station.tags!!.length)
        assertEquals(128, station.bitrateKbps)
    }
}
