package com.example.videoalarm.trial

import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class ClockLinkTest {
    private val wall = 86_279_999L
    private val target = nextClockMinute(wall)
    private fun linked(offset: Long = 0L) = TrialState.new(-7, 0, wall, 1000, target, offset)

    @Test fun wrapsAtMidnightAndAllowsTimeToSave() {
        assertEquals("00:00:00", clockLabel(target, ZoneOffset.UTC))
        assertEquals(120001L, target - wall)
        assertEquals(180000L, nextClockMinute(60000) - 60000)
        assertEquals(121, linked().remaining(1000))
    }

    @Test fun simultaneousUsesBothClocksAndOneToken() {
        val state = linked()
        assertTrue(state.linked && state.waiting(1000))
        assertEquals(target, state.dueWall)
        assertTrue(state.due(-7, target, 121001))
        assertFalse(state.due(-8, target, 121001))
        assertFalse(state.copy(stage = TrialStage.REQUESTED).due(-7, target + 2000, 123001))
        assertFalse(TrialState().due(-7, target, 121001))
    }

    @Test fun staggerOnlyDelaysVideo() {
        val state = linked(5000)
        assertEquals(target, state.clockAt)
        assertEquals("00:00:05", clockLabel(state.dueWall, ZoneOffset.UTC))
        assertFalse(state.due(-7, target, 121001))
        assertTrue(state.due(-7, target+5000, 126001))
    }

    @Test fun rejectsLateOrMalformedRequests() {
        assertTrue(runCatching { linked(10000) }.isFailure)
        assertTrue(runCatching { TrialState.new(-7, 0, wall, 1000, target + 1) }.isFailure)
        assertTrue(runCatching { TrialState.new(-7, 0, target - 500, 1000, target) }.isFailure)
        assertTrue(runCatching { TrialState.new(-7, 0, wall, 1000, 0, 5000) }.isFailure)
    }

    @Test fun simpleTrialUnaffected() {
        val state = TrialState.new(-7, 0, wall, 1000)
        assertFalse(state.linked)
        assertEquals(30, state.remaining(1000))
        assertTrue(state.due(-7, wall + 30000, 31000))
    }

    @Test fun manualWakeIsNotConfirmed() {
        val state = linked().copy(locked = true, stage = TrialStage.AUTO_PLAY, feedback = Feedback.BOTH)
        assertFalse(state.confirmed())
        assertFalse(state.copy(clockResult = ClockResult.SILENT).confirmed())
        assertTrue(state.copy(clockResult = ClockResult.WOKE).confirmed())
    }
}
