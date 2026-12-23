package dev.spotifyrea.core.playback.spotxero

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SpotXeroModuleTest {

    @Test
    fun initializesInRegistrationOrderAndShutsDownInReverseOrder() {
        val events = mutableListOf<String>()
        val module = SpotXeroModule()

        module.register(recordingFeature("first", events))
        module.register(recordingFeature("second", events))

        module.initialize()
        assertEquals(FeatureRegistry.State.ACTIVE, module.state)

        module.shutdown()
        assertEquals(FeatureRegistry.State.STOPPED, module.state)
        assertEquals(
            listOf("init:first", "init:second", "stop:second", "stop:first"),
            events
        )
    }

    @Test
    fun failedInitializationRollsBackAttemptedFeaturesInReverseOrder() {
        val events = mutableListOf<String>()
        val module = SpotXeroModule()

        module.register(recordingFeature("first", events))
        module.register(
            object : ModuleFeature {
                override val id = "broken"

                override fun initialize() {
                    events += "init:broken"
                    error("simulated initialization failure")
                }

                override fun shutdown() {
                    events += "stop:broken"
                }
            }
        )

        assertThrows(IllegalStateException::class.java) {
            module.initialize()
        }

        assertEquals(FeatureRegistry.State.FAILED, module.state)
        assertEquals(
            listOf("init:first", "init:broken", "stop:broken", "stop:first"),
            events
        )
    }

    @Test
    fun rejectsDuplicateFeatureIds() {
        val module = SpotXeroModule()
        val events = mutableListOf<String>()

        module.register(recordingFeature("duplicate", events))

        assertThrows(IllegalArgumentException::class.java) {
            module.register(recordingFeature("duplicate", events))
        }
    }

    @Test
    fun rejectsRegistrationAfterInitializationStarts() {
        val module = SpotXeroModule()
        val events = mutableListOf<String>()

        module.register(recordingFeature("first", events))
        module.initialize()

        assertThrows(IllegalStateException::class.java) {
            module.register(recordingFeature("late", events))
        }
    }

    private fun recordingFeature(
        featureId: String,
        events: MutableList<String>
    ) = object : ModuleFeature {
        override val id: String = featureId

        override fun initialize() {
            events += "init:$featureId"
        }

        override fun shutdown() {
            events += "stop:$featureId"
        }
    }
}
