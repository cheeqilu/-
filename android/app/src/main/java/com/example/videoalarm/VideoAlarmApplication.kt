package com.example.videoalarm

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import com.example.videoalarm.notification.OnReceiveNotificationService
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class VideoAlarmApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            OnReceiveNotificationService.FULLSCREEN_CHANNEL_ID,
            "视频闹钟",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "到点提醒和锁屏播放"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
        manager.createNotificationChannel(NotificationChannel(
            OnReceiveNotificationService.LINK_CHANNEL, "联动视频播放", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "手机时钟只振动，本应用播放视频原声"
            setSound(null, null)
            enableVibration(false)
        })
    }
}
