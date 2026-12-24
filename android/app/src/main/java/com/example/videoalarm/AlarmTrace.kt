package com.example.videoalarm

import android.app.KeyguardManager
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import android.app.ActivityManager
import android.os.Build
import android.os.SystemClock
import java.time.Instant
import java.time.ZoneId
import android.content.Context
import android.content.SharedPreferences
import android.os.PowerManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter

/** A small on-device event history. No alarm names, media paths or user identifiers. */
object AlarmTrace {
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")
    private fun history(c: Context) = c.getSharedPreferences("delivery_trace", Context.MODE_PRIVATE)
    fun isLocked(c: Context) =
        (c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked

    data class Arrival(val wall: Long, val elapsed: Long, val screen: String)

    /** Capture on entry to onReceive, before wake-lock acquisition and IO dispatch. */
    fun arrival(c: Context): Arrival {
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        val screen = when {
            !pm.isInteractive -> "息屏"
            isLocked(c) -> "锁屏"
            else -> "未锁"
        }
        return Arrival(wall, elapsed, screen)
    }

    fun received(c: Context, id: Long, due: Long, entry: Arrival, backup: Boolean) {
        val lag = entry.wall - due
        val queue = SystemClock.elapsedRealtime() - entry.elapsed
        val source = if (backup) "备用" else "主"
        note(c, id, "$source 广播到达 · 较设定 ${lag}ms", entry)
        note(c, id, "开始处理 · 等待 ${queue}ms")
    }

    @Synchronized fun note(c: Context, id: Long, event: String, entry: Arrival? = null) {
        if (id == -1L || id == 0L) return
        runCatching {
            val snapshot = entry ?: arrival(c)
            val screen = snapshot.screen
            val instant = Instant.ofEpochMilli(snapshot.wall).atZone(ZoneId.systemDefault())
            val label = if (id < 0) "测" else "闹"
            val line = "${instant.format(clock)} $label·$screen $event"
            val prefs = history(c)
            val previous = prefs.getString("log", "").orEmpty()
            val next = (previous.lineSequence().filter { it.isNotEmpty() }.toList() + line)
                .takeLast(20).joinToString("\n")
            prefs.edit().putString("log", next).apply()
        }
    }

    @Composable
    fun Panel() {
        val context = LocalContext.current
        val prefs = remember(context) { history(context) }
        var log by remember { mutableStateOf(prefs.getString("log", "").orEmpty()) }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ ->
                log = p.getString("log", "").orEmpty()
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val c = MaterialTheme.colorScheme
        Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = c.surfaceContainer)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("最近触发记录 · v1.10.1", style = MaterialTheme.typography.titleMedium)
                val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val restricted = Build.VERSION.SDK_INT >= 28 && activity.isBackgroundRestricted
                Text("系统后台限制：" + (if (restricted) "受限" else "未报告限制") +
                    " · 省电模式：" + (if (power.isPowerSaveMode) "开" else "关"),
                    style = MaterialTheme.typography.bodySmall)
                if (Build.MODEL.equals("V2453A", true)) {
                    Text("本机已启用息屏备用唤醒。若按电源键后才收到广播，请检查本应用的后台耗电管理和自启动。系统无法报告全部厂商限制。",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (log.isBlank()) {
                    Text("还没有记录。请启动锁屏测试，手动锁屏，结束后返回这里查看。")
                } else {
                    Text("闹 = 正式闹钟，测 = 试响。仅在本机保留最近 20 条。", style = MaterialTheme.typography.bodySmall)
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(c.background).padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            log.lines().filter { it.isNotBlank() }.forEach { line ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Text(line.substringBefore(' '), style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace, color = c.primary)
                                    Text(line.substringAfter(' ', ""), modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    TextButton(onClick = { prefs.edit().remove("log").apply() }) { Text("清空记录") }
                }
            }
        }
    }
}
