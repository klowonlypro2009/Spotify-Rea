package dev.spotifyrea.core.playback.spotxero

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PlaybackFeatureHostTest {

    @Test
    fun startsEnabledFeaturesAndStopsThemInReverseOrder() {
        val events = mutableListOf<String>()
        val resolver = PlaybackFeatureResolver().apply {
            register("player.controls") { RecordingFeature("player.controls", events) }
            register("player.queue") { RecordingFeature("player.queue", events) }
        }
        val host = PlaybackFeatureHost(
            resolver,
            listOf("player.controls", "player.queue")
        )

        host.start()
        assertEquals(PlaybackFeatureHost.State.ACTIVE, host.state)

        host.close()
        assertEquals(PlaybackFeatureHost.State.STOPPED, host.state)
        assertEquals(
            listOf(
                "init:player.controls",
                "init:player.queue",
                "stop:player.queue",
                "stop:player.controls"
            ),
            events
        )
    }

    @Test
    fun attemptsAllShutdownsAndLeavesHostStoppedWhenCleanupFails() {
        val events = mutableListOf<String>()
        val resolver = PlaybackFeatureResolver().apply {
            register("player.first") {
                RecordingFeature("player.first", events)
            }
            register("player.second") {
                object : ModuleFeature {
                    override val id = "player.second"
                    override fun initialize() {
                        events += "init:player.second"
                    }
                    override fun shutdown() {
                        events += "stop:player.second"
                        error("cleanup failed")
                    }
                }
            }
        }
        val host = PlaybackFeatureHost(
            resolver,
            listOf("player.first", "player.second")
        )
        host.start()

        assertThrows(IllegalStateException::class.java) { host.close() }
        assertEquals(PlaybackFeatureHost.State.STOPPED, host.state)
        host.close()
        assertEquals(
            listOf(
                "init:player.first",
                "init:player.second",
                "stop:player.second",
                "stop:player.first"
            ),
            events
        )
    }

    @Test
    fun rejectsAnEnabledCapabilityThatIsNotRegistered() {
        val host = PlaybackFeatureHost(PlaybackFeatureResolver(), listOf("lyrics.sync"))

        assertThrows(IllegalStateException::class.java) { host.start() }
        assertEquals(PlaybackFeatureHost.State.FAILED, host.state)
    }

    @Test
    fun rejectsDuplicateEnabledCapabilities() {
        assertThrows(IllegalArgumentException::class.java) {
            PlaybackFeatureHost(
                PlaybackFeatureResolver(),
                listOf("player.controls", "player.controls")
            )
        }
    }

    @Test
    fun failedFeatureInitializationRollsBackAndMarksHostFailed() {
        val events = mutableListOf<String>()
        val resolver = PlaybackFeatureResolver().apply {
            register("player.controls") {
                RecordingFeature("player.controls", events)
            }
            register("player.broken") {
                object : ModuleFeature {
                    override val id = "player.broken"
                    override fun initialize() {
                        events += "init:player.broken"
                        error("initialization failed")
                    }
                    override fun shutdown() {
                        events += "stop:player.broken"
                    }
                }
            }
        }
        val host = PlaybackFeatureHost(
            resolver,
            listOf("player.controls", "player.broken")
        )

        assertThrows(IllegalStateException::class.java) { host.start() }
        assertEquals(PlaybackFeatureHost.State.FAILED, host.state)
        assertEquals(
            listOf(
                "init:player.controls",
                "init:player.broken",
                "stop:player.broken",
                "stop:player.controls"
            ),
            events
        )
    }

    private class RecordingFeature(
        override val id: String,
        private val events: MutableList<String>
    ) : ModuleFeature {
        override fun initialize() {
            events += "init:$id"
        }

        override fun shutdown() {
            events += "stop:$id"
        }
    }
}
