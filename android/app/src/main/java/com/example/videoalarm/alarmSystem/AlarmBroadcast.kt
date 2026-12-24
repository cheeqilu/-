package com.example.videoalarm.alarmSystem

import android.content.BroadcastReceiver
import android.content.Context
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "AlarmBroadcast"

/** Keep the receiver and CPU alive only while looking up and dispatching alarms. */
internal fun BroadcastReceiver.runAlarmAsync(context: Context, task: suspend () -> Unit) {
    val wakeLock = try {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VideoAlarm:dispatch").apply {
            setReferenceCounted(false)
            acquire(9_000L)
        }
    } catch (ex: SecurityException) {
        Log.w(TAG, "Cannot hold wake lock", ex)
        null
    }
    val result = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            withTimeout(8_000L) { task() }
        } catch (ex: Exception) {
            Log.e(TAG, "Alarm broadcast could not finish", ex)
        } finally {
            try {
                if (wakeLock?.isHeld == true) wakeLock.release()
            } finally {
                result.finish()
            }
        }
    }
}
