package com.example.videoalarm.trial

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.MainActivity
import com.example.videoalarm.alarmSystem.AlarmReceiver
import com.example.videoalarm.alarmSystem.WakeDelivery
import com.example.videoalarm.notification.OnReceiveNotificationService
import java.util.UUID

/** One short-lived diagnostic at a time. No Room insert, no copy of the chosen video. */
object LockTrial {
    const val ACTION = "com.example.videoalarm.TRIAL"
    const val TOKEN = "trial_token"
    private const val PREFS = "alarm_trial"

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized fun read(context: Context) = with(preferences(context)) {
        TrialState(
            getLong(TOKEN, 0), getLong("source", 0), getLong("wall", 0), getLong("elapsed", 0),
            TrialStage.entries.getOrNull(getInt("stage", 0)) ?: TrialStage.IDLE,
            getBoolean("locked", false), getBoolean("video", false),
            Feedback.entries.getOrNull(getInt("feedback", 0)) ?: Feedback.NONE,
            getLong("clockAt", 0L), getLong("duration", TrialState.DELAY),
            ClockResult.entries.getOrNull(getInt("clockResult", 0)) ?: ClockResult.UNKNOWN, getBoolean("foreground", false),
            getBoolean("quietClock", false), getBoolean("closed", false),
            getLong("playDelay", -1L), getString("systemBuild", "").orEmpty()
        )
    }

    private fun write(context: Context, state: TrialState) {
        preferences(context).edit().clear().putLong(TOKEN, state.token)
            .putLong("source", state.source).putLong("wall", state.dueWall)
            .putLong("elapsed", state.dueElapsed).putInt("stage", state.stage.ordinal)
            .putBoolean("locked", state.locked).putBoolean("video", state.allowVideo).putInt("feedback", state.feedback.ordinal)
            .putLong("clockAt", state.clockAt).putLong("duration", state.duration)
            .putInt("clockResult", state.clockResult.ordinal)
            .putBoolean("foreground", state.foreground).putBoolean("quietClock", state.quietClock)
            .putBoolean("closed", state.closed).putLong("playDelay", state.playDelay)
            .putString("systemBuild", state.systemBuild).apply()
    }

