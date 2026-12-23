package dev.spotifyrea.core.playback.spotxero

/**
 * Owns the lifecycle of the explicitly enabled first-party playback features.
 *
 * Capabilities are resolved before initialization. An enabled capability that
 * is not registered is treated as a configuration error rather than silently
 * ignored. The host is safe to start and stop only once.
 */
class PlaybackFeatureHost(
    private val resolver: PlaybackFeatureResolver,
    enabledCapabilities: List<String>
) : AutoCloseable {

    enum class State {
        NEW,
        STARTING,
        ACTIVE,
        STOPPING,
        STOPPED,
        FAILED
    }

    private val capabilities = enabledCapabilities.toList()
    private val module = SpotXeroModule()

    @Volatile
    var state: State = State.NEW
        private set

    init {
        require(capabilities.distinct().size == capabilities.size) {
            "Enabled capabilities must not contain duplicates"
        }
    }

    @Synchronized
    fun start() {
        check(state == State.NEW) { "Cannot start feature host from state $state" }
        state = State.STARTING

        try {
            capabilities.forEach { capability ->
                val feature = checkNotNull(resolver.resolve(capability)) {
                    "No playback feature is registered for capability: $capability"
                }
                module.register(feature)
            }
            module.initialize()
            state = State.ACTIVE
        } catch (failure: Throwable) {
            state = State.FAILED
            throw failure
        }
    }

    @Synchronized
    override fun close() {
        when (state) {
            State.STOPPED -> return
            State.NEW, State.FAILED -> {
                state = State.STOPPED
                return
            }
            State.ACTIVE -> state = State.STOPPING
            State.STARTING, State.STOPPING ->
                error("Cannot stop feature host while it is $state")
        }

        try {
            module.shutdown()
        } finally {
            state = State.STOPPED
        }
    }
}
