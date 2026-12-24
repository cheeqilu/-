package com.example.videoalarm.trial

import android.provider.AlarmClock
import org.junit.Assert.*
import org.junit.Test

class QuietLinkTest {
    private val quiet = TrialState.new(-10, 0, 0, 50, clockAt = 120000, quietClock = true)
    private val audible = TrialState.new(-11, 0, 0, 50, clockAt = 120000)
    private fun TrialState.request() = clockRequest()

    @Test fun sameTimeOnlyOneExplicitSilentRequest() {
        val request = requireNotNull(quiet.request())
        val extras = request.setExtras(0, 2)
        assertEquals(0, extras[AlarmClock.EXTRA_HOUR])
        assertEquals(2, extras[AlarmClock.EXTRA_MINUTES])
        assertEquals("silent", extras[AlarmClock.EXTRA_RINGTONE])
        assertEquals(true, extras[AlarmClock.EXTRA_VIBRATE])
        val normal = requireNotNull(audible.request()).setExtras(0, 2)
        assertNull(normal[AlarmClock.EXTRA_RINGTONE])
        assertNull(normal[AlarmClock.EXTRA_VIBRATE])
        assertEquals(audible.dueWall, quiet.dueWall)
        assertEquals(audible.dueElapsed, quiet.dueElapsed)
        assertNotEquals(audible.request()?.label, request.label)
    }

    @Test fun onlyLinkedActiveTrialMayAskClock() {
        assertNull(TrialState.new(-4, 0, 0, 0).request())
        assertNull(TrialState.new(-5, 0, 0, 0, foreground = true).request())
        assertNull(quiet.copy(feedback = Feedback.AFTER_WAKE).request())
        assertNull(quiet.copy(stage = TrialStage.REQUESTED).request())
        assertThrows(IllegalArgumentException::class.java) { TrialState.new(-7, 0, 0, 0, quietClock = true) }
    }

    @Test fun quietSuccessRequiresNoClockSoundAndAutomaticVideo() {
        val success = quiet.copy(locked = true, stage = TrialStage.AUTO_PLAY, feedback = Feedback.BOTH,
            clockResult = ClockResult.WOKE_QUIET)
        assertTrue(success.confirmed())
        assertFalse(success.copy(clockResult = ClockResult.WOKE).confirmed())
        assertFalse(success.copy(feedback = Feedback.AFTER_WAKE).confirmed())
        assertFalse(success.copy(stage = TrialStage.MANUAL_PLAY).confirmed())
        assertFalse(success.copy(quietClock = false).confirmed())
    }

    @Test fun staggeringChangesOnlyVideoDeadline() {
        val other = TrialState.new(-10, 0, 0, 50, 120000, 5000, quietClock = true)
        assertEquals(quiet.clockAt, other.clockAt)
        assertEquals(quiet.request()?.vibrateOnly, other.request()?.vibrateOnly)
        assertEquals(quiet.dueWall + 5000, other.dueWall)
    }
}
