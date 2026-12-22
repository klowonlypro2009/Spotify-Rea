package dev.spotifyrea.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeTransitionMachineTest {

    private fun request(
        enabled: Boolean = true,
        queueSize: Int = 4,
        currentIndex: Int = 1,
        nextIndex: Int = 2,
        currentDurationMs: Long? = 20_000L,
        nextDurationMs: Long? = 18_000L,
        configuredDurationMs: Long = 4_000L
    ) = CrossfadePolicy.Request(
        enabled = enabled,
        configuredDurationMs = configuredDurationMs,
        queueSize = queueSize,
        currentIndex = currentIndex,
        nextIndex = nextIndex,
        currentDurationMs = currentDurationMs,
        nextDurationMs = nextDurationMs
    )

    private fun armReady(
        machine: CrossfadeTransitionMachine,
        queueRevision: Long = 10L
    ): Long {
        val command = machine.arm(
            request = request(),
            queueRevision = queueRevision,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        ).single() as CrossfadeTransitionMachine.Command.PrepareIncoming
        assertTrue(machine.onIncomingPrepared(command.transitionId, "next-track", queueRevision))
        return command.transitionId
    }

    private fun armFading(
        machine: CrossfadeTransitionMachine,
        queueRevision: Long = 10L
    ): Long {
        val transitionId = armReady(machine, queueRevision)
        val seek = machine.onPosition(16_000L, queueRevision, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(transitionId)
            ),
            machine.onIncomingSeekCompleted(
                transitionId = transitionId,
                seekRequestId = seek.seekRequestId,
                mediaId = "next-track",
                queueRevision = queueRevision,
                currentMediaId = "current-track",
                incomingPositionMs = 0L,
                activePositionMs = 16_000L
            )
        )
        return transitionId
    }


    @Test
    fun armPreparedEntersReadyWithoutRequestingPreparationAgain() {
        val machine = CrossfadeTransitionMachine()

        val transitionId = machine.armPrepared(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        )!!

        assertEquals(1L, transitionId)
        assertEquals(CrossfadeTransitionMachine.Phase.READY, machine.snapshot.phase)
        assertEquals("current-track", machine.snapshot.currentMediaId)
        assertEquals("next-track", machine.snapshot.nextMediaId)
        assertEquals(0f, machine.snapshot.progress, 0.00001f)

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(
                    transitionId,
                    enabled = true
                ),
                CrossfadeTransitionMachine.Command.SeekIncoming(
                    transitionId,
                    seekRequestId = 1L,
                    positionMs = 0L
                )
            ),
            machine.onPosition(16_000L, 10L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.SEEKING, machine.snapshot.phase)
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(transitionId)
            ),
            machine.onIncomingSeekCompleted(
                transitionId,
                seekRequestId = 1L,
                mediaId = "next-track",
                queueRevision = 10L,
                currentMediaId = "current-track",
                incomingPositionMs = 0L,
                activePositionMs = 16_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.FADING, machine.snapshot.phase)
    }

    @Test
    fun armPreparedUsesTheMeasuredNextTrackDurationToClampTheWindow() {
        val machine = CrossfadeTransitionMachine()
        val measuredRequest = request(
            currentDurationMs = 20_000L,
            nextDurationMs = 6_000L,
            configuredDurationMs = 10_000L
        )
        val id = machine.armPrepared(
            measuredRequest,
            queueRevision = 10L,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        )!!

        // The next item is only 6 seconds, so the overlap is clamped to 3 seconds.
        assertTrue(machine.onPosition(16_999L, 10L, "current-track").isEmpty())
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = true),
                CrossfadeTransitionMachine.Command.SeekIncoming(id, 1L, 0L)
            ),
            machine.onPosition(17_000L, 10L, "current-track")
        )
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(id)
            ),
            machine.onIncomingSeekCompleted(
                id, 1L, "next-track", 10L, "current-track", 0L, 17_000L
            )
        )
    }

    @Test
    fun armPreparedRejectsUnknownNextDurationInsteadOfGuessing() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request = request(nextDurationMs = null),
            queueRevision = 10L,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        )

        assertEquals(null, id)
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
        assertEquals(0f, machine.snapshot.progress, 0.00001f)
    }

    @Test(expected = IllegalStateException::class)
    fun armPreparedCannotOverwriteAnUnfinishedTransition() {
        val machine = CrossfadeTransitionMachine()
        machine.arm(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        )

        machine.armPrepared(
            request = request(currentIndex = 2, nextIndex = 3),
            queueRevision = 11L,
            currentMediaId = "next-track",
            nextMediaId = "third-track"
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun armPreparedRejectsAmbiguousCurrentAndNextMediaIds() {
        CrossfadeTransitionMachine().armPrepared(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "same-track",
            nextMediaId = "same-track"
        )
    }

    @Test
    fun armRequestsTheTraversalSelectedNextEntry() {
        val machine = CrossfadeTransitionMachine()

        val commands = machine.arm(
            request = request(currentIndex = 3, nextIndex = 0),
            queueRevision = 5L,
            currentMediaId = "last-track",
            nextMediaId = "first-track"
        )

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.PrepareIncoming(
                    transitionId = 1L,
                    mediaId = "first-track",
                    queueIndex = 0
                )
            ),
            commands
        )
        assertEquals(CrossfadeTransitionMachine.Phase.PREPARING, machine.snapshot.phase)
    }

    @Test
    fun ineligibleTransitionDoesNotRequestPreparation() {
        val machine = CrossfadeTransitionMachine()

        assertTrue(
            machine.arm(
                request = request(enabled = false),
                queueRevision = 1L,
                currentMediaId = "a",
                nextMediaId = "b"
            ).isEmpty()
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeQueueRevisionIsRejected() {
        CrossfadeTransitionMachine().arm(
            request = request(),
            queueRevision = -1L,
            currentMediaId = "a",
            nextMediaId = "b"
        )
    }

    @Test
    fun staleOrMismatchedIncomingReadyCallbacksAreIgnored() {
        val machine = CrossfadeTransitionMachine()
        val prepare = machine.arm(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "a",
            nextMediaId = "b"
        ).single() as CrossfadeTransitionMachine.Command.PrepareIncoming

        assertFalse(machine.onIncomingPrepared(prepare.transitionId + 1, "b", 10L))
        assertFalse(machine.onIncomingPrepared(prepare.transitionId, "wrong-track", 10L))
        assertFalse(machine.onIncomingPrepared(prepare.transitionId, "b", 11L))
        assertEquals(CrossfadeTransitionMachine.Phase.PREPARING, machine.snapshot.phase)
        assertTrue(machine.onIncomingPrepared(prepare.transitionId, "b", 10L))
        assertEquals(CrossfadeTransitionMachine.Phase.READY, machine.snapshot.phase)
    }

    @Test
    fun transitionWaitsForWindowStartAndIncomingReadiness() {
        val machine = CrossfadeTransitionMachine()
        armReady(machine)

        // Current track is 20 s, overlap is 4 s, so the fade starts at 16 s.
        assertTrue(machine.onPosition(15_999L, 10L, "current-track").isEmpty())
        assertEquals(CrossfadeTransitionMachine.Phase.READY, machine.snapshot.phase)
    }

    @Test
    fun enteringWindowStartsIncomingAtOutgoingFullGain() {
        val machine = CrossfadeTransitionMachine()
        val id = armReady(machine)

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = true),
                CrossfadeTransitionMachine.Command.SeekIncoming(id, 1L, 0L)
            ),
            machine.onPosition(16_000L, 10L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.SEEKING, machine.snapshot.phase)
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(id)
            ),
            machine.onIncomingSeekCompleted(
                id, 1L, "next-track", 10L, "current-track", 0L, 16_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.FADING, machine.snapshot.phase)
    }


    @Test
    fun lateIncomingReadinessSeeksToTheElapsedOverlapOffset() {
        val machine = CrossfadeTransitionMachine()
        val prepare = machine.arm(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        ).single() as CrossfadeTransitionMachine.Command.PrepareIncoming
        assertTrue(machine.onIncomingPrepared(prepare.transitionId, "next-track", 10L))

        val gains = CrossfadeGainPolicy.at(0.5f)
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(
                    prepare.transitionId,
                    enabled = true
                ),
                CrossfadeTransitionMachine.Command.SeekIncoming(
                    prepare.transitionId,
                    seekRequestId = 1L,
                    positionMs = 2_000L
                )
            ),
            machine.onPosition(18_000L, 10L, "current-track")
        )
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = prepare.transitionId,
                    outgoing = gains.outgoing,
                    incoming = gains.incoming,
                    progress = 0.5f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(prepare.transitionId)
            ),
            machine.onIncomingSeekCompleted(
                transitionId = prepare.transitionId,
                seekRequestId = 1L,
                mediaId = "next-track",
                queueRevision = 10L,
                currentMediaId = "current-track",
                incomingPositionMs = 2_000L,
                activePositionMs = 18_000L
            )
        )
        assertEquals(0.5f, machine.snapshot.progress, 0.00001f)
    }

    @Test
    fun staleIncomingSeekCallbacksCannotStartTheIncomingPlayer() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertTrue(machine.onIncomingSeekCompleted(
            id + 1L, seek.seekRequestId, "next-track", 10L,
            "current-track", 0L, 16_000L
        ).isEmpty())
        assertTrue(machine.onIncomingSeekCompleted(
            id, seek.seekRequestId + 1L, "next-track", 10L,
            "current-track", 0L, 16_000L
        ).isEmpty())
        assertTrue(machine.onIncomingSeekCompleted(
            id, seek.seekRequestId, "wrong-next", 10L,
            "current-track", 0L, 16_000L
        ).isEmpty())
        assertEquals(CrossfadeTransitionMachine.Phase.SEEKING, machine.snapshot.phase)

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(id)
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "current-track", 0L, 16_000L
            )
        )
    }

    @Test
    fun activeQueueGenerationChangeDuringSeekAcknowledgementCancelsAndReleasesHold() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 11L,
                "current-track", 0L, 16_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun activeMediaIdChangeDuringSeekAcknowledgementCancelsAndReleasesHold() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "different-current-track", 0L, 16_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun staleOutgoingPositionAtSeekCompletionCancelsInsteadOfStartingMisalignedAudio() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming
        assertTrue(machine.onPosition(16_500L, 10L, "current-track").isEmpty())

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "current-track", 0L, 16_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun advancingOutgoingDuringSeekRequestsAnewAlignedSeekBeforeStarting() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val firstSeek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertTrue(machine.onPosition(18_500L, 10L, "current-track").isEmpty())
        val secondSeek = CrossfadeTransitionMachine.Command.SeekIncoming(
            id, firstSeek.seekRequestId + 1L, 2_500L
        )
        assertEquals(
            listOf(secondSeek),
            machine.onIncomingSeekCompleted(
                id, firstSeek.seekRequestId, "next-track", 10L,
                "current-track", 0L, 18_500L
            )
        )

        // Completion from the superseded seek is stale and cannot start audio.
        assertTrue(machine.onIncomingSeekCompleted(
            id, firstSeek.seekRequestId, "next-track", 10L,
            "current-track", 0L, 18_500L
        ).isEmpty())

        val gains = CrossfadeGainPolicy.at(0.625f)
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, gains.outgoing, gains.incoming, 0.625f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(id)
            ),
            machine.onIncomingSeekCompleted(
                id, secondSeek.seekRequestId, "next-track", 10L,
                "current-track", 2_500L, 18_500L
            )
        )
        assertEquals(0.625f, machine.snapshot.progress, 0.00001f)
    }

    @Test
    fun repeatedSeekMisalignmentCancelsAfterTheBoundedRetryCount() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        var seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        repeat(2) {
            val nextSeek = machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "current-track", incomingPositionMs = 1_000L, activePositionMs = 16_000L
            ).single() as CrossfadeTransitionMachine.Command.SeekIncoming
            seek = nextSeek
        }

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "current-track", incomingPositionMs = 1_000L, activePositionMs = 16_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun seekAlignmentWithinToleranceStartsAtTheCurrentOutgoingProgress() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.StartIncoming(id)
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "current-track", incomingPositionMs = 80L, activePositionMs = 16_000L
            )
        )
    }

    @Test
    fun seekCompletionAfterWindowEndCancelsInsteadOfStartingAtAnInstantaneousFade() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onIncomingSeekCompleted(
                id, seek.seekRequestId, "next-track", 10L,
                "current-track", incomingPositionMs = 4_000L, activePositionMs = 20_000L
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun reachingTheOverlapBoundaryWhileStandbySeeksCancelsAndReleasesTheHold() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        machine.onPosition(16_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onPosition(20_000L, 10L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun pauseDuringIncomingSeekCancelsPendingStartAndReleasesTheHold() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        val seek = machine.onPosition(16_000L, 10L, "current-track")
            .single { it is CrossfadeTransitionMachine.Command.SeekIncoming }
            as CrossfadeTransitionMachine.Command.SeekIncoming

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.pause()
        )
        assertTrue(machine.onIncomingSeekCompleted(
            id, seek.seekRequestId, "next-track", 10L,
            "current-track", 0L, 16_000L
        ).isEmpty())
    }

    @Test
    fun backwardsSeekWhileStandbySeekIsInFlightCancelsTheTransition() {
        val machine = CrossfadeTransitionMachine()
        val id = machine.armPrepared(
            request(), 10L, "current-track", "next-track"
        )!!
        machine.onPosition(16_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    id, outgoing = 1f, incoming = 0f, progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onPosition(15_500L, 10L, "current-track")
        )
    }

    @Test
    fun incomingSourceReadyAfterWindowEndsIsCancelledNotInstantlyPromoted() {
        val machine = CrossfadeTransitionMachine()
        val prepare = machine.arm(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "current-track",
            nextMediaId = "next-track"
        ).single() as CrossfadeTransitionMachine.Command.PrepareIncoming
        assertTrue(machine.onIncomingPrepared(prepare.transitionId, "next-track", 10L))

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.CancelIncoming(
                    prepare.transitionId,
                    "next-track"
                )
            ),
            machine.onPosition(20_000L, 10L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun midpointUsesTheEqualPowerGainPolicy() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")

        val gains = CrossfadeGainPolicy.at(0.5f)
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = gains.outgoing,
                    incoming = gains.incoming,
                    progress = 0.5f
                )
            ),
            machine.onPosition(18_000L, 10L, "current-track")
        )
        assertEquals(0.5f, machine.snapshot.progress, 0.00001f)
    }

    @Test
    fun endOfWindowPromotesIncomingAndReleasesOutgoingExactlyOnce() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = 0f,
                    incoming = 1f,
                    progress = 1f
                ),
                CrossfadeTransitionMachine.Command.PromoteIncoming(
                    transitionId = id,
                    mediaId = "next-track",
                    queueIndex = 2
                ),
                CrossfadeTransitionMachine.Command.ReleaseOutgoing(id)
            ),
            machine.onPosition(20_000L, 10L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.COMPLETED, machine.snapshot.phase)
        assertTrue(machine.onPosition(20_100L, 10L, "current-track").isEmpty())
    }

    @Test
    fun pauseFreezesTheProgressAndResumeRestoresTheSameGains() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")
        machine.onPosition(18_000L, 10L, "current-track")

        assertEquals(
            listOf(CrossfadeTransitionMachine.Command.PauseBoth(id)),
            machine.pause()
        )
        assertTrue(machine.onPosition(19_000L, 10L, "current-track").isEmpty())
        assertEquals(0.5f, machine.snapshot.progress, 0.00001f)

        val gains = CrossfadeGainPolicy.at(0.5f)
        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = gains.outgoing,
                    incoming = gains.incoming,
                    progress = 0.5f
                ),
                CrossfadeTransitionMachine.Command.ResumeBoth(id)
            ),
            machine.resume()
        )
        assertEquals(CrossfadeTransitionMachine.Phase.FADING, machine.snapshot.phase)
    }

    @Test
    fun queueRevisionChangeCancelsTheIncomingSource() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")
        machine.onPosition(17_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onPosition(17_500L, 11L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }


    @Test
    fun currentTrackChangeCancelsEvenWhenQueueRevisionIsUnchanged() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")
        machine.onPosition(17_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onPosition(500L, 10L, "different-current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun backwardSeekDuringOverlapCancelsInsteadOfReversingTheHandoff() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")
        machine.onPosition(18_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.onPosition(17_000L, 10L, "current-track")
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun explicitCancellationRestoresOutgoingGainAndDropsPreparedNextItem() {
        val machine = CrossfadeTransitionMachine()
        val id = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = id,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(id, enabled = false),
                CrossfadeTransitionMachine.Command.CancelIncoming(id, "next-track")
            ),
            machine.cancel()
        )
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }

    @Test
    fun rearmingCancelsTheOldPreloadBeforeRequestingTheNewOne() {
        val machine = CrossfadeTransitionMachine()
        val old = machine.arm(
            request = request(),
            queueRevision = 1L,
            currentMediaId = "a",
            nextMediaId = "b"
        ).single() as CrossfadeTransitionMachine.Command.PrepareIncoming

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.CancelIncoming(old.transitionId, "b"),
                CrossfadeTransitionMachine.Command.PrepareIncoming(
                    transitionId = old.transitionId + 1L,
                    mediaId = "c",
                    queueIndex = 3
                )
            ),
            machine.arm(
                request = request(currentIndex = 2, nextIndex = 3),
                queueRevision = 2L,
                currentMediaId = "b",
                nextMediaId = "c"
            )
        )
    }


    @Test
    fun rearmingDuringOverlapReleasesTheOutgoingBoundaryHoldFirst() {
        val machine = CrossfadeTransitionMachine()
        val old = armFading(machine)
        machine.onPosition(16_000L, 10L, "current-track")

        assertEquals(
            listOf(
                CrossfadeTransitionMachine.Command.SetGains(
                    transitionId = old,
                    outgoing = 1f,
                    incoming = 0f,
                    progress = 0f
                ),
                CrossfadeTransitionMachine.Command.SetOutgoingPauseAtEnd(
                    old,
                    enabled = false
                ),
                CrossfadeTransitionMachine.Command.CancelIncoming(old, "next-track"),
                CrossfadeTransitionMachine.Command.PrepareIncoming(
                    transitionId = old + 1L,
                    mediaId = "third-track",
                    queueIndex = 3
                )
            ),
            machine.arm(
                request = request(currentIndex = 2, nextIndex = 3),
                queueRevision = 11L,
                currentMediaId = "next-track",
                nextMediaId = "third-track"
            )
        )
        assertEquals(CrossfadeTransitionMachine.Phase.PREPARING, machine.snapshot.phase)
    }

    @Test
    fun staleReadinessAfterCancellationCannotRestartTheTransition() {
        val machine = CrossfadeTransitionMachine()
        val prepare = machine.arm(
            request = request(),
            queueRevision = 10L,
            currentMediaId = "a",
            nextMediaId = "b"
        ).single() as CrossfadeTransitionMachine.Command.PrepareIncoming
        machine.cancel()

        assertFalse(machine.onIncomingPrepared(prepare.transitionId, "b", 10L))
        assertEquals(CrossfadeTransitionMachine.Phase.IDLE, machine.snapshot.phase)
    }
}
