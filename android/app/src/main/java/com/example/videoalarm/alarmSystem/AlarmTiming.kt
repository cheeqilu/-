package com.example.videoalarm.alarmSystem

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

// DatePicker stores a calendar date at midnight UTC, not the local alarm instant.
// Weekday indexes match the UI (Sunday=0). java.time moves gaps forward and
// uses the first offset of a DST overlap, so an alarm rings once on that day.
internal data class AlarmTiming(
    val time: LocalTime,
    val weekdays: List<Boolean>,
    val utcDateMillis: Long?
) {
    val repeats: Boolean get() = weekdays.any { it }

    fun nextAfter(nowMillis: Long, zone: ZoneId): Long? {
        if (!repeats) {
            val date = utcDateMillis?.let {
                Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
            } ?: return null
            return date.atMillis(time, zone).takeIf { it > nowMillis }
        }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        for (offset in 0L..7L) {
            val day = today.plusDays(offset)
            if (weekdays.getOrNull(day.dayOfWeek.value % 7) != true) continue
            val candidate = day.atMillis(time, zone)
            if (candidate > nowMillis) return candidate
        }
        return null
    }

    fun isDue(triggerMillis: Long, nowMillis: Long, zone: ZoneId): Boolean =
        triggerMillis in (nowMillis - DELIVERY_GRACE_MS)..nowMillis &&
            nextAfter(triggerMillis - 1, zone) == triggerMillis

    fun expired(nowMillis: Long, zone: ZoneId): Boolean =
        !repeats && nextAfter(nowMillis - DELIVERY_GRACE_MS - 1, zone) == null

    private companion object {
        // Allow short system delays without ringing yesterday's alarm on reboot.
        const val DELIVERY_GRACE_MS = 5 * 60_000L
    }
}

private fun LocalDate.atMillis(time: LocalTime, zone: ZoneId) =
    atTime(time).atZone(zone).toInstant().toEpochMilli()

/** Default for a new one-shot alarm with no explicit calendar date. */
fun nextDatePickerMillis(
    hour: Int,
    minute: Int,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
): Long {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val time = LocalTime.of(hour, minute)
    val date = if (today.atMillis(time, zone) > nowMillis) today else today.plusDays(1)
    return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

// An expired calendar date must not pin the draft to the past. A future
// alarm retains its chosen day until the user explicitly resets it.
internal fun AlarmTiming.initialEditDate(now: Long, zone: ZoneId): Long? =
    utcDateMillis?.takeIf { !repeats && nextAfter(now, zone) != null }

internal fun AlarmTiming.withEditedTime(
    hour: Int, minute: Int, selectedDate: Long?, now: Long, zone: ZoneId
): AlarmTiming = copy(
    time = LocalTime.of(hour, minute),
    utcDateMillis = if (repeats) null else selectedDate ?: nextDatePickerMillis(hour, minute, now, zone)
)

internal enum class AlarmStatus { ACTIVE, OFF, WAITING, EXPIRED }

internal fun AlarmTiming.status(active: Boolean, now: Long, zone: ZoneId): AlarmStatus = when {
    !repeats && nextAfter(now, zone) == null ->
        if (active && !expired(now, zone)) AlarmStatus.WAITING else AlarmStatus.EXPIRED
    active -> AlarmStatus.ACTIVE
    else -> AlarmStatus.OFF
}

internal fun selectedAlarmIds(ids: Set<Long>, id: Long, checked: Boolean) =
    if (checked) ids + id else ids - id
