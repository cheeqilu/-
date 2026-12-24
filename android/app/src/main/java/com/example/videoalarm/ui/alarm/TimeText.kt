package com.example.videoalarm.ui.alarm

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

internal data class TimeChoice(val time: LocalTime, val dayOffset: Int? = null) {
    val label get() = String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)
    fun pickerDate(today: LocalDate): Long? = dayOffset?.let {
        today.plusDays(it.toLong()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
}

private fun normalized(value: String) = Normalizer.normalize(value.take(128), Normalizer.Form.NFKC)
    .replace(Regex("[\\s，,。？！!?]"), "")

internal fun typedTime(value: String): TimeChoice? {
    val text = Normalizer.normalize(value.trim(), Normalizer.Form.NFKC)
    if (!Regex("[0-9]{1,2}:?[0-9]{2}").matches(text)) return null
    val digits = text.replace(":", "")
    val h = digits.dropLast(2).toInt()
    val m = digits.takeLast(2).toInt()
    return if (h in 0..23 && m in 0..59) TimeChoice(LocalTime.of(h, m)) else null
}

private fun number(value: String): Int? {
    val s = value.replace('两', '二').replace('〇', '零')
    if (s.matches(Regex("[0-9]{1,2}"))) return s.toInt()
    val digits = "零一二三四五六七八九"
    if (s.length in 1..2 && s.all { it in digits }) {
        return s.fold(0) { n, ch -> n * 10 + digits.indexOf(ch) }
    }
    if (!s.matches(Regex("[一二三四五六七八九]?十[一二三四五六七八九]?"))) return null
    val tens = if (s.first() == '十') 1 else digits.indexOf(s.first())
    return tens * 10 + if (s.last() == '十') 0 else digits.indexOf(s.last())
}

// Anchored patterns reject unrelated dates, relative durations and conflicting times.
internal fun spokenTimes(value: String): List<TimeChoice> {
    if (value.length > 128) return emptyList()
    val s = normalized(value).replace("點", "点").replace("時", "时")
    val result = Regex("^(?:请)?(?:帮我)?(?:把)?(?:闹钟)?(?:设置|定|设|调)?(?:一个|个|为|到|成)?(?:闹钟)?(?:在|为|到|成)?" +
        "(今天|明天|后天|今晚|明早|明晚)?(凌晨|清晨|早晨|早上|上午|中午|下午|傍晚|晚上|夜里|午夜)?" +
        "([0-9零〇一二两三四五六七八九十]{1,3})(点钟?|时|:)(半|一刻|三刻|[0-9零〇一二两三四五六七八九十]{1,3}分?|整)?" +
        "(?:的闹钟|闹钟|叫我起床|叫醒我|提醒我)?$").matchEntire(s)
        ?: return typedTime(s)?.let { listOf(it) }.orEmpty()
    val (date, prefix, rawHour, separator, rawMinute) = result.destructured
    if (separator == ":" && !rawMinute.matches(Regex("[0-9]{2}"))) return emptyList()
    if (date in listOf("今晚", "明早", "明晚") && prefix.isNotEmpty()) return emptyList()
    val period = when (date) {
        "今晚", "明晚" -> "晚上"
        "明早" -> "早上"
        else -> prefix
    }
    val day = when (date) {
        "今天", "今晚" -> 0
        "明天", "明早", "明晚" -> 1
        "后天" -> 2
        else -> null
    }
    val hour = number(rawHour) ?: return emptyList()
    val minute = when (rawMinute) {
        "", "整" -> 0
        "半" -> 30
        "一刻" -> 15
        "三刻" -> 45
        else -> number(rawMinute.removeSuffix("分")) ?: return emptyList()
    }
    if (minute !in 0..59 || hour !in 0..23) return emptyList()
    val hours = when (period) {
        "" -> if (hour in 1..12 && !rawHour.startsWith("0") && !rawHour.startsWith("零"))
            listOf(hour % 12, hour % 12 + 12) else listOf(hour)
        "中午" -> when (hour) {
            11, 12, 13 -> listOf(hour)
            1 -> listOf(13)
            else -> emptyList()
        }
        "午夜", "凌晨" -> if (hour in 0..6 || hour == 12) listOf(hour % 12) else emptyList()
        "清晨", "早晨", "早上", "上午" -> if (hour < 12) listOf(hour) else emptyList()
        "晚上", "夜里", "傍晚", "下午" -> when {
            hour == 12 && period != "下午" -> listOf(0)
            hour in 1..11 -> listOf(hour + 12)
            hour in 12..23 -> listOf(hour)
            else -> emptyList()
        }
        else -> emptyList()
    }
    return hours.map {
        val actualDay = if (it == 0 && period in listOf("晚上", "夜里") && day != null) day + 1 else day
        TimeChoice(LocalTime.of(it, minute), actualDay)
    }
}
