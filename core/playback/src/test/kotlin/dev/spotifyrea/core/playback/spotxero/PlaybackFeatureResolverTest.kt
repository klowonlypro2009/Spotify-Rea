package dev.spotifyrea.core.playback.spotxero

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class PlaybackFeatureResolverTest {

    @Test
    fun resolvesOnlyExplicitlyRegisteredCapabilities() {
        val resolver = PlaybackFeatureResolver()
        val feature = TestFeature("player.controls")
        resolver.register("player.controls") { feature }

        assertSame(feature, resolver.resolve("player.controls"))
        assertNull(resolver.resolve("lyrics.sync"))
    }

    @Test
    fun doesNotInvokeFactoryForUnsupportedCapability() {
        val resolver = PlaybackFeatureResolver()
        var factoryCalls = 0
        resolver.register("player.queue") {
            factoryCalls++
            TestFeature("player.queue")
        }

        assertNull(resolver.resolve("player.unknown"))
        assertEquals(0, factoryCalls)
    }

    @Test
    fun rejectsDuplicateCapabilityRegistration() {
        val resolver = PlaybackFeatureResolver()
        resolver.register("player.controls") { TestFeature("player.controls") }

        assertThrows(IllegalArgumentException::class.java) {
            resolver.register("player.controls") { TestFeature("player.controls") }
        }
    }

    @Test
    fun rejectsFactoryThatReturnsMismatchedFeatureId() {
        val resolver = PlaybackFeatureResolver()
        resolver.register("player.controls") { TestFeature("player.queue") }

        assertThrows(IllegalStateException::class.java) {
            resolver.resolve("player.controls")
        }
    }

    @Test
    fun reportsCapabilitiesInRegistrationOrder() {
        val resolver = PlaybackFeatureResolver()
        resolver.register("player.controls") { TestFeature("player.controls") }
        resolver.register("player.queue") { TestFeature("player.queue") }

        assertEquals(
            listOf("player.controls", "player.queue"),
            resolver.registeredCapabilities()
        )
    }

    @Test
    fun rejectsMalformedCapabilityIdentifiers() {
        val resolver = PlaybackFeatureResolver()

        assertThrows(IllegalArgumentException::class.java) {
            resolver.register("Player Controls") { TestFeature("Player Controls") }
        }
    }

    private data class TestFeature(
        override val id: String
    ) : ModuleFeature {
        override fun initialize() = Unit
        override fun shutdown() = Unit
    }
}