    private fun operation(context: Context, token: Long, flags: Int) =
        PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            data = Uri.parse("videoalarm://trial/$token")
            putExtra(TOKEN, token)
        }, PendingIntent.FLAG_IMMUTABLE or flags)

    // Called by an explicit button press. Do not silently restart after reboot or permission grants.
    @Synchronized fun start(context: Context, source: Long, clockAt: Long = 0L, offsetMs: Long = 0L, foreground: Boolean = false,
                            quietClock: Boolean = false, longTest: Boolean = false): Boolean {
        val prior = read(context)
        val permissions = AlarmPermissions.read(context)
        if (!permissions.canSchedule || prior.pending(SystemClock.elapsedRealtime())) return false
        if ((clockAt != 0L || foreground) && !permissions.canShowFullScreen) return false
        val id = UUID.randomUUID().leastSignificantBits or Long.MIN_VALUE
        val state = try {
            TrialState.new(id, source, System.currentTimeMillis(), SystemClock.elapsedRealtime(), clockAt, offsetMs, foreground, quietClock, longTest)
                .copy(allowVideo = permissions.canShowFullScreen, systemBuild = WakeProfiles.build)
        } catch (_: IllegalArgumentException) { return false }
        if (prior.token < -1) {
            if (prior.feedback == Feedback.NONE) {
                AlarmTrace.note(context, prior.token, "跳过上轮反馈 · " + prior.modeName)
            }
            finish(context, prior.token)
        }
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return try {
            val show = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE)
            val pending = checkNotNull(operation(context, id, PendingIntent.FLAG_UPDATE_CURRENT))
            write(context, state)
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(state.dueWall, show), pending)
            val label = if (state.linked) state.modeName + " · 时钟 " + clockLabel(state.clockAt)
                else state.modeName + " · 不调用手机时钟"
            AlarmTrace.note(context, id, label + " · 视频 " + clockLabel(state.dueWall))
            WakeDelivery.arm(context, id, state.dueWall, Intent().putExtra(TOKEN, id))
            if (foreground) {
                checkNotNull(context.startForegroundService(
                    Intent(context, TrialTimerService::class.java).putExtra(TOKEN, id)
                ))
            }
            true
        } catch (_: RuntimeException) {
            finish(context, id)
            false
        }
    }

    @Synchronized fun clockFeedback(context: Context, token: Long, result: ClockResult) {
        val state = read(context)
        if (state.linked && state.acceptsFeedback(token)) {
            write(context, state.copy(clockResult = result))
            AlarmTrace.note(context, token, "用户反馈时钟：" + result.label)
        }
    }

    @Synchronized fun closePlayback(context: Context, id: Long, due: Long) {
        val state = read(context)
        if (!state.matches(id) || state.dueWall != due) return
        write(context, state.copy(closed = true))
        clearTasks(context, state)
    }

    @Synchronized fun finish(context: Context, id: Long, result: Feedback = Feedback.NONE) {
        val state = read(context)
        if (id >= -1 || state.token != id) return
        if (result != Feedback.NONE) {
            if (!state.acceptsFeedback(id) || !state.needsFeedback(SystemClock.elapsedRealtime())) return
            WakeProfiles.feedback(context, state.copy(feedback = result))
        }
        // Invalidate first so a broadcast already queued by the OS cannot launch a cancelled test.
        write(context, if (result == Feedback.NONE) TrialState() else state.copy(feedback = result))
        clearTasks(context, state)
    }

    private fun clearTasks(context: Context, state: TrialState) {
        val id = state.token
        if (state.foreground) context.stopService(Intent(context, TrialTimerService::class.java))
        WakeDelivery.cancel(context, id)
        operation(context, id, PendingIntent.FLAG_NO_CREATE)?.let {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it)
            it.cancel()
        }
        OnReceiveNotificationService.dismiss(context, id)
    }

    @Synchronized fun cancelPendingClock(context: Context, id: Long) {
        val state = read(context)
        if (state.token != id || state.stage != TrialStage.WAITING || !state.matches(id)) return
        if (state.pending(SystemClock.elapsedRealtime())) finish(context, id)
        else closePlayback(context, id, state.dueWall)
    }

    @Synchronized fun cancelTimer(context: Context, id: Long) {
        val state = read(context)
        if (state.foreground && state.matches(id) && state.stage == TrialStage.WAITING) {
            AlarmTrace.note(context, id, "前台测试已取消")
            finish(context, id)
        }
    }

    @Synchronized fun deliver(context: Context, id: Long, notices: OnReceiveNotificationService,
                              fromTimer: Boolean = false) {
        val state = read(context)
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        if (fromTimer && !state.timerDue(id, wall, now)) return
        if (!state.due(id, wall, now)) return
        if (state.foreground) AlarmTrace.note(context, id,
            if (fromTimer) "由前台计时触发提醒" else "由系统广播触发提醒")
        WakeDelivery.cancel(context, id, state.dueWall)
        val locked = (context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked ||
            !(context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val permissions = AlarmPermissions.read(context)
        if (!permissions.canSchedule) {
            write(context, state.copy(stage = TrialStage.BLOCKED, locked = locked))
            return
        }
        write(context, state.copy(stage = TrialStage.REQUESTED, locked = locked))
        if (!notices.showFullScreenNotification(id, state.fullScreenAllowed(permissions.canShowFullScreen), state.dueWall)) {
            write(context, state.copy(stage = TrialStage.BLOCKED, locked = locked))
        }
    }

    @Synchronized fun record(context: Context, id: Long, stage: TrialStage) {
        val state = read(context)
        val now = SystemClock.elapsedRealtime()
        if (state.playable(id, now)) {
            val delay = if (stage == TrialStage.AUTO_PLAY && state.playDelay < 0)
                (now - state.dueElapsed).coerceAtLeast(0L) else state.playDelay
            write(context, state.copy(stage = stage, playDelay = delay))
        }
    }
}
