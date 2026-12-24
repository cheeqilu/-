package com.example.videoalarm.alarmSystem

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.videoalarm.trial.LockTrial
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class AlarmRestoreReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Unit
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ->
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            else -> return
        }
        runAlarmAsync(context) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                val trial = LockTrial.read(context)
                // A pre-reboot monotonic deadline is meaningless. Never re-arm the trial.
                if (trial.stage == com.example.videoalarm.trial.TrialStage.WAITING &&
                    trial.feedback == com.example.videoalarm.trial.Feedback.NONE &&
                    trial.dueWall - trial.dueElapsed < System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime() - 1000
                ) LockTrial.finish(context, trial.token)
            }
            scheduler.restore()
        }
    }
}
