package com.example.videoalarm.trial

import android.content.Context
import com.example.videoalarm.ClockLink
import com.example.videoalarm.LinkedClock
import com.example.videoalarm.pendingClocks
import com.example.videoalarm.ClockReviewDialog
import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.videoalarm.AlarmTrace
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.data.AlarmRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class TrialViewModel @Inject constructor(repo: AlarmRepository) : ViewModel() {
    val choices = repo.getAllAlarmStream().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
}

@Composable
private fun trialSnapshot(context: Context): TrialState {
    var state by remember(context) { mutableStateOf(LockTrial.read(context)) }
    DisposableEffect(context) {
        val prefs = LockTrial.preferences(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            state = LockTrial.read(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        state = LockTrial.read(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

@Composable
fun TrialPanel(permissions: AlarmPermissions, openGuide: (() -> Unit)? = null) {
    val context = LocalContext.current
    val state = trialSnapshot(context)
    val compact = openGuide != null
    val profile = wakeSnapshot()
    val tests = pendingClocks().filter { it.id < -1 }
    var review by rememberSaveable { mutableStateOf(false) }
    if (review && tests.isNotEmpty()) ClockReviewDialog(tests,
        "清理上轮试响，避免旧时钟干扰本次检测。") { review = false }
    LaunchedEffect(tests.isEmpty()) { if (tests.isEmpty()) review = false }
    var now by remember(state.token) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var expandedTests by rememberSaveable { mutableStateOf(false) }
    var problem by remember(state.token) { mutableStateOf(false) }
    var source by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(state.token, state.stage, state.feedback) {
        if (state.stage == TrialStage.WAITING && state.feedback == Feedback.NONE) {
            do {
                now = SystemClock.elapsedRealtime()
                delay(250)
            } while (state.pending(now))
        }
    }
    val pending = state.pending(now)
    val needsFeedback = state.needsFeedback(now)
    val ready = permissions.canSchedule
    val mode = if (permissions.canShowFullScreen && (!pending || state.allowVideo)) "锁屏视频" else "仅通知"
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!pending && !needsFeedback) {
                WakeAdvice(profile, permissions, { review = true }, tests.isNotEmpty())
            }
            if (pending) {
                Text(state.modeName + "进行中" + if (state.linked) "" else " · 未调用手机时钟",
                    style = MaterialTheme.typography.titleMedium)
                val remaining = state.remaining(now)
                Text(if (remaining > 0) "请手动锁屏 · ${remaining} 秒后提醒" else "等待系统触发…",
                    style = MaterialTheme.typography.titleMedium)
                if (state.linked) {
                    Text("系统时钟 ${clockLabel(state.clockAt)} · 视频 ${clockLabel(state.dueWall)}")
                    val pair = LinkedClock.find(context, state.token, state.dueWall)
                    if (pair != null) Text("请核对手机时钟编号 " + pair.label + "，铃声为无，振动已开。")
                    Text("取消会同步请求停止本次手机闹钟。若仍启用，请在时钟里手动停止。", style = MaterialTheme.typography.bodySmall)
                }
                LinearProgressIndicator(progress = { (remaining * 1000f / state.duration).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("当前方式：$mode。结束或取消后可再次测试。", style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = {
                    LockTrial.finish(context, state.token)
                    if (state.linked) LinkedClock.dismiss(context, state.token, state.dueWall)
                }) { Text(if (state.linked) "取消联动测试" else "取消测试") }
            } else {
                var available = true
                if (compact && !needsFeedback) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("锁屏测试", style = MaterialTheme.typography.titleMedium)
                            Text(if (!ready) "待授权" else if (permissions.canShowFullScreen) "已允许锁屏播放" else "仅通知提醒",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { expandedTests = !expandedTests }) {
                            Text(if (expandedTests) "收起" else "更多测试")
                        }
                    }
                }
                if (!compact && !needsFeedback) {
                    Text("锁屏测试", style = MaterialTheme.typography.titleMedium)
                    if (state.feedback != Feedback.NONE) Text(state.advice(), color = MaterialTheme.colorScheme.primary)
                    Text("标准测试使用内置短片。下方视频选项用于联动和排查。")
                    val model: TrialViewModel = hiltViewModel()
                    val alarms by model.choices.collectAsState()
                    val selected = alarms.firstOrNull { it.id == source }
                    available = source == 0L || selected != null
                    var expanded by remember { mutableStateOf(false) }
                    if (alarms.isNotEmpty() || source != 0L) {
                        Box {
                            FilledTonalButton(onClick = { expanded = true }) {
                                val label = if (source == 0L) "内置日出短片" else
                                    selected?.let { it.getTime() + " " + it.name.take(16) } ?: "请重新选择"
                                Text("测试视频 · $label ▾")
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                DropdownMenuItem(text = { Text("内置日出短片 · 8 秒") },
                                    onClick = { source = 0L; expanded = false })
                                alarms.forEach { row ->
                                    DropdownMenuItem(text = { Text(row.getTime() + " " + row.name.take(22)) },
                                        onClick = { source = row.id; expanded = false })
                                }
                            }
                        }
                        if (source != 0L) Text("旁人可能看到和听到所选视频。请避开私人内容。")
                    } else Text("使用内置日出短片和铃声，无需访问相册。")
                    if (!ready) Text("请在权限页开启精确闹钟和通知。")
                    else if (!permissions.canShowFullScreen) Text("当前只能测试通知。要自动播放，请检查权限页的锁屏设置。")
                }
                if (!needsFeedback) {
                    val preferLink = profile.result in setOf(WakeResult.TRY_LINK, WakeResult.LINK_PASS, WakeResult.LINK_FAIL)
                    val more = !compact || expandedTests
                    if (!ready || !permissions.canShowFullScreen) {
                        if (compact) Button(onClick = { openGuide?.invoke() }, modifier = Modifier.fillMaxWidth()) {
                            Text("检查锁屏权限")
                        }
                    } else {
                        if (!preferLink || more) StandardTestButton(tests.isEmpty(), !preferLink) { longer ->
                            problem = !LockTrial.start(context, 0L, longTest = longer)
                        }
                        if ((preferLink && !profile.canEnable) || more) {
                            if (permissions.linkBlocker != null) {
                                Text(permissions.linkBlocker.orEmpty(), color = MaterialTheme.colorScheme.error)
                                if (compact) TextButton(onClick = { openGuide?.invoke() }) { Text("查看权限") }
                            } else if (tests.isEmpty()) {
                                LinkButton(if (compact) 0L else source, available, false) { problem = true }
                            } else Text("先核对旧编号，再开始新一轮联动。", style = MaterialTheme.typography.bodySmall)
                        }
                        if (more) {
                            Text("仅内置短片的标准测试和同一时刻的只振动联动用于推荐。连续两轮联动通过后可启用。其他测试只供排查。",
                                style = MaterialTheme.typography.bodySmall)
                            ForegroundButton(if (compact) 0L else source, available, false) {
                                problem = !LockTrial.start(context, if (compact) 0L else source, foreground = true)
                            }
                        }
                    }
                    if (!compact && ready && (source != 0L || !permissions.canShowFullScreen)) {
                        FilledTonalButton(enabled = available,
                            onClick = { problem = !LockTrial.start(context, source) },
                            modifier = Modifier.fillMaxWidth()) { Text("30 秒单独试响 · 仅排查") }
                    }
                } else {
                    if (state.linked && state.clockResult == ClockResult.UNKNOWN) {
                        Text("系统时钟 · " + clockLabel(state.clockAt), style = MaterialTheme.typography.titleMedium)
                        Text(if (state.quietClock) "请先反馈亮屏和振动，再反馈视频。若按电源键后才亮屏，请勿选择自动亮屏。"
                            else "手机自带闹钟到点后发生了什么？请先反馈时钟，再反馈视频。")
                        ClockResult.entries.drop(1).forEach { result ->
                            FilledTonalButton(onClick = { LockTrial.clockFeedback(context, state.token, result) },
                                modifier = Modifier.fillMaxWidth()) { Text(result.label) }
                        }
                    } else TrialFeedback(state) {
                        AlarmTrace.note(context, state.token, "用户反馈视频：" + when (it) {
                            Feedback.AFTER_WAKE -> "手动重新亮屏后才播放"
                            Feedback.BOTH -> "有画面和声音"
                            Feedback.VIDEO_ONLY -> "只有画面"
                            Feedback.SOUND_ONLY -> "只有声音"
                            else -> "未看到播放"
                        })
                        LockTrial.finish(context, state.token, it)
                    }
                    TextButton(onClick = { LockTrial.finish(context, state.token) }) { Text("跳过反馈 · 不计入检测") }
                }
                if (problem) Text("测试没有启动，请检查权限或等待当前试响结束。", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun TrialFeedback(state: TrialState, submit: (Feedback) -> Unit) {
    if (state.linked) {
        Text("系统时钟反馈：" + state.clockResult.label)
        Text("请只判断视频画面和视频原声，不要把系统铃声算作视频声音。测试后请删除时钟中的测试闹钟。")
    }
    Text("刚才的" + state.modeName, style = MaterialTheme.typography.titleMedium)
    Text(when (state.stage) {
        TrialStage.AUTO_PLAY -> "播放器报告已自动开始播放。"
        TrialStage.UNLOCKED_PLAY -> "开始播放时未检测到锁屏。请检查本机锁屏显示和后台弹出界面权限。"
        TrialStage.MANUAL_PLAY -> "视频由点按通知打开。"
        TrialStage.REQUESTED -> "已请求系统提醒，未记录到视频播放。"
        TrialStage.BLOCKED -> "到点时权限不可用，未发出提醒。"
        TrialStage.FAILED -> "视频加载失败，请改用内置短片。"
        else -> "暂未收到触发记录。提交反馈会结束本次测试。"
    })
    if (!state.locked && state.stage != TrialStage.WAITING)
        Text("触发时未检测到锁屏或息屏。请锁屏后再试。")
    Text("请按手动亮屏前的实际表现反馈，通知音和备用铃声不算视频原声。未锁屏或不确定时请跳过。")
    listOf(
        Feedback.AFTER_WAKE to "手动重新亮屏后才播放",
        Feedback.BOTH to "自动亮屏，有画面和视频原声", Feedback.SOUND_ONLY to "只有声音",
        Feedback.VIDEO_ONLY to "只有画面", Feedback.NO_ALERT to "仅有通知或没有提醒"
    ).forEach { (value, text) ->
        FilledTonalButton(onClick = { submit(value) }, modifier = Modifier.fillMaxWidth()) { Text(text) }
    }
}

internal fun TrialState.advice(): String = (if (linked) "时钟反馈：${clockResult.label}。请清理系统测试闹钟。 " else "") + when (feedback) {
    Feedback.AFTER_WAKE -> "已记录手动亮屏后才播放，本次不计为自动亮屏成功。"
    Feedback.BOTH -> when {
        quietClock && clockResult == ClockResult.WOKE ->
            "已记录视频播放，但仍听到时钟铃声。请在手机时钟里检查本次测试闹钟的铃声。"
        confirmed() && playDelay in 0L..10_000L -> "本轮自动播放及声音已确认。"
        else -> "已记录画面和声音，尚不能确认本轮所有条件都满足。"
    }
    Feedback.SOUND_ONLY -> "请检查系统全屏提醒、应用内锁屏开关和本机的锁屏通知设置。"
    Feedback.VIDEO_ONLY -> "请检查闹钟音量、勿扰模式和视频音轨。应用不会修改系统音量。"
    Feedback.NO_ALERT -> "请核对通知、精确闹钟和本机后台运行选项，再用内置短片复测。"
    Feedback.NONE -> ""
}

@Composable
private fun ForegroundButton(source: Long, enabled: Boolean, previousLinked: Boolean, start: () -> Unit) {
    var explain by rememberSaveable { mutableStateOf(false) }
    FilledTonalButton(onClick = { explain = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("30 秒前台测试")
    }
    if (!explain) return
    AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text("单独测试息屏唤醒") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("只运行这一轮，不调用手机时钟，不修改正式闹钟。")
                if (previousLinked) Text("请先清理上轮手机时钟里的联动闹钟，以免干扰。")
                Text(if (source == 0L) "30 秒后尝试播放内置日出短片。" else "30 秒后尝试播放所选视频，旁人可能看到和听到。")
                Text("测试会显示前台服务通知，并申请最多 40 秒的 CPU 唤醒，短时增加耗电。倒计时内可从通知或应用取消。")
                Text("确认后立即锁屏，等待 45 秒再碰手机。屏幕亮灭、触发时间和窗口焦点只记录在本机，不会自动解锁。")
            }
        },
        confirmButton = { TextButton(enabled = enabled, onClick = { explain = false; start() }) { Text("开始本轮测试") } },
        dismissButton = { TextButton(onClick = { explain = false }) { Text("取消") } }
    )
}

@Composable
private fun LinkButton(source: Long, enabled: Boolean, retry: Boolean, onError: () -> Unit) {
    val context = LocalContext.current
    var clockAt by rememberSaveable { mutableLongStateOf(0L) }
    var stagger by rememberSaveable { mutableStateOf(false) }
    FilledTonalButton(enabled = enabled, onClick = {
        stagger = false
        clockAt = nextClockMinute(System.currentTimeMillis())
    }, modifier = Modifier.fillMaxWidth()) { Text("系统闹钟联动测试") }
    if (clockAt == 0L) return
    val offset = if (stagger) 5_000L else 0L
    AlertDialog(
        onDismissRequest = { clockAt = 0L },
        title = { Text("设置一次联动测试") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (retry) Text("确认后将跳过上轮反馈并开始新测试，触发记录仍可查看。请另行清理上轮手机闹钟。")
                Text("手机时钟    " + clockLabel(clockAt), style = MaterialTheme.typography.titleMedium)
                Text("视频播放    " + clockLabel(clockAt + offset), style = MaterialTheme.typography.titleMedium)
                Text(if (source == 0L && !stagger) "两轮均需自动亮屏，只有手机振动和视频原声。"
                    else "自选视频或错开时间的结果仅供排查，不计入两轮验证。")
                Text("手机时钟只振动，视频由本应用播放并发声。请在时钟中核对铃声为「无」、振动已开，保留 VA 编号。")
                Text("点击「关闭视频闹钟」时会按编号请求停止手机闹钟。若手机要求确认，请仅选择本次编号。")
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(checked = stagger, onCheckedChange = { stagger = it })
                    Text("视频晚 5 秒启动", Modifier.padding(start = 8.dp))
                }
                Text(if (source == 0L) "使用内置日出短片。" else "使用所选闹钟的视频，旁人可能看到和听到。")
                Text("确认后会请求手机时钟设一次闹钟，部分机型会直接保存。只传时间、标签和所选闹钟选项，不发送视频。")
                Text("核对时间并保存后手动锁屏。" + com.example.videoalarm.notification.AudioBackup.description(context) + "请保留可靠的日常闹钟。")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val target = clockAt
                if (target == 0L) return@TextButton
                if (target - System.currentTimeMillis() < 65_000L) {
                    clockAt = nextClockMinute(System.currentTimeMillis())
                    Toast.makeText(context, "时间已更新，请重新确认", Toast.LENGTH_SHORT).show()
                } else {
                    clockAt = 0L
                    if (LockTrial.start(context, source, target, offset, quietClock = true)) {
                        requestClock(context, LockTrial.read(context))
                    } else onError()
                }
            }) { Text("确认并打开时钟") }
        },
        dismissButton = { TextButton(onClick = { clockAt = 0L }) { Text("取消") } }
    )
}

internal fun TrialState.clockRequest(): ClockLink? {
    if (!linked || foreground || !matches(token) || stage != TrialStage.WAITING) return null
    return ClockLink.create(token, dueWall, quietClock)
}

private fun requestClock(context: Context, state: TrialState) {
    val link = state.clockRequest() ?: return
    if (!LinkedClock.pair(context, link, state.clockAt)) LockTrial.finish(context, state.token)
}
