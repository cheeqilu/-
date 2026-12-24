package com.example.videoalarm.alarmSystem

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.videoalarm.MainActivity
import com.example.videoalarm.data.Alarm
import com.example.videoalarm.data.AlarmDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId
import javax.inject.Inject

// Serialize restore, retiming and broadcast delivery. In particular, an old
// receiver must never cancel or re-arm the same id after an edit commits.
internal val alarmChanges = Mutex()

class AndroidAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AlarmDao
) : AlarmScheduler {
    private val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val openAlarms by lazy {
        PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
    }

    // Extras are not part of a PendingIntent's identity. Keep the complete Long id
    // in its data URI so updating one timer cannot overwrite another.
    private fun operation(id: Long) = Intent(context, AlarmReceiver::class.java).apply {
        action = ACTION_RING
        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        data = Uri.parse("videoalarm://${context.packageName}/alarm/$id")
        putExtra(EXTRA_ID, id)
    }

    override fun schedule(item: Alarm): Boolean {
        if (!item.isActive || item.id <= 0) return false
        val trigger = item.nextTriggerMillis() ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !manager.canScheduleExactAlarms()
            ) return false

            val intent = operation(item.id).putExtra(EXTRA_TRIGGER, trigger)
            val pending = PendingIntent.getBroadcast(
                context, 0, intent, FLAGS or PendingIntent.FLAG_UPDATE_CURRENT
            )
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, openAlarms), pending)
            WakeDelivery.arm(context, item.id, trigger, intent)
            true
        } catch (ex: SecurityException) {
            // Access may be revoked between checking and scheduling.
            Log.w(TAG, "Exact alarm access unavailable", ex)
            false
        } catch (ex: IllegalStateException) {
            Log.w(TAG, "System rejected alarm ${item.id}", ex)
            false
        }
    }

    override fun cancel(item: Alarm) {
        WakeDelivery.cancel(context, item.id)
        val pending = PendingIntent.getBroadcast(
            context, 0, operation(item.id), FLAGS or PendingIntent.FLAG_NO_CREATE
        ) ?: return
        manager.cancel(pending)
        pending.cancel()
    }

    override suspend fun restore() = withContext(Dispatchers.IO) {
        alarmChanges.withLock {
            for (item in dao.activeAlarms()) {
                ensureActive()
                val now = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val timing = item.timing()
                if (timing.expired(now, zone)) {
                    if (dao.consume(item)) cancel(item)
                } else if (timing.nextAfter(now, zone) != null) {
                    // Missing permission leaves the original user choice intact.
                    // A subsequent grant or resume can retry registration.
                    if (!schedule(item)) Log.w(TAG, "Could not restore alarm ${item.id}")
                }
                // A just-due one-shot may still be queued for AlarmReceiver.
            }
        }
    }

    internal companion object {
        private const val TAG = "AlarmScheduler"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE
        const val ACTION_RING = "com.example.videoalarm.RING"
        const val EXTRA_ID = "ALARM_ID"
        const val EXTRA_TRIGGER = "ALARM_TRIGGER_AT"
    }
}
