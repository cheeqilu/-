package com.example.videoalarm.ui.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoalarm.pendingClocks
import com.example.videoalarm.ClockReviewDialog
import com.example.videoalarm.VideoAlarmTopAppBar
import com.example.videoalarm.alarmSystem.initialEditDate
import com.example.videoalarm.alarmSystem.timing
import com.example.videoalarm.alarmSystem.withEditedTime
import com.example.videoalarm.data.Alarm
import com.example.videoalarm.ui.alarm.DatePick
import com.example.videoalarm.ui.alarm.TimeEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditAlarmTimeScreen(
    item: Alarm, now: Long, canSchedule: Boolean, openPermissions: () -> Unit,
    model: HomeViewModel, close: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val zone = ZoneId.systemDefault()
    val original = remember(item.id) { item.timing() }
    // Never bind the picker to the mutable states stored in the list row.
    val time = rememberTimePickerState(original.time.hour, original.time.minute, true)
    val date = rememberDatePickerState(initialSelectedDateMillis = original.initialEditDate(now, zone))
    var showDate by rememberSaveable { mutableStateOf(false) }
    val draft = original.withEditedTime(time.hour, time.minute, date.selectedDateMillis, now, zone)
    val due = draft.nextAfter(now, zone)
    val formatted = due?.let {
        Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy/MM/dd  HH:mm"))
    }
    val weekdays = original.weekdays.indices.filter { original.weekdays[it] }
        .joinToString("、") { "日一二三四五六"[it].toString() }
    val saved = model.savedTime?.takeIf { it.first == item.id }
    val links = pendingClocks().filter { it.id == item.id }
    val back = { if (!model.updating && saved == null) close() }
    BackHandler { back() }
    Scaffold(
        topBar = { VideoAlarmTopAppBar(title = "修改闹钟时间", canNavigateBack = true, navigateUp = back) },
        bottomBar = {
            Surface(color = colors.surfaceContainer) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (formatted == null) Text("所选时间已过，请改时间或日期。", color = colors.error)
                    else Text("下次响铃  ·  $formatted", color = colors.primary,
                        style = MaterialTheme.typography.titleMedium)
                    model.timeError?.let { Text(it, color = colors.error) }
                    if (!canSchedule) Text("启用需要通知和精确闹钟权限。")
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = back, enabled = !model.updating) { Text("取消") }
                        Button(onClick = {
                            if (!canSchedule) openPermissions()
                            else if (due != null) model.saveTime(item, draft, due)
                        }, enabled = !model.updating && saved == null && (due != null || !canSchedule),
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Text(when {
                                model.updating -> "保存中…"
                                !canSchedule -> "查看权限引导"
                                else -> "保存并启用"
                            })
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name.ifBlank { "视频闹钟" } + "  ·  原时间 " + item.getTime(),
                        style = MaterialTheme.typography.titleMedium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text("保留原视频和名称", style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    if (original.repeats) Text(if (original.weekdays.all { it }) "每天重复" else "每周$weekdays 重复")
                    else {
                        DatePick(time, showDate, date) { showDate = !showDate }
                        if (date.selectedDateMillis != null) {
                            TextButton(onClick = { date.selectedDateMillis = null }) { Text("恢复自动日期") }
                        } else Text("自动选今天或明天，点日历可指定日期。", color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (links.any { it.due != due }) Text("手机时钟不会自动改时。保存后可请求关闭旧联动，再为新时间联动。",
                        color = colors.primary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            TimeEntry(time, date, original.repeats)
        }
    }
    if (saved != null) {
        val old = links.filter { it.due != saved.second }
        if (old.isEmpty()) {
            com.example.videoalarm.trial.AfterSaveWake(item.id, saved.second, close)
        } else {
            ClockReviewDialog(old, "新时间已启用。旧手机闹钟可能仍会响，核实后可在首页为新时间重新联动。", close)
        }
    }
}
