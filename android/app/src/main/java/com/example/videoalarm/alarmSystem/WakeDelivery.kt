package com.example.videoalarm.alarmSystem

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.example.videoalarm.AlarmTrace

/** A second, independently cancellable timer for the affected model only. */
internal object WakeDelivery {
    const val BACKUP = "backup"
    const val DUE = "due_wall"
    const val DELAY = 2_000L
    private const val TABLE = "wake_delivery"

    fun affected(model: String) = model.equals("V2453A", ignoreCase = true)
    fun deadline(wall: Long, elapsed: Long, due: Long) =
        elapsed + (due - wall).coerceAtLeast(0L) + DELAY

    private fun timer(c: Context, id: Long, due: Long, original: Intent? = null): PendingIntent? {
        val intent = Intent(c, AlarmReceiver::class.java).apply {
            action = "com.example.videoalarm.BACKUP"
            data = Uri.parse("videoalarm://backup/$id/$due")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            if (original != null) {
                putExtras(original)
                putExtra(BACKUP, true)
                putExtra(DUE, due)
            }
        }
        val flags = if (original == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getBroadcast(c, 0, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun remove(c: Context, id: Long, due: Long) {
        timer(c, id, due)?.let {
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it)
            it.cancel()
        }
    }

    @Synchronized fun arm(c: Context, id: Long, due: Long, original: Intent) {
        if (!affected(Build.MODEL)) return
        val prefs = c.getSharedPreferences(TABLE, Context.MODE_PRIVATE)
        val key = "pending:$id"
        val previous = prefs.getLong(key, 0L)
        try {
            if (previous > 0L && previous != due) remove(c, id, previous)
            val clock = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            clock.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                deadline(System.currentTimeMillis(), SystemClock.elapsedRealtime(), due),
                checkNotNull(timer(c, id, due, original))
            )
            prefs.edit().putLong(key, due).apply()
            if (previous != due) AlarmTrace.note(c, id, "应用主定时和备用唤醒已登记")
        } catch (_: RuntimeException) {
            // Failure of the supplemental timer must never undo a registered alarm clock.
            AlarmTrace.note(c, id, "应用主定时已登记，备用不可用")
        }
    }

    @Synchronized fun cancel(c: Context, id: Long, expected: Long? = null) {
        if (!affected(Build.MODEL)) return
        val prefs = c.getSharedPreferences(TABLE, Context.MODE_PRIVATE)
        val key = "pending:$id"
        val due = prefs.getLong(key, 0L)
        if (due == 0L || (expected != null && expected != due)) return
        prefs.edit().remove(key).apply()
        runCatching { remove(c, id, due) }
    }

    // Only repeats need a separate claim. Room atomically disables one-shots and
    // the trial has its own synchronized state transition.
    fun fresh(previous: Long, due: Long) = due > 0 && previous != due

    @Synchronized fun claimRepeat(c: Context, id: Long, due: Long): Boolean {
        val prefs = c.getSharedPreferences(TABLE, Context.MODE_PRIVATE)
        val key = "fired:$id"
        if (!fresh(prefs.getLong(key, 0L), due)) return false
        prefs.edit().putLong(key, due).apply()
        return true
    }
}
