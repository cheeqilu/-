package com.example.videoalarm.alarmSystem

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTimingTest {
    private val utc = ZoneOffset.UTC
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val losAngeles = ZoneId.of("America/Los_Angeles")
    private val noDays = List(7) { false }
    private val seven = LocalTime.of(7, 0)

    private fun instant(value: String) = Instant.parse(value).toEpochMilli()

    @Test fun datePickerRepresentsTheSameCalendarDayInBothHemispheres() {
        val alarm = AlarmTiming(seven, noDays, instant("2026-01-08T00:00:00Z"))
        val before = instant("2026-01-07T22:00:00Z")
        assertEquals(instant("2026-01-07T23:00:00Z"), alarm.nextAfter(before, shanghai))
        assertEquals(instant("2026-01-08T15:00:00Z"), alarm.nextAfter(before, losAngeles))
    }

    @Test fun defaultDateUsesDeviceCalendarAndRollsAtEquality() {
        assertEquals(
            instant("2026-01-08T00:00:00Z"),
            nextDatePickerMillis(7, 0, instant("2026-01-07T22:00:00Z"), shanghai)
        )
        assertEquals(
            instant("2026-01-09T00:00:00Z"),
            nextDatePickerMillis(7, 0, instant("2026-01-07T23:00:00Z"), shanghai)
        )
        assertEquals(
            instant("2026-01-07T00:00:00Z"),
            nextDatePickerMillis(23, 59, instant("2026-01-08T06:59:00Z"), losAngeles)
        )
    }

    @Test fun missingAndExpiredDatesDoNotBecomeImmediateAlarms() {
        val alarm = AlarmTiming(seven, noDays, instant("2026-01-08T00:00:00Z"))
        val due = instant("2026-01-08T07:00:00Z")
        assertNull(alarm.copy(utcDateMillis = null).nextAfter(due, utc))
        assertNull(alarm.nextAfter(due, utc))
        assertFalse(alarm.expired(due, utc))
        assertTrue(alarm.expired(due + 300_001L, utc))
    }

    @Test fun sundayIndexZeroAndStrictlyFutureWeeklyOccurrence() {
        val sunday = AlarmTiming(seven, List(7) { it == 0 }, null)
        val due = instant("2026-01-04T07:00:00Z")
        assertEquals(due, sunday.nextAfter(due - 1, utc))
        assertEquals(instant("2026-01-11T07:00:00Z"), sunday.nextAfter(due, utc))
        assertFalse(sunday.expired(due, utc))
    }

    @Test fun multipleDaysSelectNearestUpcomingOccurrenceAcrossYearBoundary() {
        val alarm = AlarmTiming(seven, List(7) { it == 1 || it == 5 }, null)
        assertEquals(
            instant("2026-01-02T07:00:00Z"),
            alarm.nextAfter(instant("2025-12-31T07:00:00Z"), utc)
        )
    }

    @Test fun lateDeliveryWindowRejectsOldEarlyOrEditedAlarms() {
        val alarm = AlarmTiming(seven, noDays, instant("2026-01-08T00:00:00Z"))
        val due = instant("2026-01-08T07:00:00Z")
        assertFalse(alarm.isDue(due, due - 1, utc))
        assertTrue(alarm.isDue(due, due, utc))
        assertTrue(alarm.isDue(due, due + 300_000L, utc))
        assertFalse(alarm.isDue(due, due + 300_001L, utc))
        assertFalse(alarm.copy(time = seven.plusMinutes(1)).isDue(due, due, utc))
        assertFalse(alarm.isDue(due, due, shanghai))
    }

    @Test fun springForwardMovesNonexistentTimeForward() {
        val alarm = AlarmTiming(LocalTime.of(2, 30), List(7) { true }, null)
        assertEquals(
            instant("2026-03-08T10:30:00Z"),
            alarm.nextAfter(instant("2026-03-08T08:00:00Z"), losAngeles)
        )
    }

    @Test fun fallBackUsesFirstOccurrenceOnly() {
        val alarm = AlarmTiming(LocalTime.of(1, 30), List(7) { true }, null)
        val first = instant("2026-11-01T08:30:00Z")
        assertEquals(first, alarm.nextAfter(first - 1, losAngeles))
        assertEquals(instant("2026-11-02T09:30:00Z"), alarm.nextAfter(first, losAngeles))
    }
}
