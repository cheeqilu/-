package com.example.videoalarm.trial

import org.junit.Assert.*
import org.junit.Test

class TrialStateTest {
    private val waiting = TrialState.new(-77, 0, 100_000, 3_000)

    @Test fun deadlineIsThirtySecondsAndCountdownDoesNotRoundDown() {
        assertEquals(130_000L, waiting.dueWall)
        assertEquals(33_000L, waiting.dueElapsed)
        assertEquals(30, waiting.remaining(3_001))
        assertEquals(1, waiting.remaining(32_999))
        assertEquals(0, waiting.remaining(33_001))
        assertTrue(waiting.waiting(3_000))
    }

    @Test fun rejectRealAlarmIdsAndInvalidSources() {
        for (token in listOf(-1L, 0L, 1L, Long.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { TrialState.new(token, 0, 0, 0) }
        }
        assertThrows(IllegalArgumentException::class.java) { TrialState.new(-2, -5, 0, 0) }
        assertEquals(55L, TrialState.new(-5, 55, 0, 0).source)
    }

    @Test fun cancelledReplacedAndDuplicateBroadcastsCannotTrigger() {
        assertTrue(waiting.due(-77, 130_000, 33_000))
        assertFalse(TrialState().due(-77, 130_000, 33_000))
        assertFalse(waiting.due(-78, 130_000, 33_000))
        assertFalse(waiting.copy(stage = TrialStage.REQUESTED).due(-77, 130_000, 33_000))
        assertFalse(waiting.copy(feedback = Feedback.NO_ALERT).due(-77, 130_000, 33_000))
    }

    @Test fun rejectClockChangesRebootsAndLateDelivery() {
        assertFalse(waiting.due(-77, 130_000, 1_000))
        assertFalse(waiting.due(-77, 120_000, 33_000))
        assertFalse(waiting.due(-77, 190_001, 93_001))
        assertFalse(waiting.due(-77, 131_000, 93_001))
    }

    @Test fun onlyCurrentDeliveredTrialCanPlay() {
        val sent = waiting.copy(stage = TrialStage.REQUESTED)
        assertTrue(sent.playable(-77, 33_000))
        assertFalse(waiting.playable(-77, 33_000))
        assertFalse(sent.playable(-75, 33_000))
        assertFalse(sent.playable(-77, 400_000))
        assertFalse(sent.copy(feedback = Feedback.BOTH).playable(-77, 33_000))
        assertFalse(sent.copy(stage = TrialStage.BLOCKED).playable(-77, 33_000))
    }

    @Test fun bothInitialAndCurrentConsentRequired() {
        assertFalse(waiting.fullScreenAllowed(true))
        assertFalse(waiting.copy(allowVideo = true).fullScreenAllowed(false))
        assertTrue(waiting.copy(allowVideo = true).fullScreenAllowed(true))
    }

    @Test fun onlyUserConfirmedLockedAutoplayPasses() {
        val confirmed = waiting.copy(locked = true, stage = TrialStage.AUTO_PLAY, feedback = Feedback.BOTH)
        assertTrue(confirmed.confirmed())
        assertFalse(confirmed.copy(feedback = Feedback.NONE).confirmed())
        assertFalse(confirmed.copy(stage = TrialStage.MANUAL_PLAY).confirmed())
        assertFalse(confirmed.copy(stage = TrialStage.UNLOCKED_PLAY).confirmed())
        assertFalse(confirmed.copy(locked = false).confirmed())
        assertFalse(confirmed.copy(feedback = Feedback.VIDEO_ONLY).confirmed())
    }
}
