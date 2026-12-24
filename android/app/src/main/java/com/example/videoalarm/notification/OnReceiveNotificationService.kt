package com.example.videoalarm.notification

import android.annotation.SuppressLint
import android.app.NotificationManager
import com.example.videoalarm.LinkedClock
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.FullScreenActivity
import com.example.videoalarm.LockScreenAlarmActivity
import com.example.videoalarm.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class OnReceiveNotificationService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun launch(id: Long, automatic: Boolean, due: Long): PendingIntent {
        val target = if (automatic) LockScreenAlarmActivity::class.java else FullScreenActivity::class.java
        val intent = Intent(context, target).apply {
            data = Uri.parse("videoalarm://play/$id/$automatic/$due")
            putExtra(EXTRA_ID, id)
            putExtra(OCCURRENCE, due)
            putExtra(CREATED, SystemClock.elapsedRealtime())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showFullScreenNotification(alarmId: Long, allowVideo: Boolean = true, due: Long = 0L) =
        post(alarmId, false, allowVideo, due)

    // Failures never open a second player. Use the channel's alarm tone and respect mute.
    fun reportPlaybackError(alarmId: Long, due: Long, hadAudio: Boolean) {
        if (LinkedClock.find(context, alarmId, due)?.quietDelivery == true) {
            if (hadAudio && AudioBackup.enabled(context)) post(alarmId, true, false)
            else AudioBackup.alert(context, alarmId, due)
        } else post(alarmId, true, false)
    }

    @SuppressLint("MissingPermission")
    private fun post(id: Long, failed: Boolean, allowVideo: Boolean, due: Long = 0L): Boolean {
        val permissions = AlarmPermissions.read(context)
        var status = permissions.deliveryReason(allowVideo)
        if (!permissions.canNotify) {
            AlarmTrace.note(context, id, status)
            return false
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val quiet = LinkedClock.find(context, id, due)?.quietDelivery == true
        val linked = useQuietChannel(quiet, AudioBackup.enabled(context),
            allowVideo && permissions.canShowFullScreen && permissions.linkHigh)
        if (quiet && !linked) status = "全屏或联动通知不可用，已请求普通声音提醒"
        if (linked) {
            val channel = manager.getNotificationChannel(LINK_CHANNEL)
            if (channel == null || channel.importance == NotificationManager.IMPORTANCE_NONE) {
                AlarmTrace.note(context, id, "联动视频播放通知已停用")
                return false
            }
            if (channel.sound != null) AlarmTrace.note(context, id, "联动通知有提示音，请检查通知类别")
            if (!permissions.linkHigh) status = "联动通知重要性较低，仅发通知"
        }
        val builder = NotificationCompat.Builder(context, if (linked) LINK_CHANNEL else FULLSCREEN_CHANNEL_ID)
            .setSmallIcon(R.drawable.alarmicon)
            .setContentTitle(if (id < -1) "锁屏闹钟测试" else "视频闹钟")
            .setContentText(if (failed) "视频无法播放，请检查闹钟设置" else "时间到了，点按播放")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setTimeoutAfter(5 * 60_000L)
            .addExtras(android.os.Bundle().apply { putLong(OCCURRENCE, due) })
            .setAutoCancel(!linked)
        if (!failed) {
            builder.setContentIntent(launch(id, false, due))
            if (allowVideo && permissions.canShowFullScreen && (!quiet || permissions.linkHigh)) builder.setFullScreenIntent(launch(id, true, due), true)
        }
        fun publish() = synchronized(AudioBackup) {
            manager.notify(id.toString(), NOTICE, builder.build())
            if (linked) AudioBackup.arm(context, id, due)
        }
        return try {
            publish()
            AlarmTrace.note(context, id, if (failed) "已请求声音提醒" else status)
            true
        } catch (_: SecurityException) {
            AlarmTrace.note(context, id, "系统拒绝通知或全屏请求")
            // Revocation between the check and notify: retry only as an ordinary notification.
            if (!failed && AlarmPermissions.read(context).canNotify) {
                builder.setFullScreenIntent(null, false)
                try {
                    publish()
                    true
                } catch (_: SecurityException) {
                    false
                }
            } else false
        }
    }

    companion object {
        const val FULLSCREEN_CHANNEL_ID = "FullScreen_channel"
        const val LINK_CHANNEL = "video_clock_pair"
        const val OCCURRENCE = "video_due"
        const val EXTRA_ID = "alarmId"
        const val CREATED = "created"
        internal const val NOTICE = 1
        fun dismiss(context: Context, id: Long) = synchronized(AudioBackup) {
            AudioBackup.cancel(context, id)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(id.toString(), NOTICE)
        }
    }
}
