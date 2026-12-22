package dev.spotifyrea.core.playback

/**
 * Pure audio-focus lifecycle policy for a service-owned group of crossfade players.
 *
 * The Android adapter must own exactly one AudioFocusRequest for the whole player pair,
 * map AudioManager callbacks to [FocusChange], and execute emitted commands on the shared
 * player application looper. Neither ExoPlayer should independently manage audio focus.
 */
object CrossfadeAudioFocusPolicy {

    enum class Phase {
        IDLE,
        WAITING_FOR_FOCUS,
        FOCUSED,
        TRANSIENT_LOSS
    }

    enum class RequestResult {
        GRANTED,
        DELAYED,
        FAILED
    }

    enum class FocusChange {
        GAIN,
        LOSS,
        LOSS_TRANSIENT,
        LOSS_TRANSIENT_CAN_DUCK
    }

    data class Snapshot(
        val phase: Phase,
        val playbackRequested: Boolean,
        val ducked: Boolean
    )

    sealed interface Command {
        data object RequestFocus : Command
        data object AbandonFocus : Command
        data object PlayPlayers : Command
        data object PausePlayers : Command
        data class SetDucked(val ducked: Boolean) : Command
    }

    private var phase = Phase.IDLE
    private var playbackRequested = false
    private var ducked = false

    val snapshot: Snapshot
        get() = Snapshot(
            phase = phase,
            playbackRequested = playbackRequested,
            ducked = ducked
        )

    /**
     * Records user playback intent and requests focus once.
     *
     * A delayed/ongoing request is not duplicated. No player may start until [onRequestResult]
     * reports GRANTED or a later [FocusChange.GAIN] arrives.
     */
    fun play(): List<Command> {
        playbackRequested = true
        return when (phase) {
            Phase.FOCUSED -> listOf(Command.PlayPlayers)
            Phase.WAITING_FOR_FOCUS, Phase.TRANSIENT_LOSS -> emptyList()
            Phase.IDLE -> {
                phase = Phase.WAITING_FOR_FOCUS
                listOf(Command.RequestFocus)
            }
        }
    }

    /** Applies the immediate result of AudioManager.requestAudioFocus. */
    fun onRequestResult(result: RequestResult): List<Command> {
        if (phase != Phase.WAITING_FOR_FOCUS) return emptyList()

        return when (result) {
            RequestResult.GRANTED -> {
                phase = Phase.FOCUSED
                ducked = false
                listOf(
                    Command.SetDucked(false),
                    Command.PlayPlayers
                )
            }
            RequestResult.DELAYED -> {
                // Keep the user intent and wait for the focus-gain callback.
                emptyList()
            }
            RequestResult.FAILED -> {
                phase = Phase.IDLE
                playbackRequested = false
                ducked = false
                emptyList()
            }
        }
    }

    /** Handles focus callbacks from the one service-owned Android AudioFocusRequest. */
    fun onFocusChange(change: FocusChange): List<Command> {
        if (!playbackRequested || phase == Phase.IDLE) return emptyList()

        return when (change) {
            FocusChange.GAIN -> {
                val shouldResume = phase != Phase.FOCUSED
                val wasDucked = ducked
                phase = Phase.FOCUSED
                ducked = false
                buildList {
                    if (wasDucked || shouldResume) add(Command.SetDucked(false))
                    if (shouldResume) add(Command.PlayPlayers)
                }
            }
            FocusChange.LOSS_TRANSIENT -> {
                phase = Phase.TRANSIENT_LOSS
                val wasDucked = ducked
                ducked = false
                buildList {
                    add(Command.PausePlayers)
                    if (wasDucked) add(Command.SetDucked(false))
                }
            }
            FocusChange.LOSS_TRANSIENT_CAN_DUCK -> {
                if (phase != Phase.FOCUSED || ducked) {
                    emptyList()
                } else {
                    ducked = true
                    listOf(Command.SetDucked(true))
                }
            }
            FocusChange.LOSS -> {
                val wasDucked = ducked
                phase = Phase.IDLE
                playbackRequested = false
                ducked = false
                buildList {
                    add(Command.PausePlayers)
                    if (wasDucked) add(Command.SetDucked(false))
                    add(Command.AbandonFocus)
                }
            }
        }
    }

    /**
     * User pause/stop clears playback intent and abandons any granted or delayed focus request.
     * A stale focus-gain callback after this call cannot restart playback.
     */
    fun pause(): List<Command> {
        val shouldAbandon = phase != Phase.IDLE
        val wasDucked = ducked
        phase = Phase.IDLE
        playbackRequested = false
        ducked = false
        return buildList {
            add(Command.PausePlayers)
            if (wasDucked) add(Command.SetDucked(false))
            if (shouldAbandon) add(Command.AbandonFocus)
        }
    }

    fun stop(): List<Command> = pause()
}
