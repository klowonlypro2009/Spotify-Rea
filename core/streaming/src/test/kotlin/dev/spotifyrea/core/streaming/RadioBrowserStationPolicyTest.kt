package dev.spotifyrea.core.streaming

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioBrowserStationPolicyTest {
    private val apiBase = URI("https://de1.api.radio-browser.info")

    @Test
    fun normalizesWhitespaceBeforeSearch() {
        assertEquals("lofi hip hop", RadioBrowserStationPolicy.normalizeQuery("  lofi   hip hop  "))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooShortSearch() {
        RadioBrowserStationPolicy.normalizeQuery("x")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlongSearch() {
        RadioBrowserStationPolicy.normalizeQuery("a".repeat(81))
    }

    @Test
    fun buildsEncodedBoundedSearchUri() {
        val uri = RadioBrowserStationPolicy.buildSearchUri(apiBase, "jazz & blues", 12)

        assertEquals("https", uri.scheme)
        assertEquals("de1.api.radio-browser.info", uri.host)
        assertTrue(uri.rawQuery!!.contains("name=jazz+%26+blues"))
        assertTrue(uri.rawQuery!!.contains("limit=12"))
        assertTrue(uri.rawQuery!!.contains("hidebroken=true"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUntrustedApiHost() {
        RadioBrowserStationPolicy.buildSearchUri(URI("https://attacker.example"), "jazz")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHttpApiBase() {
        RadioBrowserStationPolicy.buildSearchUri(URI("http://de1.api.radio-browser.info"), "jazz")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfRangeLimit() {
        RadioBrowserStationPolicy.buildSearchUri(apiBase, "jazz", 51)
    }

    @Test
    fun acceptsOnlySafeHttpsStationUrls() {
        assertTrue(RadioBrowserStationPolicy.isAllowedStreamUrl(URI("https://radio.example/stream")))
        assertFalse(RadioBrowserStationPolicy.isAllowedStreamUrl(URI("http://radio.example/stream")))
        assertFalse(RadioBrowserStationPolicy.isAllowedStreamUrl(URI("https://user:pass@radio.example/stream")))
        assertFalse(RadioBrowserStationPolicy.isAllowedStreamUrl(URI("https://radio.example:8443/stream")))
        assertFalse(RadioBrowserStationPolicy.isAllowedStreamUrl(URI("https://radio.example/stream#fragment")))
    }
}
