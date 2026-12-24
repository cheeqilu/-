package com.example.videoalarm.alarmSystem

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.videoalarm.notification.AudioBackup
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.trial.LockTrial
import com.example.videoalarm.alarmSystem.AndroidAlarmScheduler.Companion.ACTION_RING
import com.example.videoalarm.alarmSystem.AndroidAlarmScheduler.Companion.EXTRA_ID
import com.example.videoalarm.alarmSystem.AndroidAlarmScheduler.Companion.EXTRA_TRIGGER
import com.example.videoalarm.data.AlarmDao
import com.example.videoalarm.notification.OnReceiveNotificationService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject

@AndroidEntryPoint
class AlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var notificationService: OnReceiveNotificationService
    @Inject lateinit var dao: AlarmDao
    @Inject lateinit var scheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == com.example.videoalarm.trial.TrialTimerService.CANCEL) {
            LockTrial.cancelTimer(context, intent.getLongExtra(LockTrial.TOKEN, -1L))
            return
        }
        if (intent.action == AudioBackup.ACTION) {
            val id = intent.getLongExtra(OnReceiveNotificationService.EXTRA_ID, -1L)
            val due = intent.getLongExtra(OnReceiveNotificationService.OCCURRENCE, 0L)
            runAlarmAsync(context) { AudioBackup.alert(context, id, due) }
            return
        }
        val arrival = AlarmTrace.arrival(context)
        val backup = intent.action == "com.example.videoalarm.BACKUP" && intent.getBooleanExtra(WakeDelivery.BACKUP, false)
        if (intent.action == LockTrial.ACTION || (backup && intent.hasExtra(LockTrial.TOKEN))) {
            val token = intent.getLongExtra(LockTrial.TOKEN, -1L)
            if (token < -1L) runAlarmAsync(context) {
                val state = LockTrial.read(context)
                if (state.matches(token)) AlarmTrace.received(context, token, state.dueWall, arrival, backup)
                LockTrial.deliver(context, token, notificationService)
            }
            return
        }
        if (intent.action != ACTION_RING && !backup) return
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val trigger = intent.getLongExtra(EXTRA_TRIGGER, -1L)
        if (id <= 0 || trigger <= 0) return

        runAlarmAsync(context) {
            AlarmTrace.received(context, id, trigger, arrival, backup)
            alarmChanges.withLock {
                val alarm = dao.getById(id)?.takeIf { it.isActive } ?: return@runAlarmAsync
                val timing = alarm.timing()
                val now = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                if (!timing.isDue(trigger, now, zone)) {
                    AlarmTrace.note(context, id, "触发时间已失效")
                    // Delayed, obsolete, or affected by a wall-clock / time-zone change.
                    if (timing.expired(now, zone)) dao.consume(alarm)
                    else scheduler.schedule(alarm)
                    return@runAlarmAsync
                }

                // Atomically consume one-shots, and don't lose the next occurrence
                // of a repeating alarm even if the notification cannot be posted.
                if (!timing.repeats && !dao.consume(alarm)) return@runAlarmAsync
                if (timing.repeats && !WakeDelivery.claimRepeat(context, id, trigger)) return@runAlarmAsync
                if (timing.repeats) WakeDelivery.cancel(context, id, trigger)
                else scheduler.cancel(alarm)
                try {
                    notificationService.showFullScreenNotification(id, due = trigger)
                } finally {
                    if (timing.repeats) scheduler.schedule(alarm)
                }
            }
        }
    }
}
