package com.example.videoalarm

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.videoalarm.trial.LockTrial
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun pendingClocks(): List<ClockLink> {
    val context = LocalContext.current
    var links by remember(context) { mutableStateOf(LinkedClock.pending(context)) }
    DisposableEffect(context) {
        val prefs = LinkedClock.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            links = LinkedClock.pending(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        links = LinkedClock.pending(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return links
}

@Composable
internal fun ClockReviewCard(link: ClockLink) {
    val context = LocalContext.current
    var confirm by remember(link) { mutableStateOf(false) }
    val at = Instant.ofEpochMilli(link.due).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"))
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text((if (link.id < 0) "测试视频 " else "视频闹钟 ") + at)
            Text(link.label + " · " + link.state.title, color = MaterialTheme.colorScheme.primary)
            FilledTonalButton(onClick = {
                if (link.id < -1) LockTrial.cancelPendingClock(context, link.id)
                LinkedClock.dismiss(context, link.id, link.due, link.label)
            }) {
                Text(when {
                    link.state != ClockState.REQUESTED -> "重试关闭请求"
                    link.id < 0 -> "取消测试并请求关闭"
                    else -> "请求关闭此编号"
                })
            }
            TextButton(onClick = { confirm = true }) { Text("已核实关闭或未创建") }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("确认手机时钟状态") },
        text = { Text("仅在手机时钟中确认 " + link.label + " 已停用、已删除或从未创建后继续。此操作只清除本机联动记录。" +
            if (link.id < 0) "尚未到点的试响也会取消。" else "视频闹钟保持不变。") },
        confirmButton = { TextButton(onClick = {
            if (LinkedClock.confirmClosed(context, link) && link.id < -1) LockTrial.cancelPendingClock(context, link.id)
            confirm = false
        }) { Text("确认已核实") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("返回") } })
}

@Composable
internal fun ClockReviewDialog(links: List<ClockLink>, message: String, close: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(onDismissRequest = close, title = { Text("核对手机时钟") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message)
                Text("请按 VA 编号逐项核实。发出关闭请求后，手机可能还需要确认。")
                TextButton(onClick = { LinkedClock.showClock(context) }) { Text("打开手机时钟核对") }
                links.forEach { link -> key(link.label) { ClockReviewCard(link) } }
            }
        }, confirmButton = { TextButton(onClick = close) { Text("返回列表") } })
}
