package com.example.videoalarm

import android.app.KeyguardManager
import com.example.videoalarm.trial.LockTrial
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.videoalarm.notification.OnReceiveNotificationService.Companion.CREATED
import com.example.videoalarm.notification.OnReceiveNotificationService.Companion.OCCURRENCE
import com.example.videoalarm.alarmSystem.WakeDelivery
import com.example.videoalarm.notification.OnReceiveNotificationService.Companion.EXTRA_ID
import com.example.videoalarm.ui.fullScreenNotify.FullScreenAlarmScreen
import com.example.videoalarm.ui.fullScreenNotify.FullScreenAlarmViewModel
import com.example.videoalarm.ui.theme.VideoAlarmTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class FullScreenActivity : AlarmPlaybackActivity()

@AndroidEntryPoint
class LockScreenAlarmActivity : AlarmPlaybackActivity()

abstract class AlarmPlaybackActivity : ComponentActivity() {
    private val model by viewModels<FullScreenAlarmViewModel>()
    private val automatic get() = this is LockScreenAlarmActivity
    private val alarmId by lazy { intent.getLongExtra(EXTRA_ID, -1L) }

    private val due by lazy { intent.getLongExtra(OCCURRENCE, 0L) }
    private var closing = false

    private fun closeAlarm() {
        if (closing || isFinishing) return
        closing = true
        model.stop()
        try {
            if (alarmId < -1L) LockTrial.closePlayback(this, alarmId, due)
            else if (due > 0) WakeDelivery.cancel(this, alarmId, due)
            AlarmTrace.note(this, alarmId, "视频与本次应用提醒已停止")
            LinkedClock.dismiss(this, alarmId, due)
        } finally {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val age = SystemClock.elapsedRealtime() - intent.getLongExtra(CREATED, Long.MIN_VALUE)
        if (alarmId == -1L || alarmId == 0L || age !in 0L..300_000L ||
            (alarmId < -1 && !LockTrial.read(this).playable(alarmId, SystemClock.elapsedRealtime()))) {
            finish()
            return
        }
        AlarmTrace.note(this, alarmId, if (automatic) "自动全屏页创建" else "点通知打开播放页")
        // Never dismiss the keyguard or give access to the alarm editor from this task.
        window.addFlags(LayoutParams.FLAG_SECURE)
        if (automatic) {
            if (!AlarmPermissions.read(this).canShowFullScreen ||
                (alarmId < -1 && !LockTrial.read(this).allowVideo)) {
                AlarmTrace.note(this, alarmId, "锁屏展示已停用")
                finish()
                return
            }
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(LayoutParams.FLAG_SHOW_WHEN_LOCKED or LayoutParams.FLAG_TURN_SCREEN_ON)
            }
        }
        val label = LinkedClock.find(this, alarmId, due)?.label
        setContent {
            VideoAlarmTheme { FullScreenAlarmScreen(model, label, ::closeAlarm) }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!isFinishing) AlarmTrace.note(this, alarmId, "播放页启动")
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        if (automatic && !AlarmPermissions.read(this).canShowFullScreen) {
            finish()
            return
        }
        AlarmTrace.note(this, alarmId, "播放页已恢复")
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!automatic && keyguard.isDeviceLocked) {
            AlarmTrace.note(this, alarmId, "普通通知等待解锁")
            return
        }
        model.loadAlarm(alarmId, automatic, due)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!isFinishing && automatic && alarmId < -1L) {
            AlarmTrace.note(this, alarmId, if (hasFocus) "播放窗口获得焦点" else "播放窗口失去焦点")
        }
        if (!hasFocus || automatic || isFinishing || alarmId == -1L || alarmId == 0L) return
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isDeviceLocked) model.loadAlarm(alarmId, automatic, due)
    }

    override fun onStop() {
        if (!isChangingConfigurations && !isFinishing && model.started) {
            if (alarmId < -1L) AlarmTrace.note(this, alarmId, "播放页转入后台，停止播放")
            model.stop(userClosed = false)
            finish()
        }
        super.onStop()
    }
}
