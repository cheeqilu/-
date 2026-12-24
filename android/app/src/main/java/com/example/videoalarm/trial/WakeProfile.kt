package com.example.videoalarm.trial

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.isNextClockOccurrence

internal enum class WakeResult { UNKNOWN, STANDARD_OK, TRY_LINK, LINK_PASS, LINK_FAIL, CHECK_SETTINGS }

internal data class WakeProfile(
    val result: WakeResult = WakeResult.UNKNOWN,
    val passes: Int = 0,
    val enabled: Boolean = false,
    val token: Long = 0L,
    val delayMs: Long = -1L
) {
    val canEnable get() = result == WakeResult.LINK_PASS && passes >= 2

    fun choose(on: Boolean, permission: Boolean) = copy(enabled = on && canEnable && permission)

    fun update(test: TrialState, sameSystem: Boolean, permission: Boolean, elapsed: Long): WakeProfile {
        if (!sameSystem || test.token >= -1 || test.token == token || test.feedback == Feedback.NONE ||
            test.source != 0L || test.foreground || (test.linked && (!test.quietClock || test.clockAt != test.dueWall)) ||
            elapsed < test.dueElapsed || elapsed - test.dueElapsed > 30 * 60_000L) return this
        val passed = test.confirmed() && test.playDelay in 0L..10_000L
        val outcome = when {
            !permission || !test.allowVideo || test.stage == TrialStage.BLOCKED -> WakeResult.CHECK_SETTINGS
            test.linked -> if (passed) WakeResult.LINK_PASS else WakeResult.LINK_FAIL
            passed -> WakeResult.STANDARD_OK
            test.stage == TrialStage.FAILED || (test.stage == TrialStage.UNLOCKED_PLAY && test.feedback != Feedback.AFTER_WAKE) ||
                test.feedback == Feedback.VIDEO_ONLY -> WakeResult.CHECK_SETTINGS
            test.feedback == Feedback.AFTER_WAKE -> WakeResult.TRY_LINK
            test.feedback == Feedback.NO_ALERT && (test.locked || test.stage == TrialStage.WAITING) -> WakeResult.TRY_LINK
            test.locked && test.feedback == Feedback.SOUND_ONLY -> WakeResult.TRY_LINK
            test.locked && test.playDelay > 10_000L -> WakeResult.TRY_LINK
            else -> WakeResult.CHECK_SETTINGS
        }
        val streak = if (outcome == WakeResult.LINK_PASS) (passes + 1).coerceAtMost(2) else 0
        return WakeProfile(outcome, streak, enabled && streak == 2, test.token, test.playDelay)
    }
}

internal fun offerLink(profile: WakeProfile, allowed: Boolean, hasLink: Boolean, due: Long, now: Long,
                       zone: java.time.ZoneId = java.time.ZoneId.systemDefault()) =
    profile.enabled && profile.canEnable && allowed && !hasLink && isNextClockOccurrence(due, now, zone)

internal object WakeProfiles {
    // Local ROM version only. Do not send device data or carry a verdict across system updates.
    val build get() = listOf(Build.BRAND, Build.MODEL, Build.VERSION.SDK_INT, Build.DISPLAY, Build.VERSION.INCREMENTAL)
        .joinToString("|")
    fun prefs(c: Context) = c.getSharedPreferences("wake_profile", Context.MODE_PRIVATE)
    fun read(c: Context): WakeProfile = with(prefs(c)) {
        if (getString("system", null) != build) return WakeProfile()
        val result = WakeResult.entries.firstOrNull { it.name == getString("result", null) } ?: WakeResult.UNKNOWN
        WakeProfile(result, getInt("passes", 0), getBoolean("enabled", false), getLong("token", 0),
            getLong("delay", -1L))
    }
    private fun write(c: Context, profile: WakeProfile) {
        prefs(c).edit().putString("system", build).putString("result", profile.result.name)
            .putInt("passes", profile.passes).putBoolean("enabled", profile.enabled)
            .putLong("token", profile.token).putLong("delay", profile.delayMs).apply()
    }
    @Synchronized fun feedback(c: Context, test: TrialState) {
        val permissions = AlarmPermissions.read(c)
        val valid = permissions.canSchedule && permissions.canShowFullScreen &&
            (!test.linked || permissions.linkBlocker == null)
        val prior = read(c)
        val next = prior.update(test, test.systemBuild == build, valid, SystemClock.elapsedRealtime())
        if (next != prior) {
            write(c, next)
            AlarmTrace.note(c, test.token, "已更新本机唤醒建议 · 联动通过 " + next.passes + "/2")
        } else AlarmTrace.note(c, test.token, "本轮仅记录反馈，未用于本机唤醒建议")
    }
    @Synchronized fun choose(c: Context, on: Boolean) =
        write(c, read(c).choose(on, !on || AlarmPermissions.read(c).linkBlocker == null))
}
