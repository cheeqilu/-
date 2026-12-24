package com.example.videoalarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import com.example.videoalarm.notification.OnReceiveNotificationService

/** Read again at delivery time. A settings screen result is never proof of a grant. */
data class AlarmPermissions(
    val exactAlarms: Boolean,
    val notifications: Boolean,
    val channelEnabled: Boolean,
    val highImportance: Boolean,
    val fullScreen: Boolean,
    val lockScreenVideo: Boolean = false,
    val clockGrant: Boolean = false,
    val newLinks: Boolean = true,
    val linkHigh: Boolean = false,
    val linkSilent: Boolean = false
) {
    val canNotify get() = notifications && channelEnabled
    val canSchedule get() = exactAlarms && canNotify
    val canShowFullScreen get() = lockScreenVideo && fullScreen && canNotify && highImportance

    val linkBlocker: String? get() = when {
        !newLinks -> "请在权限页开启「允许新建联动」"
        !clockGrant -> "系统未授予设置时钟权限，请查看应用系统设置"
        !exactAlarms -> "请允许精确闹钟"
        !notifications -> "请打开应用通知"
        !channelEnabled || !highImportance -> "请允许视频闹钟通知并设为高重要性"
        !fullScreen -> "请允许系统全屏提醒"
        !lockScreenVideo -> "请开启应用内锁屏播放"
        !linkHigh -> "请允许联动视频播放通知并设为高重要性"
        else -> null
    }

    fun deliveryReason(allowVideo: Boolean = true) = when {
        !notifications -> "通知权限关闭"
        !channelEnabled -> "闹钟通知类别关闭"
        !lockScreenVideo -> "仅通知 · 应用锁屏开关关闭"
        !fullScreen -> "仅通知 · 系统全屏提醒未授权"
        !highImportance -> "仅通知 · 通知重要性不足"
        !allowVideo -> "仅通知 · 测试启动时未允许全屏"
        else -> "已向系统请求全屏"
    }

    companion object {
        private const val LOCK_SCREEN_VIDEO = "allow_lock_screen_video"
        private const val GUIDE_SEEN = "guide_seen"

        private fun preferences(context: Context) =
            context.getSharedPreferences("alarm_privacy", Context.MODE_PRIVATE)

        fun guideSeen(context: Context) = preferences(context).getBoolean(GUIDE_SEEN, false)

        fun markGuideSeen(context: Context) {
            preferences(context).edit().putBoolean(GUIDE_SEEN, true).apply()
        }

        fun setNewLinks(context: Context, allowed: Boolean) {
            preferences(context).edit().putBoolean("allow_pair_requests", allowed).apply()
            if (!allowed) com.example.videoalarm.trial.WakeProfiles.choose(context, false)
        }

        fun setLockScreenVideo(context: Context, allowed: Boolean) {
            preferences(context).edit().putBoolean(LOCK_SCREEN_VIDEO, allowed).apply()
        }

        fun read(context: Context): AlarmPermissions {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val importance = manager.getNotificationChannel(
                OnReceiveNotificationService.FULLSCREEN_CHANNEL_ID
            )?.importance ?: NotificationManager.IMPORTANCE_NONE
            val link = manager.getNotificationChannel(OnReceiveNotificationService.LINK_CHANNEL)
            val postGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            return AlarmPermissions(
                exactAlarms = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    alarms.canScheduleExactAlarms(),
                notifications = postGranted && manager.areNotificationsEnabled(),
                channelEnabled = importance > NotificationManager.IMPORTANCE_NONE,
                highImportance = importance >= NotificationManager.IMPORTANCE_HIGH,
                fullScreen = fullScreenGrant { manager.canUseFullScreenIntent() },
                lockScreenVideo = preferences(context).getBoolean(LOCK_SCREEN_VIDEO, false),
                clockGrant = context.checkSelfPermission(Manifest.permission.SET_ALARM) == PackageManager.PERMISSION_GRANTED,
                newLinks = preferences(context).getBoolean("allow_pair_requests", true),
                linkHigh = (link?.importance ?: 0) >= NotificationManager.IMPORTANCE_HIGH,
                linkSilent = link != null && link.sound == null && !link.shouldVibrate()
            )
        }
    }
}

/** Android 14 introduced a separate system grant. Never query the method on older devices. */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, lambda = 1)
internal fun fullScreenGrant(sdk: Int = Build.VERSION.SDK_INT, query: () -> Boolean): Boolean =
    sdk < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || query()
