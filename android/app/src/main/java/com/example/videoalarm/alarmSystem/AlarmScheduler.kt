package com.example.videoalarm.alarmSystem

import com.example.videoalarm.data.Alarm
import com.example.videoalarm.data.AlarmDao
import java.time.LocalTime
import java.time.ZoneId

interface AlarmScheduler {
    /** False if inactive, expired, invalid, or not accepted by the system. */
    fun schedule(item: Alarm): Boolean
    fun cancel(item: Alarm)
    suspend fun restore()
}

internal fun Alarm.timing() = AlarmTiming(
    time = LocalTime.of(clockTime.hour, clockTime.minute),
    weekdays = daysOfWeek.toList(),
    utcDateMillis = date.selectedDateMillis
)

fun Alarm.nextTriggerMillis(nowMillis: Long = System.currentTimeMillis()): Long? =
    timing().nextAfter(nowMillis, ZoneId.systemDefault())

internal suspend fun AlarmDao.consume(item: Alarm): Boolean =
    disableOneShot(
        item.id,
        item.clockTime.hour * 60 + item.clockTime.minute,
        item.date.selectedDateMillis ?: 0L
    ) == 1
