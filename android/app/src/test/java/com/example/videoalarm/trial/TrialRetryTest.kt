package com.example.videoalarm.trial

import org.junit.Assert.*
import org.junit.Test

class TrialRetryTest {
    private val single = TrialState.new(-2, 0, 0, 4000)
    private val link = TrialState.new(-3, 0, 0, 4000, 180000, 5000)

    @Test fun pendingPreventsDuplicateAndCancelRestoresEntry() {
        for (s in listOf(single, link)) {
            assertTrue(s.pending(4000))
            assertTrue(s.pending(s.dueElapsed + 4999))
            assertFalse(s.needsFeedback(4000))
        }
        assertFalse(TrialState().pending(4000))
        assertFalse(TrialState().needsFeedback(4000))
    }

    @Test fun optionalFeedbackNeverBlocksRetryEvenAfterReopening() {
        for (s in listOf(single, link)) {
            for (stage in TrialStage.entries - TrialStage.WAITING - TrialStage.IDLE) {
                val previous = s.copy(stage = stage)
                assertFalse(previous.pending(s.dueElapsed))
                assertTrue(previous.needsFeedback(s.dueElapsed))
                assertFalse(previous.copy(feedback = Feedback.NO_ALERT).needsFeedback(s.dueElapsed))
            }
        }
    }

    @Test fun overdueTrialCanBeReplacedEvenIfOldBroadcastIsStillValid() {
        val now = link.dueElapsed + 5000
        assertTrue(link.waiting(now))
        assertFalse(link.pending(now))
        assertTrue(link.needsFeedback(now))
        val next = TrialState.new(-4, 0, link.dueWall + 5000, now, 360000)
        assertFalse(next.matches(link.token))
        assertFalse(next.due(link.token, next.dueWall, next.dueElapsed))
        assertTrue(next.due(next.token, next.dueWall, next.dueElapsed))
    }

    @Test fun partiallyAnsweredLinkCanBeRetried() {
        val s = link.copy(stage = TrialStage.REQUESTED, clockResult = ClockResult.WOKE)
        assertFalse(s.pending(s.dueElapsed))
        assertTrue(s.needsFeedback(s.dueElapsed))
        assertNotEquals(s.modeName, single.modeName)
    }
}
