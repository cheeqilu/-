package com.example.videoalarm.ui.home

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.videoalarm.ui.theme.ClockMark
import com.example.videoalarm.ui.theme.ThemeButton
import com.example.videoalarm.ui.theme.Horizon
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import com.example.videoalarm.alarmSystem.nextTriggerMillis
import com.example.videoalarm.ClockLink
import com.example.videoalarm.LinkedClock
import com.example.videoalarm.ClockReviewDialog
import com.example.videoalarm.pendingClocks
import com.example.videoalarm.forAlarms
import com.example.videoalarm.alarmSystem.status
import com.example.videoalarm.alarmSystem.AlarmStatus
import com.example.videoalarm.alarmSystem.timing
import com.example.videoalarm.isNextClockOccurrence
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.compose.ui.platform.LocalView
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.trial.TrialPanel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.video.VideoFrameDecoder
import com.example.videoalarm.R
import com.example.videoalarm.VideoAlarmTopAppBar
import com.example.videoalarm.data.Alarm
import com.example.videoalarm.daysList_en2
import com.example.videoalarm.localVideo
import com.example.videoalarm.navigation.NavigationDestination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone
import java.util.Locale

object HomeDestination : NavigationDestination {
    override val route: String
        get() = "home"
    override val titleRes: Int
        get() = R.string.app_name

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    navigateToAlarmEntry: () -> Unit,
    navigateToPermissions: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel() //viewModel(factory = AppViewModelProvider.Factory)
){
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 50)
        }
    }
    val homeUiState by viewModel.homeUiState.collectAsState()

    val context = LocalContext.current
    var permissions by remember { mutableStateOf(AlarmPermissions.read(context)) }
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissions = AlarmPermissions.read(context)
                now = System.currentTimeMillis()
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    BackHandler(enabled = viewModel.isEditMode) {
        viewModel.changeEditMode()
    }

    val colors = MaterialTheme.colorScheme
    val editing = viewModel.isEditMode
    val alarms = homeUiState.alarmList
    val listState = rememberLazyListState()
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    val target = alarms.firstOrNull { it.id == editId }
    if (target != null) {
        EditAlarmTimeScreen(target, now, permissions.canSchedule, navigateToPermissions, viewModel) {
            editId = null
            viewModel.clearTimeResult()
        }
        return
    }
    viewModel.activated?.let { (id, due) ->
        com.example.videoalarm.trial.AfterSaveWake(id, due, viewModel::clearActivation)
    }
    val mode = com.example.videoalarm.trial.wakeSnapshot()
    val next = remember(alarms, now) {
        alarms.filter { it.isActive }.mapNotNull { it.nextTriggerMillis(now) }.minOrNull()
    }
    val selected = viewModel.checkedIds.intersect(alarms.map { it.id }.toSet())
    val links = pendingClocks()
    var review by rememberSaveable { mutableStateOf(longArrayOf()) }
    val unresolved = links.forAlarms(review.toSet())
    if (review.isNotEmpty()) {
        if (unresolved.isEmpty()) LaunchedEffect(Unit) { review = longArrayOf() }
        else ClockReviewDialog(unresolved, if (editing) "请先核实所选闹钟的全部联动，再重新点击删除。"
            else "手机时钟与视频闹钟独立运行。请核实旧联动后再设置新联动。") { review = longArrayOf() }
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 19.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ClockMark(Modifier.size(27.dp))
                Spacer(Modifier.width(9.dp))
                Text(if (editing) "选择闹钟" else "视频闹钟",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (editing) {
                    TextButton(onClick = { viewModel.changeEditMode() }) { Text("完成") }
                } else {
                    ThemeButton()
                    TextButton(onClick = navigateToPermissions) { Text("权限") }
                }
            }
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 18.dp, vertical = 10.dp)) {
                if (editing) {
                    Button(onClick = {
                        if (links.forAlarms(selected).isNotEmpty()) review = selected.toLongArray()
                        else viewModel.deleteAlarm(selected)
                    }, enabled = selected.isNotEmpty() && !viewModel.updating, colors = ButtonDefaults.buttonColors(containerColor = colors.error,
                        contentColor = colors.onError), modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Text("  删除所选（" + selected.size + "）")
                    }
                } else {
                    Button(onClick = navigateToAlarmEntry, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("  添加闹钟", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    ) { inner ->
        LazyColumn(Modifier.fillMaxSize().padding(inner), state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!editing) {
                item("horizon") {
                    val zone = ZoneId.systemDefault()
                    val instant = next?.let { Instant.ofEpochMilli(it).atZone(zone) }
                    val minutes = if (next == null) 0 else (next - now + 59_999L) / 60_000
                    val left = when {
                        minutes >= 1440 -> (minutes / 1440).toString() + " 天后"
                        minutes >= 60 -> (minutes/60).toString() + " 小时 " + minutes%60 + " 分后"
                        else -> "$minutes 分钟后"
                    }
                    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                    val day = when (instant?.toLocalDate()) {
                        today -> "今天"
                        today.plusDays(1) -> "明天"
                        else -> instant?.format(DateTimeFormatter.ofPattern("M 月 d 日")).orEmpty()
                    }
                    Horizon(if (permissions.canSchedule || next == null) "下一次闹钟" else "计划时间 · 待授权",
                        instant?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: "— : —",
                        if (instant != null) "$day  ·  $left" else if (alarms.isEmpty()) "从一段喜欢的视频开始" else "暂无已开启的闹钟")
                }
                item("tests") { TrialPanel(permissions, openGuide = navigateToPermissions) }
            }
            viewModel.error?.let { error -> item("problem") { Text(error, color = colors.error) } }
            item("heading") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("我的闹钟", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(8.dp))
                    Text(alarms.size.toString(), style = MaterialTheme.typography.labelMedium,
                        color = colors.primary, modifier = Modifier.background(colors.primaryContainer,
                            MaterialTheme.shapes.small).padding(horizontal = 9.dp, vertical = 2.dp))
                    Spacer(Modifier.weight(1f))
                    if (alarms.isNotEmpty()) TextButton(onClick = { viewModel.changeEditMode() }) {
                        Text(if (editing) "完成" else "批量删除")
                    }
                }
            }
            if (alarms.isEmpty()) item("empty") {
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(colors.surfaceContainer).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClockMark(Modifier.size(36.dp))
                    Text("还没有闹钟", style = MaterialTheme.typography.titleMedium)
                    Text("点下方「添加闹钟」选择时间和视频", style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            items(alarms, key = { it.id }) { item ->
                val link = links.firstOrNull { it.id == item.id }
                AlarmItem(item, editing, selected.contains(item.id), now, link, viewModel.updating, mode.enabled,
                    review = { review = longArrayOf(item.id) },
                    modify = {
                        if (!viewModel.updating) {
                            viewModel.clearTimeResult()
                            editId = item.id
                        }
                    },
                    switchChange = { enabled ->
                        viewModel.updateAlarmIsActive(item.copy(isActive = enabled))
                        if (!enabled && link != null) {
                            review = longArrayOf(item.id)
                        }
                    },
                    editCheck = { viewModel.select(item.id, it) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmItem(item: Alarm, editing: Boolean, selected: Boolean, now: Long,
                      link: ClockLink?, busy: Boolean, assisted: Boolean, review: () -> Unit,
                      modify: () -> Unit,
                      switchChange: (Boolean) -> Unit, editCheck: (Boolean) -> Unit) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val file = localVideo(context, item.fileName)
    val loader = remember(context) { ImageLoader.Builder(context.applicationContext)
        .components { add(VideoFrameDecoder.Factory()) }.build() }
    val request = remember(file) { ImageRequest.Builder(context).data(Uri.fromFile(file)).build() }
    val status = item.timing().status(item.isActive, now, ZoneId.systemDefault())
    val expired = status == AlarmStatus.EXPIRED
    val waiting = status == AlarmStatus.WAITING
    val timeColor = if (item.isActive && !expired) c.onSurface else c.onSurfaceVariant
    val subtitle = item.date.selectedDateMillis?.let {
        SimpleDateFormat("M 月 d 日", Locale.CHINA).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(it))
    } ?: when (item.getDays()) {
        "0000000" -> "仅一次"
        "1111111" -> "每天"
        "0111110" -> "工作日"
        "1000001" -> "周末"
        else -> "周" + item.daysOfWeek.indices.filter { item.daysOfWeek[it] }.joinToString(" ") { "日一二三四五六"[it].toString() }
    }
    Surface(color = if (editing && selected) c.secondaryContainer else c.surfaceContainer,
        shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.then(if (editing) Modifier.clickable { editCheck(!selected) } else Modifier)
            .padding(start = 16.dp, top = 15.dp, end = 14.dp, bottom = if (editing) 15.dp else 5.dp)) {
            Row(Modifier.fillMaxWidth().then(if (editing) Modifier else
                Modifier.clickable(onClickLabel = "修改时间", onClick = modify)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp).clip(MaterialTheme.shapes.small).background(c.secondaryContainer),
                    contentAlignment = Alignment.Center) {
                    AsyncImage(model = request, contentDescription = "视频缩略图", imageLoader = loader,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f)) {
                    Text(item.getTime(), color = timeColor, fontSize = 32.sp, lineHeight = 38.sp,
                        letterSpacing = (-.6).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(listOf(subtitle, item.name).filter { it.isNotBlank() }.joinToString("  ·  "),
                        color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (editing) Checkbox(checked = selected, onCheckedChange = editCheck)
                else if (expired) Text("已过期", color = c.onSecondaryContainer,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.background(c.secondaryContainer, MaterialTheme.shapes.small)
                        .padding(horizontal = 10.dp, vertical = 6.dp))
                else Switch(checked = item.isActive, enabled = !busy, onCheckedChange = switchChange)
            }
            if (!editing && waiting) Text("等待触发 · 延迟最多 5 分钟内仍可能响铃",
                style = MaterialTheme.typography.bodySmall, color = c.primary)
            if (!editing) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        when {
                            link != null -> TextButton(onClick = review, enabled = !busy) {
                                Text(link.state.title + " · 核对联动")
                            }
                            expired -> Text("修改后可再次启用", color = c.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                            waiting -> Text("关闭开关可取消等待", style = MaterialTheme.typography.bodySmall)
                            item.isActive && !busy -> NextClockLink(item, now, assisted)
                            busy -> Text("处理中…")
                            else -> Text("已关闭", color = c.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    TextButton(onClick = modify) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("修改时间")
                    }
                }
            }
        }
    }
}

@Composable
private fun NextClockLink(item: Alarm, nowMillis: Long, assisted: Boolean) {
    val context = LocalContext.current
    var dialog by remember(item.id) { mutableStateOf<ClockLink?>(null) }
    val due = item.nextTriggerMillis(nowMillis) ?: return
    TextButton(onClick = {
        val now = System.currentTimeMillis()
        val access = AlarmPermissions.read(context)
        when {
            access.linkBlocker != null -> Toast.makeText(context, access.linkBlocker, Toast.LENGTH_LONG).show()
            item.nextTriggerMillis(now) != due || !isNextClockOccurrence(due, now) ->
                Toast.makeText(context, "仅可联动最近一次同一时刻，请至少提前 30 秒操作。", Toast.LENGTH_LONG).show()
            else -> dialog = ClockLink.create(item.id, due)
        }
    }) { Text(if (assisted) "待联动 · 设置下次" else "联动下次 · 只振动") }
    val link = dialog ?: return
    val at = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(link.due))
    AlertDialog(
        onDismissRequest = { dialog = null },
        title = { Text("仅联动下一次") },
        text = {
            Text("手机时钟 " + at + " · " + link.label +
                "。请核对时间、铃声为无、振动已开，并保留编号。关闭视频时会按编号请求停止手机时钟，部分手机需要确认。" +
                com.example.videoalarm.notification.AudioBackup.description(context))
        },
        confirmButton = {
            TextButton(onClick = {
                dialog = null
                if (item.nextTriggerMillis() == link.due) LinkedClock.pair(context, link, link.due)
                else Toast.makeText(context, "时间已改变，请重新选择", Toast.LENGTH_LONG).show()
            }) { Text("打开手机时钟") }
        },
        dismissButton = { TextButton(onClick = { dialog = null }) { Text("返回") } }
    )
}
