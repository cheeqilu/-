package com.example.videoalarm.trial

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.videoalarm.*

@Composable
internal fun wakeSnapshot(): WakeProfile {
    val context = LocalContext.current
    var profile by remember(context) { mutableStateOf(WakeProfiles.read(context)) }
    DisposableEffect(context) {
        val store = WakeProfiles.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            profile = WakeProfiles.read(context)
        }
        store.registerOnSharedPreferenceChangeListener(listener)
        profile = WakeProfiles.read(context)
        onDispose { store.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return profile
}

@Composable
internal fun WakeAdvice(profile: WakeProfile, access: AlarmPermissions, reviewTests: () -> Unit, pending: Boolean) {
    val context = LocalContext.current
    val device = remember {
        DeviceGuide.detect(Build.BRAND, Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT)
    }
    val reason = access.linkBlocker
    val message = when {
        !access.canSchedule || !access.canShowFullScreen -> "先检查通知、精确闹钟、全屏提醒及应用锁屏开关。"
        profile.enabled && reason != null -> "联动唤醒已暂停。" + reason
        profile.enabled -> "已启用联动唤醒。保存时会提示设置手机时钟。已有闹钟请点「待联动」补设下一次。"
        profile.canEnable -> "两轮联动均通过，可启用联动唤醒。"
        profile.result == WakeResult.LINK_PASS -> "联动通过 1/2。核实上一轮已关闭后，再测试一次。"
        profile.result == WakeResult.STANDARD_OK -> "标准唤醒已通过，继续使用应用闹钟。"
        profile.result == WakeResult.TRY_LINK -> "标准唤醒未通过，建议测试手机时钟联动。"
        profile.result == WakeResult.LINK_FAIL -> "联动未通过。核对时钟是否只振动、锁屏权限和后台限制后再测。"
        profile.result == WakeResult.CHECK_SETTINGS -> "结果不足以判断唤醒能力，请检查权限、音量及锁屏状态后重测。"
        else -> "先测标准唤醒。若息屏后无法自动播放，再测试手机时钟联动。"
    }
    Text(device.deviceLabel + " · " + device.androidVersion, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    if (profile.delayMs >= 0) Text("上轮自动播放比设定时间晚 " + profile.delayMs + " 毫秒",
        style = MaterialTheme.typography.bodySmall)
    if (pending) TextButton(onClick = reviewTests) { Text("核对上轮测试的手机时钟") }
    if (profile.canEnable) {
        if (!profile.enabled && reason != null) Text(reason, style = MaterialTheme.typography.bodySmall)
        Text(if (profile.enabled) "关闭此模式不会删除已设置的手机时钟。"
            else "新增、改时或重新开启闹钟后，确认才会请求手机时钟振动。每次只联动下一次。",
            style = MaterialTheme.typography.bodySmall)
        FilledTonalButton(onClick = { WakeProfiles.choose(context, !profile.enabled) },
            enabled = profile.enabled || (reason == null && !pending), modifier = Modifier.fillMaxWidth()) {
            Text(if (profile.enabled) "恢复标准唤醒" else "启用联动唤醒")
        }
    }
}

@Composable
internal fun StandardTestButton(enabled: Boolean, primary: Boolean, start: (Boolean) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var longer by rememberSaveable { mutableStateOf(false) }
    if (primary) Button(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("测试标准唤醒")
    } else FilledTonalButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("重新测试标准唤醒")
    }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("测试本机息屏唤醒") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("本轮只用应用闹钟和内置短片，不启动前台计时，也不设置手机时钟。请避开其他闹钟。")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!longer, { longer = false }, label = { Text("30 秒快测") })
                    FilterChip(longer, { longer = true }, label = { Text("5 分钟息屏") })
                }
                Text("开始后立即锁屏。到点后至少等 15 秒再碰手机。如需按电源键才播放，请如实反馈。")
                Text("通过条件为锁屏自动播放、延迟不超过 10 秒，并且你确认看到了画面、听到了视频原声。系统升级后请重测。")
            }
        }, confirmButton = {
            TextButton(onClick = { open = false; start(longer) }) { Text("开始测试") }
        }, dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } })
}

// Display only from the visible save/enable flow. Never set another app's clock
// from a boot receiver, alarm receiver, or while restoring repeating schedules.
@Composable
internal fun AfterSaveWake(id: Long, due: Long, done: () -> Unit) {
    val context = LocalContext.current
    var handled by rememberSaveable(id, due) { mutableStateOf(false) }
    if (handled) return
    val finish: () -> Unit = {
        if (!handled) {
            handled = true
            done()
        }
    }
    val profile = wakeSnapshot()
    val access = AlarmPermissions.read(context)
    val existing = pendingClocks().any { it.id == id }
    val eligible = offerLink(profile, access.linkBlocker == null, existing, due, System.currentTimeMillis())
    val onDone by rememberUpdatedState(finish)
    if (!eligible) {
        LaunchedEffect(id, due) {
            val message = when {
                !profile.enabled || existing -> "视频闹钟已启用"
                access.linkBlocker != null -> "视频闹钟已启用，联动暂停。" + access.linkBlocker
                else -> "视频闹钟已启用。仅能联动最近一次同一时刻，至少提前 30 秒。"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
            onDone()
        }
        return
    }
    val link = remember(id, due) { ClockLink.create(id, due) }
    val at = java.time.Instant.ofEpochMilli(due).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MM/dd HH:mm"))
    var sent by remember(id, due) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = finish, title = { Text("同时启用联动唤醒") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("视频闹钟已保存。手机时钟仅联动下一次 $at，请核对编号 " + link.label + "，设置为无铃声、开启振动。")
                Text("部分手机会直接保存。重复闹钟的后续日期需再次联动。关闭视频会请求停止同编号的时钟。")
                Text(com.example.videoalarm.notification.AudioBackup.description(context))
            }
        }, confirmButton = {
            TextButton(enabled = !sent, onClick = {
                if (!sent) {
                    sent = true
                    if (offerLink(WakeProfiles.read(context), AlarmPermissions.read(context).linkBlocker == null,
                            LinkedClock.pending(context).any { it.id == id }, due, System.currentTimeMillis())) {
                        LinkedClock.pair(context, link, due)
                    } else android.widget.Toast.makeText(context, "时间或设置有变，请回到首页核对", android.widget.Toast.LENGTH_LONG).show()
                    finish()
                }
            }) { Text("确认并打开时钟") }
        }, dismissButton = { TextButton(onClick = finish) { Text("仅用应用闹钟") } })
}
