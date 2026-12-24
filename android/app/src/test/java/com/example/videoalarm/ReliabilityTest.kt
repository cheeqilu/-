package com.example.videoalarm

import com.example.videoalarm.alarmSystem.*
import com.example.videoalarm.notification.shouldAlert
import com.example.videoalarm.notification.useQuietChannel
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneOffset

class ReliabilityTest {
    private val link = ClockLink.create(5, 60_000)
    private val zone = ZoneOffset.UTC
    private val due = 86_400_000L
    private val once = AlarmTiming(LocalTime.MIDNIGHT, List(7) { false }, due)

    @Test fun upgradeReadsOldVibrationAndSoundEntries() {
        assertEquals(link, storedClock(link.id, link.due, link.label + "/v"))
        assertEquals(link.copy(vibrateOnly = false), storedClock(link.id, link.due, link.label + "/a"))
    }

    @Test fun deletingAfterRetimeFindsAllOldTimesAndNoUnrelatedId() {
        val later = ClockLink.create(5, 120_000)
        val other = ClockLink.create(6, 60_000)
        val trial = ClockLink.create(-5, 60_000)
        val list = listOf(link, later, other, trial)
        assertEquals(listOf(link, later), list.forAlarms(setOf(5L)))
        assertEquals(listOf(link, later, other), list.forAlarms(setOf(5L, 6L)))
        assertTrue(list.forAlarms(emptySet()).isEmpty())
    }

    @Test fun failedDismissPersistsLabelAndIsRetryable() {
        val failed = link.afterDismiss(false)
        assertEquals(ClockState.FAILED, failed.state)
        assertEquals(failed, storedClock(link.id, link.due, failed.encode()))
        assertEquals(link.label, failed.afterDismiss(true).label)
        assertEquals(ClockState.WAITING, failed.afterDismiss(true).state)
        assertFalse(failed.quietDelivery)
    }

    @Test fun dispatchDoesNotRemoveOrConfirm() {
        val pending = link.afterDismiss(true)
        assertEquals(ClockState.WAITING, pending.state)
        assertEquals(pending, storedClock(link.id, link.due, pending.encode()))
        assertTrue(link.quietDelivery)
        assertFalse(pending.quietDelivery)
        assertEquals(link.dismissExtras(5, 60_000), pending.dismissExtras(5, 60_000))
    }

    @Test fun invalidClockDataCannotTargetAnotherClock() {
        assertNull(storedClock(5, link.due, "bad/v"))
        assertNull(storedClock(5, link.due, link.label + "/unknown"))
        assertNull(storedClock(0, link.due, link.encode()))
        assertNull(storedClock(5, 0, link.encode()))
    }

    @Test fun backupRequiresUnconsumedMatchingSilentNotification() {
        assertTrue(shouldAlert(true, due, due, due, false))
        assertFalse(shouldAlert(false, due, due, due, false))
        assertFalse(shouldAlert(true, due, due, due, true))
        assertFalse(shouldAlert(true, due, due, null, false))
        assertFalse(shouldAlert(true, due, 0, due, false))
        assertFalse(shouldAlert(true, due, due + 1, due, false))
        assertFalse(shouldAlert(true, due, due, due + 1, false))
    }

    @Test fun deniedFullScreenUsesRegularChannelOnlyWhenBackupEnabled() {
        assertTrue(useQuietChannel(true, true, true))
        assertFalse(useQuietChannel(true, true, false))
        assertTrue(useQuietChannel(true, false, false))
        assertFalse(useQuietChannel(false, true, true))
    }

    @Test fun waitingMatchesReceiverGraceExactly() {
        assertEquals(AlarmStatus.ACTIVE, once.status(true, due - 1, zone))
        for (lag in listOf(0L, 51_000L, 300_000L, 300_001L)) {
            val state = once.status(true, due + lag, zone)
            assertEquals(once.isDue(due, due + lag, zone), state == AlarmStatus.WAITING)
        }
        assertEquals(AlarmStatus.EXPIRED, once.status(true, due + 300_001, zone))
    }

    @Test fun consumedOrDisabledNeverClaimsToBeWaiting() {
        assertEquals(AlarmStatus.OFF, once.status(false, due - 1, zone))
        assertEquals(AlarmStatus.EXPIRED, once.status(false, due, zone))
        val daily = once.copy(weekdays = List(7) { true }, utcDateMillis = null)
        assertEquals(AlarmStatus.ACTIVE, daily.status(true, due, zone))
        assertEquals(AlarmStatus.OFF, daily.status(false, due, zone))
    }

    @Test fun selectionSurvivesRowReplacementWithoutDuplicating() {
        val selected = selectedAlarmIds(emptySet(), 5, true)
        val refreshed = listOf(6L, 5L, 7L)
        assertEquals(listOf(5L), refreshed.filter { it in selected })
        assertEquals(selected, selectedAlarmIds(selected, 5, true))
        assertTrue(selectedAlarmIds(selected, 5, false).isEmpty())
        assertTrue(selected.intersect(setOf(6L)).isEmpty())
    }

    @Test fun cancelledWaiterCannotEnterDuringAnotherChange() = runBlocking {
        val events = mutableListOf<String>()
        alarmChanges.lock()
        val cancelled = launch(start = CoroutineStart.UNDISPATCHED) {
            alarmChanges.withLock { events.add("cancelled") }
        }
        val next = launch(start = CoroutineStart.UNDISPATCHED) {
            alarmChanges.withLock { events.add("after") }
        }
        cancelled.cancel()
        events.add("before")
        alarmChanges.unlock()
        joinAll(cancelled, next)
        assertEquals(listOf("before", "after"), events)
    }
}
