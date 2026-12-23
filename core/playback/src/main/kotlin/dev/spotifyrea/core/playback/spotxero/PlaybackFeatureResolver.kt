package dev.spotifyrea.core.playback.spotxero

/**
 * Resolves stable capability identifiers to first-party playback features.
 *
 * This resolver only knows factories explicitly registered by Spotify REA.
 * It performs no classpath scanning, reflection, bytecode inspection, or
 * external-app hooking.
 */
class PlaybackFeatureResolver {
    private val lock = Any()
    private val factories = LinkedHashMap<String, () -> ModuleFeature>()

    /** Registers a factory for a stable capability identifier. */
    fun register(capabilityId: String, factory: () -> ModuleFeature) {
        require(CAPABILITY_ID.matches(capabilityId)) {
            "Invalid capability id: $capabilityId"
        }

        synchronized(lock) {
            require(capabilityId !in factories) {
                "A factory is already registered for: $capabilityId"
            }
            factories[capabilityId] = factory
        }
    }

    /**
     * Creates the explicitly registered feature, or returns null when the
     * capability is not part of this build. Factories run outside the lock.
     */
    fun resolve(capabilityId: String): ModuleFeature? {
        require(CAPABILITY_ID.matches(capabilityId)) {
            "Invalid capability id: $capabilityId"
        }

        val factory = synchronized(lock) { factories[capabilityId] }
            ?: return null

        return factory().also { feature ->
            check(feature.id == capabilityId) {
                "Factory for $capabilityId returned feature ${feature.id}"
            }
        }
    }

    /** Returns capability ids in registration order. */
    fun registeredCapabilities(): List<String> =
        synchronized(lock) { factories.keys.toList() }

    private companion object {
        val CAPABILITY_ID = Regex("[a-z][a-z0-9]*(?:[.-][a-z0-9]+)*")
    }
}
