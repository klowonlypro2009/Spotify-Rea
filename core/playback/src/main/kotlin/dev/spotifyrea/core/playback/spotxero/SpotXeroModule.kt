package dev.spotifyrea.core.playback.spotxero

/**
 * Lifecycle boundary for optional, first-party playback features.
 *
 * This is an original integration point for Spotify REA. It deliberately uses
 * only the app's own interfaces; it does not hook into or modify another
 * application's private APIs.
 */
class SpotXeroModule(
    private val registry: FeatureRegistry = FeatureRegistry()
) {
    val state: FeatureRegistry.State
        get() = registry.state

    fun register(feature: ModuleFeature) {
        registry.register(feature)
    }

    fun initialize() {
        registry.initializeAll()
    }

    fun shutdown() {
        registry.shutdownAll()
    }
}

/** A self-contained feature managed by [FeatureRegistry]. */
interface ModuleFeature {
    val id: String

    fun initialize()

    fun shutdown()
}

/**
 * Registers and manages feature lifecycles in registration order.
 *
 * Initialization failures trigger reverse-order cleanup of features that
 * already initialized. Shutdown always attempts every cleanup and then
 * rethrows the first failure, attaching any later failures as suppressed.
 */
class FeatureRegistry {
    enum class State {
        NEW,
        INITIALIZING,
        ACTIVE,
        STOPPING,
        STOPPED,
        FAILED
    }

    private val lock = Any()
    private val features = LinkedHashMap<String, ModuleFeature>()
    private val initializedFeatures = mutableListOf<ModuleFeature>()

    @Volatile
    var state: State = State.NEW
        private set

    fun register(feature: ModuleFeature) {
        require(feature.id.isNotBlank()) { "Feature id must not be blank" }

        synchronized(lock) {
            check(state == State.NEW) {
                "Features can only be registered before initialization"
            }
            require(feature.id !in features) {
                "Duplicate feature id: ${feature.id}"
            }
            features[feature.id] = feature
        }
    }

    fun registeredFeatureIds(): List<String> =
        synchronized(lock) { features.keys.toList() }

    fun initializeAll() {
        val orderedFeatures = synchronized(lock) {
            check(state == State.NEW) {
                "Cannot initialize registry from state $state"
            }
            state = State.INITIALIZING
            features.values.toList()
        }

        try {
            orderedFeatures.forEach { feature ->
                // Track the feature before invoking it so a partially failed
                // initialization still receives its shutdown callback.
                synchronized(lock) {
                    initializedFeatures.add(feature)
                }
                feature.initialize()
            }
            synchronized(lock) {
                state = State.ACTIVE
            }
        } catch (failure: Throwable) {
            val rollbackTargets = synchronized(lock) {
                initializedFeatures.asReversed().toList().also {
                    initializedFeatures.clear()
                }
            }

            rollbackTargets.forEach { feature ->
                try {
                    feature.shutdown()
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
            }

            synchronized(lock) {
                state = State.FAILED
            }
            throw failure
        }
    }

    fun shutdownAll() {
        val shutdownTargets = synchronized(lock) {
            check(state == State.ACTIVE) {
                "Cannot shut down registry from state $state"
            }
            state = State.STOPPING
            initializedFeatures.asReversed().toList().also {
                initializedFeatures.clear()
            }
        }

        var firstFailure: Throwable? = null
        shutdownTargets.forEach { feature ->
            try {
                feature.shutdown()
            } catch (failure: Throwable) {
                val existing = firstFailure
                if (existing == null) {
                    firstFailure = failure
                } else {
                    existing.addSuppressed(failure)
                }
            }
        }

        synchronized(lock) {
            state = State.STOPPED
        }

        firstFailure?.let { throw it }
    }
}
