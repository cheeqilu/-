package com.example.videoalarm

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal enum class ClockState(val title: String) {
    REQUESTED("已请求联动"), WAITING("等待关闭确认"), FAILED("关闭请求失败，可重试")
}

internal fun List<ClockLink>.forAlarms(ids: Set<Long>) = filter { it.id in ids }

internal fun ClockLink.afterDismiss(sent: Boolean) =
    copy(state = if (sent) ClockState.WAITING else ClockState.FAILED)

internal fun ClockLink.encode() = label + (if (vibrateOnly) "/v/" else "/a/") + state.name

// Accept pre-1.9.1 entries with no status suffix. Never discard an unconfirmed request by age.
internal fun storedClock(id: Long, due: Long, text: String): ClockLink? {
    val parts = text.split('/')
    if (parts.getOrNull(1) !in listOf("v", "a")) return null
    val state = ClockState.entries.firstOrNull { it.name == parts.getOrNull(2) } ?: ClockState.REQUESTED
    return ClockLink(id, due, parts[0], parts[1] == "v", state).takeIf { it.matches(id, due) }
}

// Wall time identifies the video occurrence, even if the clock rings five seconds earlier.
internal data class ClockLink(val id: Long, val due: Long, val label: String, val vibrateOnly: Boolean,
                              val state: ClockState = ClockState.REQUESTED) {
    val quietDelivery get() = vibrateOnly && state == ClockState.REQUESTED
    fun matches(alarmId: Long, occurrence: Long) =
        id != 0L && id != -1L && id == alarmId && due > 0L && due == occurrence &&
            label.matches(Regex("VA[0-9A-F]{12}"))

    fun setExtras(hour: Int, minute: Int): Map<String, Any> {
        require(matches(id, due) && hour in 0..23 && minute in 0..59)
        return buildMap {
            put(AlarmClock.EXTRA_HOUR, hour)
            put(AlarmClock.EXTRA_MINUTES, minute)
            put(AlarmClock.EXTRA_MESSAGE, label)
            put(AlarmClock.EXTRA_SKIP_UI, false)
            if (vibrateOnly) {
                put(AlarmClock.EXTRA_RINGTONE, AlarmClock.VALUE_RINGTONE_SILENT)
                put(AlarmClock.EXTRA_VIBRATE, true)
            }
        }
    }

    fun dismissExtras(alarmId: Long, occurrence: Long): Map<String, String>? =
        if (!matches(alarmId, occurrence)) null else mapOf(
            AlarmClock.EXTRA_ALARM_SEARCH_MODE to AlarmClock.ALARM_SEARCH_MODE_LABEL,
            AlarmClock.EXTRA_MESSAGE to label
        )

    companion object {
        fun create(id: Long, due: Long, vibrateOnly: Boolean = true): ClockLink =
            ClockLink(id, due, "VA" + UUID.randomUUID().toString().replace("-", "").take(12).uppercase(), vibrateOnly)
    }
}

// ACTION_SET_ALARM cannot select an arbitrary future date. Never pair a different day by accident.
internal fun isNextClockOccurrence(due: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
    if (due <= now || due - now < 30_000L || due - now > 26 * 3600_000L || due % 60000L != 0L) return false
    val current = Instant.ofEpochMilli(now).atZone(zone)
    val target = Instant.ofEpochMilli(due).atZone(zone)
    val local = current.toLocalDate().atTime(target.toLocalTime())
    val first = if (local > current.toLocalDateTime()) local else local.plusDays(1)
    return zone.rules.getValidOffsets(first).size == 1 && first.atZone(zone).toInstant().toEpochMilli() == due
}

internal object LinkedClock {
    fun prefs(c: Context) = c.getSharedPreferences("paired_clock_v17", Context.MODE_PRIVATE)
    private fun key(id: Long, due: Long) = "$id/$due"

