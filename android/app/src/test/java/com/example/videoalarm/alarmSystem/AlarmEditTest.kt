package com.example.videoalarm.alarmSystem

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class AlarmEditTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()
    private val now = ms("2026-12-21T02:00:23Z") // Monday, 10:00 local
    private val today = ms("2026-12-21T00:00:00Z")
    private val tomorrow = today + 86_400_000L
    private val expired = AlarmTiming(LocalTime.of(7, 30), List(7) { false }, today - 86_400_000L)

    @Test fun expiredCanRingLaterTodayWithoutMutatingOriginal() {
        val draft = expired.withEditedTime(11, 15, expired.initialEditDate(now, zone), now, zone)
        assertEquals(today, draft.utcDateMillis)
        assertEquals(ms("2026-12-21T03:15:00Z"), draft.nextAfter(now, zone))
        assertNull(expired.nextAfter(now, zone))
        assertEquals(LocalTime.of(7, 30), expired.time)
    }

    @Test fun sameOrEarlierMinuteRollsToTomorrow() {
        for (minute in listOf(0, 30)) {
            val draft = expired.withEditedTime(if (minute == 0) 10 else 7, minute, null, now, zone)
            assertEquals(tomorrow, draft.utcDateMillis)
        }
    }

    @Test fun explicitPastTimeCannotBeSaved() {
        assertNull(expired.withEditedTime(9, 59, today, now, zone).nextAfter(now, zone))
    }

    @Test fun futureDateIsKeptUntilReset() {
        val later = expired.copy(utcDateMillis = tomorrow)
        assertEquals(tomorrow, later.withEditedTime(15, 20, later.initialEditDate(now, zone), now, zone).utcDateMillis)
        assertEquals(today, later.withEditedTime(15, 20, null, now, zone).utcDateMillis)
    }

    @Test fun weekdaySelectionSurvivesRetiming() {
        val weekly = expired.copy(weekdays = List(7) { it == 1 || it == 3 }, utcDateMillis = null)
        val changed = weekly.withEditedTime(8, 0, tomorrow, now, zone)
        assertEquals(weekly.weekdays, changed.weekdays)
        assertNull(changed.utcDateMillis)
        assertEquals(ms("2026-12-23T00:00:00Z"), changed.nextAfter(now, zone))
    }

    @Test fun obsoleteAlarmCannotConsumeReplacement() {
        val past = expired.copy(utcDateMillis = today, time = LocalTime.of(10, 0))
        val oldTrigger = ms("2026-12-21T02:00:00Z")
        assertTrue(past.isDue(oldTrigger, now, zone))
        val replacement = past.withEditedTime(10, 2, past.initialEditDate(now, zone), now, zone)
        assertFalse(replacement.isDue(oldTrigger, now, zone))
        val next = replacement.nextAfter(now, zone)!!
        assertTrue(replacement.isDue(next, next, zone))
        assertNull(replacement.nextAfter(next, zone))
    }

    @Test fun localMidnightCrossesYearWithoutUtcDateDrift() {
        val late = ms("2026-12-31T15:59:50Z")
        val updated = expired.withEditedTime(0, 1, null, late, zone)
        assertEquals(ms("2027-01-01T00:00:00Z"), updated.utcDateMillis)
        assertEquals(ms("2026-12-31T16:01:00Z"), updated.nextAfter(late, zone))
    }
}
