package com.example.videoalarm.notification

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.R
import com.example.videoalarm.alarmSystem.AlarmReceiver
import com.example.videoalarm.notification.OnReceiveNotificationService.Companion.FULLSCREEN_CHANNEL_ID
import com.example.videoalarm.notification.OnReceiveNotificationService.Companion.LINK_CHANNEL
import com.example.videoalarm.notification.OnReceiveNotificationService.Companion.OCCURRENCE

/** Only the live, silent notification for this occurrence can cause a sound.
 * This also handles swipes, retiming, cancellation and process recreation. */
internal fun shouldAlert(enabled: Boolean, expected: Long, pending: Long, live: Long?, alreadyAlerted: Boolean) =
    enabled && expected > 0 && expected == pending && expected == live && !alreadyAlerted

internal fun useQuietChannel(quiet: Boolean, backup: Boolean, canLaunch: Boolean) =
    quiet && (!backup || canLaunch)

internal object AudioBackup {
    const val ACTION = "com.example.videoalarm.AUDIO_BACKUP"
    private const val DELAY = 10_000L
    private const val SOUND = 2
    private const val ENABLED = "enabled"
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val callbacks = mutableMapOf<Long, Runnable>()
    private fun prefs(c: Context) = c.getSharedPreferences("linked_audio", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean(ENABLED, true)
    @Synchronized fun setEnabled(c: Context, value: Boolean) {
        prefs(c).edit().putBoolean(ENABLED, value).apply()
        if (!value) prefs(c).all.keys.mapNotNull { it.toLongOrNull() }.forEach { cancel(c, it) }
    }

    fun channelHasSound(c: Context): Boolean {
        val channel = manager(c).getNotificationChannel(FULLSCREEN_CHANNEL_ID) ?: return false
        return channel.sound != null && channel.importance >= NotificationManager.IMPORTANCE_DEFAULT
    }

    fun description(c: Context) = if (enabled(c))
        "已开启备用铃声。收到联动通知后，若没有可播音轨或约 10 秒仍未开始有声播放，将尝试使用「视频闹钟」通知音。"
        else "备用铃声已关闭，未播放视频或视频无声时可能只有振动。"

    private fun timer(c: Context, id: Long, due: Long?) = PendingIntent.getBroadcast(c, 0,
        Intent(c, AlarmReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("videoalarm://sound/$id")
            putExtra(OnReceiveNotificationService.EXTRA_ID, id)
            if (due != null) putExtra(OCCURRENCE, due)
        }, PendingIntent.FLAG_IMMUTABLE or
            (if (due == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT))

    private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @SuppressLint("ScheduleExactAlarm")
    @Synchronized fun arm(c: Context, id: Long, due: Long) {
        cancel(c, id)
        if (!enabled(c)) return
        prefs(c).edit().putLong(id.toString(), due).apply()
        val app = c.applicationContext
        val task = Runnable { alert(app, id, due) }
        callbacks[id] = task
        handler.postDelayed(task, DELAY)
        // Also survive process loss. Idle quotas can delay delivery, so keep the short
        // in-process callback too. Neither mechanism holds a wake lock or runs a service.
        try {
            val clock = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            clock.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + DELAY, checkNotNull(timer(app, id, due)))
        } catch (_: RuntimeException) {
            AlarmTrace.note(app, id, "备用铃声仅能在应用进程存活时检查")
        }
    }

    private fun disarm(c: Context, id: Long) {
        if (prefs(c).contains(id.toString())) prefs(c).edit().remove(id.toString()).apply()
        callbacks.remove(id)?.let { handler.removeCallbacks(it) }
        runCatching {
            timer(c, id, null)?.let {
                (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it)
                it.cancel()
            }
        }
    }

    @Synchronized fun cancel(c: Context, id: Long) {
        disarm(c, id)
        manager(c).cancel(id.toString(), SOUND)
    }

    @SuppressLint("MissingPermission")
    @Synchronized fun alert(c: Context, id: Long, due: Long) {
        if (id == 0L || id == -1L || due <= 0L) return
        val pending = prefs(c).getLong(id.toString(), 0L)
        if (pending != due) return
        try {
            val manager = manager(c)
            val current = manager.activeNotifications.filter { it.tag == id.toString() }
            val live = current.firstOrNull { it.id == OnReceiveNotificationService.NOTICE &&
                it.notification.channelId == LINK_CHANNEL }?.notification
            val occurrence = live?.extras?.getLong(OCCURRENCE)
            if (!shouldAlert(enabled(c), due, pending, occurrence, current.any { it.id == SOUND })) return
            if (!AlarmPermissions.read(c).canNotify) return
            // A separate notification is needed because an existing notification's
            // channel cannot be switched to an audible channel by updating it.
            val sound = NotificationCompat.Builder(c, FULLSCREEN_CHANNEL_ID)
                .setSmallIcon(R.drawable.alarmicon)
                .setContentTitle("视频闹钟 · 备用铃声")
                .setContentText("未检测到有声播放，可点原提醒打开视频")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setTimeoutAfter(60_000L)
                .setOnlyAlertOnce(true)
                .build()
            manager.notify(id.toString(), SOUND, sound)
            AlarmTrace.note(c, id, if (channelHasSound(c)) "未检测到有声播放，已请求备用铃声"
                else "备用通知类别无声，请检查通知设置")
        } catch (_: RuntimeException) {
            AlarmTrace.note(c, id, "系统未接受备用铃声，请检查通知设置")
        } finally {
            disarm(c, id)
        }
    }
}
