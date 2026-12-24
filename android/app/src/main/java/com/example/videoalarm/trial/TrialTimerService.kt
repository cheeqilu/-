package com.example.videoalarm.trial

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.R
import com.example.videoalarm.alarmSystem.AlarmReceiver
import com.example.videoalarm.notification.OnReceiveNotificationService

/** Only for the explicit 30 s foreground control trial. Never resumed by boot or by an alarm. */
class TrialTimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var token = -1L
    private var cpu: PowerManager.WakeLock? = null
    private var observing = false
    private val screens = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val event = when (intent.action) {
                Intent.ACTION_SCREEN_ON -> "屏幕进入交互状态"
                Intent.ACTION_SCREEN_OFF -> "屏幕退出交互状态"
                else -> return
            }
            if (LockTrial.read(context).matches(token)) AlarmTrace.note(context, token, event)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(state: TrialState, counting: Boolean): Notification {
        val cancel = Intent(this, AlarmReceiver::class.java).apply {
            action = CANCEL
            data = Uri.parse("videoalarm://trial-cancel/" + state.token)
            putExtra(LockTrial.TOKEN, state.token)
        }
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.alarmicon)
            .setContentTitle(if (counting) "视频闹钟 · 前台测试中" else "视频闹钟 · 检查亮屏情况")
            .setContentText(if (counting) "目标时间 " + clockLabel(state.dueWall) + "，请锁屏等待" else "即将自动结束测试服务")
            .setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(TrialState.DELAY + TrialState.OBSERVE)
        if (counting) {
            val stop = PendingIntent.getBroadcast(this, 0, cancel, PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "取消测试", stop).build())
        }
        return builder.build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(LockTrial.TOKEN, -1L) ?: -1L
        val state = LockTrial.read(this)
        if (!state.canStartTimer(id, SystemClock.elapsedRealtime())) {
            if (token == -1L) stopSelf(startId)
            return START_NOT_STICKY
        }
        clear()
        token = id
        try {
            val notices = getSystemService(NotificationManager::class.java)!!
            notices.createNotificationChannel(NotificationChannel(
                CHANNEL, "短时前台测试", NotificationManager.IMPORTANCE_LOW
            ).apply { setSound(null, null); enableVibration(false) })
            check(notices.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE)
            startForeground(NOTICE, notification(state, true))
            val wait = (state.dueElapsed - SystemClock.elapsedRealtime()).coerceIn(0, TrialState.DELAY)
            val budget = wait + TrialState.OBSERVE
            cpu = getSystemService(PowerManager::class.java)!!.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "VideoAlarm:TrialTimer"
            )
            cpu!!.acquire(budget)
            ContextCompat.registerReceiver(this, screens, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            observing = true
            AlarmTrace.note(this, id, "前台计时启动 · CPU 唤醒最多 40 秒")
            val sleepAtStart = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
            handler.postDelayed({ end() }, budget)
            handler.postDelayed({
                val entry = AlarmTrace.arrival(this)
                if (LockTrial.read(this).matches(id)) {
                    val lag = entry.elapsed - state.dueElapsed
                    val sleep = (entry.elapsed - SystemClock.uptimeMillis() - sleepAtStart).coerceAtLeast(0)
                    val status = if (lag >= TrialState.OBSERVE) "前台回调已超时" else "前台计时回调"
                    AlarmTrace.note(this, id, "$status · 偏差 ${lag}ms · 休眠约 ${sleep}ms", entry)
                    if (lag >= TrialState.OBSERVE) {
                        end()
                        return@postDelayed
                    }
                    LockTrial.deliver(this, id, OnReceiveNotificationService(applicationContext), fromTimer = true)
                    runCatching { notices.notify(NOTICE, notification(state, false)) }
                }
            }, (state.dueElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        } catch (_: RuntimeException) {
            AlarmTrace.note(this, id, "前台测试启动失败，请检查短时前台测试通知")
            LockTrial.cancelTimer(this, id)
            end()
        }
        return START_NOT_STICKY
    }

    private fun clear() {
        handler.removeCallbacksAndMessages(null)
        if (observing) unregisterReceiver(screens)
        observing = false
        cpu?.let { if (it.isHeld) it.release() }
        cpu = null
        token = -1L
    }

    private fun end() {
        clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int) = end()
    override fun onTimeout(startId: Int, fgsType: Int) = end()

    override fun onDestroy() {
        clear()
        super.onDestroy()
    }

    companion object {
        const val CANCEL = "com.example.videoalarm.CANCEL_FOREGROUND_TRIAL"
        private const val CHANNEL = "trial_timer"
        private const val NOTICE = 150
    }
}