    fun find(c: Context, id: Long, due: Long): ClockLink? {
        if (due <= 0L) return null
        val stored = prefs(c).getString(key(id, due), null) ?: return null
        return storedClock(id, due, stored)
    }

    fun pending(c: Context): List<ClockLink> = prefs(c).all.keys.mapNotNull { key ->
        val id = key.substringBefore('/').toLongOrNull() ?: return@mapNotNull null
        val due = key.substringAfter('/').toLongOrNull() ?: return@mapNotNull null
        find(c, id, due)
    }.sortedBy { it.due }

    @Synchronized fun confirmClosed(c: Context, link: ClockLink): Boolean {
        if (find(c, link.id, link.due) != link) return false
        prefs(c).edit().remove(key(link.id, link.due))
            .putString("last_confirmed", link.label).apply()
        AlarmTrace.note(c, link.id, "用户确认已关闭 " + link.label)
        return true
    }

    fun showClock(c: Context) {
        if (!open(c, AlarmClock.ACTION_SHOW_ALARMS, emptyMap()))
            Toast.makeText(c, "请手动打开手机时钟 → 闹钟，核对 VA 编号", Toast.LENGTH_LONG).show()
    }

    // Both actions originate from a visible button. A successful dispatch isn't confirmation.
    private fun open(c: Context, action: String, extras: Map<String, Any>): Boolean {
        val intent = Intent(action).apply {
            for ((k, value) in extras) when (value) {
                is String -> putExtra(k, value)
                is Int -> putExtra(k, value)
                is Boolean -> putExtra(k, value)
                else -> error("Unsupported clock parameter")
            }
            if (action == AlarmClock.ACTION_DISMISS_ALARM) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            c.startActivity(intent)
            true
        } catch (_: android.content.ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    @Synchronized fun pair(c: Context, link: ClockLink, clockAt: Long): Boolean {
        AlarmPermissions.read(c).linkBlocker?.let {
            Toast.makeText(c, it, Toast.LENGTH_LONG).show()
            return false
        }
        val now = System.currentTimeMillis()
        if (!link.matches(link.id, link.due) || !isNextClockOccurrence(clockAt, now) ||
            (link.due != clockAt && !(link.id < -1 && link.due == clockAt + 5000))) {
            Toast.makeText(c, "请重新核对时间，只能联动下一次同一时刻。", Toast.LENGTH_LONG).show()
            return false
        }
        if (pending(c).forAlarms(setOf(link.id)).isNotEmpty()) {
            Toast.makeText(c, "请先核对并处理这条闹钟的旧联动", Toast.LENGTH_LONG).show()
            return false
        }
        val time = Instant.ofEpochMilli(clockAt).atZone(ZoneId.systemDefault())
        val sent = open(c, AlarmClock.ACTION_SET_ALARM, link.setExtras(time.hour, time.minute))
        if (sent) {
            prefs(c).edit().putString(key(link.id, link.due), link.encode()).apply()
        }
        val result = when {
            !sent -> "未打开手机时钟，未建立联动"
            link.vibrateOnly -> "已请求只振动，请核对 " + link.label
            else -> "已请求手机闹钟，请核对 " + link.label
        }
        AlarmTrace.note(c, link.id, result)
        Toast.makeText(c, result, Toast.LENGTH_LONG).show()
        return sent
    }

    @Synchronized fun dismiss(c: Context, id: Long, due: Long, expected: String? = null) {
        val link = find(c, id, due) ?: return
        if (expected != null && link.label != expected) return
        val extras = link.dismissExtras(id, due) ?: return
        val sent = open(c, AlarmClock.ACTION_DISMISS_ALARM, extras)
        prefs(c).edit().putString(key(id, due), link.afterDismiss(sent).encode()).apply()
        val message = if (sent) "已请求关闭 " + link.label + "，如仍振动请在时钟确认"
            else "手机未接受关闭请求，请在时钟停止 " + link.label
        AlarmTrace.note(c, id, message)
        Toast.makeText(c, message, Toast.LENGTH_LONG).show()
    }
}
