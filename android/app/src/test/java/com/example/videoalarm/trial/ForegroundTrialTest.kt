package com.example.videoalarm.trial

import org.junit.Assert.*
import org.junit.Test

class ForegroundTrialTest {
    private val state = TrialState.new(-17, 0, 100000, 5000, foreground = true)

    @Test fun onlyExplicitShortTrialStartsTimer() {
        assertTrue(state.canStartTimer(-17, 5000))
        assertFalse(state.canStartTimer(-18, 5000))
        assertFalse(state.canStartTimer(-17, 35000))
        assertFalse(state.copy(foreground = false).canStartTimer(-17, 5000))
        assertThrows(IllegalArgumentException::class.java) {
            TrialState.new(-17, 0, 100000, 5000, 240000, foreground = true)
        }
    }

    @Test fun timerHasFiniteWindow() {
        assertEquals(40000L, TrialState.DELAY + TrialState.OBSERVE)
        assertFalse(state.timerDue(-17, 129999, 34999))
        assertTrue(state.timerDue(-17, 130000, 35000))
        assertFalse(state.timerDue(-17, 140000, 45000))
        assertFalse(state.timerDue(-17, 100000, 35000))
    }

    @Test fun winnerAndCancellationInvalidateOtherTrigger() {
        val sent = state.copy(stage = TrialStage.REQUESTED)
        assertFalse(sent.timerDue(-17, 130000, 35000))
        assertFalse(sent.due(-17, 130000, 35000))
        assertFalse(TrialState().timerDue(-17, 130000, 35000))
        assertFalse(state.copy(token = -20).timerDue(-17, 130000, 35000))
        assertFalse(state.copy(feedback = Feedback.NO_ALERT).timerDue(-17, 130000, 35000))
    }

    @Test fun manualWakeCannotPassFromPlayerAlone() {
        val shown = state.copy(locked = true, stage = TrialStage.AUTO_PLAY, feedback = Feedback.AFTER_WAKE)
        assertFalse(shown.confirmed())
        assertTrue(shown.copy(feedback = Feedback.BOTH).confirmed())
    }
}
