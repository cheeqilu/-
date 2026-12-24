package com.example.videoalarm.ui.alarm

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class TimeTextTest {
    private fun labels(words: String) = spokenTimes(words).map { it.label }

    @Test fun keyboardSupportsPastedAndCompactInput() {
        for (value in listOf("730","07:30","7:30","0730","０７：３０"))
            assertEquals(value, "07:30", typedTime(value)?.label)
        assertEquals("00:00", typedTime("0000")?.label)
        assertEquals("23:59", typedTime("2359")?.label)
    }

    @Test fun invalidTypedTimesNeverRollOver() {
        for (value in listOf("", "24:00", "1260", "-1:01", "9", "07:3", "10001", "23:00:59"))
            assertNull(value, typedTime(value))
    }

    @Test fun ambiguousSpeechRequiresChoice() {
        assertEquals(listOf("07:30", "19:30"), labels("七点半"))
        assertEquals(listOf("00:15", "12:15"), labels("十二点一刻"))
        assertEquals(listOf("07:05","19:05"), labels("7:05"))
        assertEquals(listOf("07:05"), labels("07:05"))
    }

    @Test fun periodsAndQuarters() {
        for ((input, time) in mapOf("早上七点半" to "07:30", "下午两点一刻" to "14:15",
            "晚上九点三刻" to "21:45", "晚上九点一刻" to "21:15", "凌晨十二点" to "00:00",
            "中午十二点" to "12:00", "中午一点零五分" to "13:05",
            "二十三点五十九分" to "23:59", "上午 8:30。" to "08:30", "下午3点15分" to "15:15"))
            assertEquals(input, listOf(time), labels(input))
    }

    @Test fun explicitDatesRoundTripAtYearEnd() {
        val value = spokenTimes("帮我设置明天早上七点半的闹钟").single()
        val today = LocalDate.of(2026,12,31)
        assertEquals("07:30",value.label)
        assertEquals(1,value.dayOffset)
        assertEquals(LocalDate.of(2027,1,1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),value.pickerDate(today))
        assertEquals(1,spokenTimes("今晚十二点").single().dayOffset)
        assertEquals(2,spokenTimes("后天晚上十点").single().dayOffset)
        assertNull(spokenTimes("晚上七点").single().pickerDate(today))
    }

    @Test fun invalidOrMultipleSpokenTimesAreRejected() {
        for (value in listOf("晚上", "七点半或者八点", "七点六十分", "25:00", "五分钟后", "今天早上二十点",
            "明天", "周五九点", "凌晨十三点", "上午八点到十点", "00:", "7:3"))
            assertTrue(value, spokenTimes(value).isEmpty())
    }
}
