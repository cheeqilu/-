package com.example.videoalarm.alarmSystem

import android.content.Context
import com.example.videoalarm.notification.OnReceiveNotificationService
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.TimePickerState
import androidx.room.withTransaction
import com.example.videoalarm.data.Alarm
import com.example.videoalarm.data.AlarmDatabase
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

class AlarmTimeEditor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AlarmDatabase,
    private val scheduler: AlarmScheduler
) {
    // Persist only the confirmed preview. Never advance a stale preview another day or week.
    internal suspend fun save(original: Alarm, draft: AlarmTiming, due: Long) = alarmChanges.withLock {
        var attempted: Alarm? = null
        try {
            db.withTransaction {
                val dao = db.alarmDao()
                val current = checkNotNull(dao.getById(original.id))
                check(current.timing() == original.timing() && current.daysOfWeek == draft.weekdays)
                check(draft.nextAfter(System.currentTimeMillis(), ZoneId.systemDefault()) == due)
                val changed = current.copy(
                    clockTime = TimePickerState(draft.time.hour, draft.time.minute, true),
                    date = DatePickerState(Locale.getDefault(), initialSelectedDateMillis = draft.utcDateMillis),
                    isActive = true
                )
                dao.update(changed)
                attempted = current
                // The primary PendingIntent is replaced by id. WakeDelivery replaces its
                // backup by (id, due). Do not cancel a working timer before registration.
                check(scheduler.schedule(changed))
                check(System.currentTimeMillis() < due)
            }
        } catch (failure: Exception) {
            // Room rolls back the row. Undo any changes made outside SQLite as well.
            attempted?.let { previous ->
                if (previous.isActive && previous.nextTriggerMillis() != null) scheduler.schedule(previous)
                else scheduler.cancel(previous)
            }
            throw failure
        }
        // Remove only the previous notification before a receiver can post the new one.
        runCatching { OnReceiveNotificationService.dismiss(context, original.id) }
        Unit
    }
}
