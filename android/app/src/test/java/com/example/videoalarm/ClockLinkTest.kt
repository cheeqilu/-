package com.example.videoalarm

import android.provider.AlarmClock
import com.example.videoalarm.trial.TrialState
import com.example.videoalarm.trial.TrialStage
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class ClockLinkTest {
    private val link = ClockLink.create(12, 60000)

    @Test fun dismissOnlyTheLabelActuallySentToClock() {
        val set = link.setExtras(0, 1)
        val stop = requireNotNull(link.dismissExtras(12, 60000))
        assertEquals(2, stop.size)
        assertEquals(AlarmClock.ALARM_SEARCH_MODE_LABEL, stop[AlarmClock.EXTRA_ALARM_SEARCH_MODE])
        assertEquals(set[AlarmClock.EXTRA_MESSAGE], stop[AlarmClock.EXTRA_MESSAGE])
        assertEquals(false, set[AlarmClock.EXTRA_SKIP_UI])
        assertEquals(true, set[AlarmClock.EXTRA_VIBRATE])
        assertEquals(AlarmClock.VALUE_RINGTONE_SILENT, set[AlarmClock.EXTRA_RINGTONE])
        assertFalse(set.containsKey(AlarmClock.EXTRA_DAYS))
    }

    @Test fun wrongIdOldOrFutureOccurrenceNeverDismiss() {
        assertNull(link.dismissExtras(13, 60000))
        assertNull(link.dismissExtras(12, 120000))
        assertNull(link.dismissExtras(12, 0))
        assertNull(link.copy(label = "").dismissExtras(12, 60000))
        assertNull(link.copy(label = "VA").dismissExtras(12, 60000))
        assertNotEquals(link.label, ClockLink.create(12, 60000).label)
    }

    @Test fun closedPlaybackRejectsAllRedeliveryAndRetainsFeedback() {
        val prior = TrialState.new(-7, 0, 0, 500, clockAt = 120000, quietClock = true)
        val closed = prior.copy(stage = TrialStage.AUTO_PLAY, closed = true)
        assertFalse(closed.matches(-7))
        assertFalse(closed.playable(-7, 120600))
        assertFalse(closed.due(-7, 120000, 120500))
        assertTrue(closed.needsFeedback(120600))
        assertTrue(closed.acceptsFeedback(-7))
        assertFalse(closed.acceptsFeedback(-8))
    }

    @Test fun pairOnlyNextClockTimeIncludingMidnight() {
        val now = 86340000L
        assertTrue(isNextClockOccurrence(86400000, now, ZoneOffset.UTC))
        assertFalse(isNextClockOccurrence(86400000, now+31000, ZoneOffset.UTC))
        assertFalse(isNextClockOccurrence(2 * 86400000L, now, ZoneOffset.UTC))
        assertFalse(isNextClockOccurrence(86400001, now, ZoneOffset.UTC))
    }

    @Test fun avoidAmbiguousClockTime() {
        val target = Instant.parse("2026-11-01T05:30:00Z").toEpochMilli()
        assertFalse(isNextClockOccurrence(target, target-600000, ZoneId.of("America/New_York")))
    }
}
