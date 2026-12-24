package com.example.videoalarm.trial

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ClockResult(val label: String) {
    UNKNOWN("未确认"), WOKE("自动亮屏并响铃"), RANG("只响铃，未亮屏"),
    SILENT("未自动亮屏，未响铃"), UNSURE("无法分辨"),
    WOKE_QUIET("自动亮屏，只有振动，无时钟铃声"),
    NO_VIBRATION("自动亮屏，但没有振动或时钟铃声")
}

internal fun nextClockMinute(now: Long): Long = (now / 60_000L + 3) * 60_000L
internal fun clockLabel(wall: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(wall).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm:ss"))

enum class TrialStage { IDLE, WAITING, REQUESTED, AUTO_PLAY, MANUAL_PLAY, BLOCKED, FAILED, UNLOCKED_PLAY }
enum class Feedback { NONE, BOTH, SOUND_ONLY, VIDEO_ONLY, NO_ALERT, AFTER_WAKE }

data class TrialState(
    val token: Long = 0,
    val source: Long = 0,
    val dueWall: Long = 0,
    val dueElapsed: Long = 0,
    val stage: TrialStage = TrialStage.IDLE,
    val locked: Boolean = false,
    val allowVideo: Boolean = false,
    val feedback: Feedback = Feedback.NONE,
    val clockAt: Long = 0L,
    val duration: Long = DELAY,
    val clockResult: ClockResult = ClockResult.UNKNOWN,
    val foreground: Boolean = false,
    val quietClock: Boolean = false,
    val closed: Boolean = false,
    val playDelay: Long = -1L,
    val systemBuild: String = ""
) {
    // Room auto-generated alarm IDs are positive. -1 is the invalid intent sentinel.
    fun acceptsFeedback(id: Long) = id < -1 && token == id && feedback == Feedback.NONE
    fun matches(id: Long) = !closed && acceptsFeedback(id)
    val linked get() = clockAt > 0
    fun remaining(now: Long) = ((dueElapsed - now + 999) / 1000).coerceIn(0L, (duration + 999) / 1000).toInt()
    fun due(id: Long, wall: Long, elapsed: Long) =
        matches(id) && stage == TrialStage.WAITING &&
            wall - dueWall in -500L..60_000L && elapsed - dueElapsed in -500L..60_000L

    fun playable(id: Long, elapsed: Long) =
        matches(id) && stage in setOf(TrialStage.REQUESTED, TrialStage.AUTO_PLAY, TrialStage.MANUAL_PLAY, TrialStage.UNLOCKED_PLAY) &&
            elapsed - dueElapsed in -500L..360_000L

    fun waiting(now: Long) = !closed && stage == TrialStage.WAITING &&
        now - dueElapsed in -duration..60_000L && feedback == Feedback.NONE

    // A late broadcast may still arrive, but after the grace period the user may
    // replace the trial explicitly. New tokens invalidate any stale delivery.
    fun pending(now: Long) = waiting(now) && now < dueElapsed + 5000L
    fun needsFeedback(now: Long) = !pending(now) && stage != TrialStage.IDLE && feedback == Feedback.NONE
    val modeName get() = when {
        foreground -> "30 秒前台测试"
        linked && quietClock -> "时钟振动联动"
        linked -> "系统闹钟联动"
        duration == LONG_DELAY -> "5 分钟标准测试"
        else -> "30 秒标准测试"
    }

    fun canStartTimer(id: Long, now: Long) =
        foreground && !linked && duration == DELAY && matches(id) && waiting(now) && now < dueElapsed

    fun timerDue(id: Long, wall: Long, elapsed: Long) =
        foreground && !linked && duration == DELAY && elapsed >= dueElapsed &&
            elapsed < dueElapsed + OBSERVE && due(id, wall, elapsed)

    fun fullScreenAllowed(currentPermission: Boolean) = allowVideo && currentPermission
    fun confirmed() = locked && stage == TrialStage.AUTO_PLAY && feedback == Feedback.BOTH &&
        (!linked || clockResult == (if (quietClock) ClockResult.WOKE_QUIET else ClockResult.WOKE))

    companion object {
        const val DELAY = 30_000L
        const val LONG_DELAY = 300_000L
        const val OBSERVE = 10_000L
        fun new(token: Long, source: Long, wall: Long, elapsed: Long,
                clockAt: Long = 0L, offsetMs: Long = 0L, foreground: Boolean = false,
                quietClock: Boolean = false, longTest: Boolean = false): TrialState {
            require(!longTest || (!foreground && clockAt == 0L))
            require(!quietClock || clockAt > 0L)
            require(!foreground || clockAt == 0L)
            require(token < -1 && source >= 0)
            require(offsetMs == 0L || (clockAt > 0 && offsetMs == 5000L))
            require(clockAt == 0L || (clockAt % 60_000L == 0L && clockAt - wall in 60_000L..180_000L))
            val duration = if (longTest) LONG_DELAY else if (clockAt == 0L) DELAY else clockAt - wall + offsetMs
            return TrialState(token, source, wall + duration, elapsed + duration, TrialStage.WAITING,
                clockAt = clockAt, duration = duration, foreground = foreground, quietClock = quietClock)
        }
    }
}
