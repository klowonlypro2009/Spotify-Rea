package dev.spotifyrea.core.streaming

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StickyEndpointSelectorTest {

    private val endpoints = listOf(
        StreamingEndpoint("primary", URI("https://a.example.test/audio")),
        StreamingEndpoint("secondary", URI("https://b.example.test/audio")),
        StreamingEndpoint("tertiary", URI("https://c.example.test/audio"))
    )

    @Test
    fun configuredOrderIsUsedBeforeAnySuccess() {
        val selector = StickyEndpointSelector(endpoints)

        assertEquals(listOf("primary", "secondary", "tertiary"),
            selector.orderedCandidates().map { it.id })
        assertNull(selector.preferredEndpoint())
    }

    @Test
    fun mostRecentlySuccessfulEndpointIsTriedFirst() {
        val selector = StickyEndpointSelector(endpoints)

        selector.recordSuccess("tertiary")

        assertEquals(listOf("tertiary", "primary", "secondary"),
            selector.orderedCandidates().map { it.id })
        assertEquals("tertiary", selector.preferredEndpoint()?.id)
    }

    @Test
    fun laterSuccessReplacesPreviousPreference() {
        val selector = StickyEndpointSelector(endpoints)

        selector.recordSuccess("tertiary")
        selector.recordSuccess("secondary")

        assertEquals(listOf("secondary", "primary", "tertiary"),
            selector.orderedCandidates().map { it.id })
    }

    @Test
    fun resetRestoresConfiguredOrder() {
        val selector = StickyEndpointSelector(endpoints)

        selector.recordSuccess("secondary")
        selector.reset()

        assertEquals(listOf("primary", "secondary", "tertiary"),
            selector.orderedCandidates().map { it.id })
        assertNull(selector.preferredEndpoint())
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownSuccessCannotChangePreference() {
        StickyEndpointSelector(endpoints).recordSuccess("missing")
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonHttpsEndpointIsRejected() {
        StreamingEndpoint("insecure", URI("http://audio.example.test/track"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateEndpointIdsAreRejected() {
        StickyEndpointSelector(listOf(endpoints[0], endpoints[0]))
    }
}
