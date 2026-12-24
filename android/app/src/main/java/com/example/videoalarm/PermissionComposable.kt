package com.example.videoalarm

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import com.example.videoalarm.ui.theme.ThemeButton
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.example.videoalarm.navigation.NavigationDestination
import com.example.videoalarm.trial.TrialPanel
import com.example.videoalarm.notification.AudioBackup
import com.example.videoalarm.notification.OnReceiveNotificationService

object PermissionDestination : NavigationDestination {
    override val route = "permission"
    override val titleRes = R.string.permission
}

@Composable
fun PermissionComposable(firstVisit: Boolean = false, onPermissionsGranted: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    var state by remember { mutableStateOf(AlarmPermissions.read(context)) }
    var section by rememberSaveable { mutableStateOf(0) }
    val pageScroll = rememberScrollState()
    val requested = pendingClocks()
    LaunchedEffect(section) {
        pageScroll.scrollTo(0)
        state = AlarmPermissions.read(context)
    }
    var permissionAsked by rememberSaveable { mutableStateOf(false) }
    val notificationRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { state = AlarmPermissions.read(context) }

    // Refresh only. Entering the page, pressing Back and denying access must never open a prompt.
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state = AlarmPermissions.read(context)
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 20.dp)) {
            val c = MaterialTheme.colorScheme
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("权限与隐私", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                ThemeButton()
            }
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(c.surfaceContainer).padding(5.dp).selectableGroup()) {
                listOf("权限", "时钟联动", "测试记录").forEachIndexed { index, name ->
                    val selected = section == index
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                        .background(if (selected) c.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(selected, role = Role.Tab, onClick = { section = index })
                        .padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text(name, style = MaterialTheme.typography.labelLarge,
                            color = if (selected) c.onPrimaryContainer else c.onSurfaceVariant)
                    }
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(pageScroll).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val guide = remember {
                    DeviceGuide.detect(Build.BRAND, Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT)
                }
                Text(guide.deviceLabel + " · " + guide.androidVersion,
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                Text(state.linkBlocker ?: "联动基本条件已满足。手机时钟是否保存、振动和关闭仍需核实。",
                    color = c.primary, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(c.secondaryContainer).padding(horizontal = 14.dp, vertical = 12.dp))
                if (section == 2) {
                    AlarmTrace.Panel()
                    TrialPanel(state)
                } else if (section == 1) {
                    Text("手机时钟只振动", style = MaterialTheme.typography.titleLarge)
                    Text(if (state.clockGrant) "设置时钟权限 · 已授予" else "设置时钟权限 · 系统未授予")
                    Text("SET_ALARM 是安装时声明的普通权限，通常没有单独授权弹窗。用户确认后才请求设置或按编号停止闹钟。不读取其他闹钟，不发送视频。")
                    Row(Modifier.fillMaxWidth().toggleable(
                        value = state.newLinks, role = Role.Switch,
                        onValueChange = {
                            AlarmPermissions.setNewLinks(context, it)
                            state = AlarmPermissions.read(context)
                        }), verticalAlignment = Alignment.CenterVertically) {
                        Text("允许新建联动", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(checked = state.newLinks, onCheckedChange = null)
                    }
                    Text("关闭后不再新建联动。不会取消已设置的闹钟，也不影响关闭现有联动。")
                    var backup by remember { mutableStateOf(AudioBackup.enabled(context)) }
                    Row(Modifier.fillMaxWidth().toggleable(value = backup, role = Role.Switch,
                        onValueChange = {
                            AudioBackup.setEnabled(context, it)
                            backup = it
                        }), verticalAlignment = Alignment.CenterVertically) {
                        Text("联动备用铃声", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(checked = backup, onCheckedChange = null)
                    }
                    Text(AudioBackup.description(context))
                    if (backup && !AudioBackup.channelHasSound(context)) {
                        Text("「视频闹钟」通知类别可能无声，请开启通知音并提高重要性。", color = c.error)
                        FilledTonalButton(onClick = {
                            context.openAlarmSettings(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        }) { Text("检查备用通知音") }
                    }
                    Text("请检查「视频闹钟」通知音及音量。应用无法判断音轨内容是否静音。若系统没有投递闹钟，备用铃声也无法启动。")
                    Text("本机联动请求", style = MaterialTheme.typography.titleMedium)
                    Text("这里显示本应用发出的请求，手机时钟的实际状态请按编号核对。")
                    if (requested.isEmpty()) Text("当前没有待处理的联动请求。")
                    LinkedClock.prefs(context).getString("last_confirmed", null)?.let {
                        Text("最近由用户确认已关闭或未创建 · " + it)
                    }
                    requested.forEach { link -> androidx.compose.runtime.key(link.label) { ClockReviewCard(link) } }
                    FilledTonalButton(onClick = { LinkedClock.showClock(context) }) { Text("打开手机时钟核对") }
                    Text("设置与关闭", style = MaterialTheme.typography.titleMedium)
                    Text("1. 在权限页检查通知、精确闹钟、全屏提醒和应用锁屏播放。允许手机时钟振动，确认闹钟音量和视频音轨有声。")
                    Text("2. 首页点「系统闹钟联动测试」，或在已启用的视频闹钟下点「联动下次 · 只振动」。仅向时钟传时间、随机编号、无铃声和振动选项。")
                    Text("3. 选择自带时钟，核对一次性闹钟的时间、VA 编号、铃声为无、振动已开。部分手机会直接保存，不要重复添加。")
                    Text("4. 锁屏后等待。点「关闭视频闹钟」会停止本次播放、清理应用任务并请求停止同编号的时钟。若手机提示，请解锁后仅确认这个编号。")
                    Text("5. 若振动继续或仍有记录，请在自带时钟按编号手动停止或删除。关闭请求不等于删除记录，不能强行结束手机时钟进程。")
                    Text("6. 停用前先处理联动，再关视频闹钟开关。退出联动请关「允许新建联动」。删除、卸载、改时间或撤销权限前，核对手机时钟，避免遗留提醒。重复闹钟仅联动一次。")
                    FilledTonalButton(onClick = { section = 0 }) { Text("检查权限和通知类别") }
                    FilledTonalButton(onClick = { section = 2 }) { Text("测试与触发记录") }
                } else {
                Text(guide.versionHint)
                Text("不同品牌的时钟对静音、振动和按编号关闭的支持可能不同。换机或升级系统后，建议连续两次锁屏测试，分别核对亮屏、视频声音和关闭结果。")
                if (firstVisit) Text("可以跳过，稍后从首页「权限」回来设置。")
                Text("按下面各项打开系统设置，同一入口也可以关闭。先取消联动和已有闹钟，再撤销权限。")
                FilledTonalButton(onClick = { section = 1 }) { Text("设置或取消手机时钟联动") }
                Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("本机设置建议", style = MaterialTheme.typography.titleMedium)
                        guide.steps.forEachIndexed { i, step -> Text("${i + 1}. $step") }
                        Text(guide.disclaimer, style = MaterialTheme.typography.bodySmall)
                        FilledTonalButton(onClick = {
                            context.openAlarmSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        }) { Text("打开本应用系统设置") }
                    }
                }
                Text("闹钟所需权限", style = MaterialTheme.typography.titleLarge)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AccessCard(
                        "精确闹钟", if (state.exactAlarms) "已允许" else "未允许",
                        "进入「闹钟和提醒」允许本应用。撤销会清除应用未来的精确定时，不会撤销手机时钟。重新允许后请打开应用并核对下一次提醒。",
                        "管理精确闹钟"
                    ) { context.openAlarmSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) }
                }
                val canRequest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !permissionAsked && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                AccessCard(
                    "应用通知", if (state.notifications) "已开启" else "已关闭",
                    "到点后显示闹钟通知。关闭后无法通过通知提醒或打开锁屏视频。",
                    if (canRequest) "申请通知权限" else "管理应用通知"
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canRequest) {
                        permissionAsked = true
                        notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.openAlarmSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    }
                }
                if (state.notifications) {
                    AccessCard(
                        "视频闹钟通知", when {
                            !state.channelEnabled -> "已关闭"
                            state.highImportance -> "高重要性"
                            else -> "重要性较低"
                        },
                        "请检查声音和振动。锁屏自动播放需要允许该类通知弹出。",
                        "调整提醒方式"
                    ) { context.openAlarmSettings(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS) }
                }
                AccessCard(
                    "联动视频播放", when {
                        !state.linkHigh -> "请允许弹出"
                        !state.linkSilent -> "请检查提示音"
                        else -> "已就绪"
                    },
                    "联动专用通知类别。请开启通知，允许高重要性弹出，提示音选无，振动关闭。视频原声由播放器输出，振动交给手机时钟。仅关闭该类别不会取消手机时钟。",
                    "管理联动通知"
                ) { context.openAlarmSettings(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, OnReceiveNotificationService.LINK_CHANNEL) }
                Text("锁屏播放（可选）", style = MaterialTheme.typography.titleLarge)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    AccessCard(
                        "系统全屏提醒", if (state.fullScreen) "已允许" else "未允许",
                        "允许闹钟在锁屏时打开全屏页面。还需单独开启下方的视频开关。",
                        "管理全屏提醒"
                    ) { context.openAlarmSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) }
                }
                Text("锁屏播放默认关闭。开启后手机仍会锁定，但旁人能看到和听到视频，请避免选择私密内容。")
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = state.lockScreenVideo,
                        role = Role.Switch,
                        onValueChange = {
                            AlarmPermissions.setLockScreenVideo(context, it)
                            state = AlarmPermissions.read(context)
                        }
                    ).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("允许锁屏自动播放视频", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = state.lockScreenVideo, onCheckedChange = null)
                }
                Text(
                    when {
                        !state.lockScreenVideo -> "关闭时只发提醒。点按通知并解锁后才能观看。"
                        !state.canSchedule -> "请先开启精确闹钟和通知，才能安排提醒。"
                        !state.canShowFullScreen -> "请检查全屏权限和通知重要性。当前只能通过通知打开视频。"
                        else -> "已允许锁屏播放。系统仍可能只显示通知。"
                    }, color = MaterialTheme.colorScheme.primary
                )
                Text("其他权限与隐私", style = MaterialTheme.typography.titleMedium)
                Text("调用手机时钟的普通权限随安装声明。进入「时钟联动」可单独关闭新建请求，或处理已有联动。")
                Text("开机恢复、短时 CPU 唤醒和 30 秒前台测试服务通常无需单独授权。前台测试可从通知或倒计时页取消。正式联动不启动前台测试服务。")
                Text("只复制你选中的视频到本机应用目录。不申请整个相册、联网、位置、悬浮窗或无障碍权限。息屏时请避免播放私人内容。")
                Button(onClick = { section = 1 }, modifier = Modifier.fillMaxWidth()) { Text("下一步 · 时钟联动") }
                }
            }
            Button(
                onClick = onPermissionsGranted, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 15.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            ) {
                Text(if (firstVisit) "进入首页" else "完成")
            }
        }
    }
}

@Composable
private fun AccessCard(title: String, status: String, message: String, button: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 5.dp))
            }
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton(onClick = onClick) { Text(button) }
        }
    }
}

private fun Context.openAlarmSettings(action: String, channel: String = OnReceiveNotificationService.FULLSCREEN_CHANNEL_ID) {
    val intent = Intent(action).apply {
        when (action) {
            Settings.ACTION_APP_NOTIFICATION_SETTINGS -> putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS -> {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channel)
            }
            else -> data = Uri.fromParts("package", packageName, null)
        }
    }
    try {
        startActivity(intent)
    } catch (_: RuntimeException) {
        Toast.makeText(this, "手机不支持此快捷入口，请从应用信息或系统特殊权限中手动设置", Toast.LENGTH_LONG).show()
        if (action != Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            openAlarmSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }
}
