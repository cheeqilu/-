package com.example.videoalarm.ui.alarm

import android.content.ActivityNotFoundException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.ui.semantics.Role
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.rememberDatePickerState
import com.example.videoalarm.alarmSystem.nextDatePickerMillis
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.video.VideoFrameDecoder
import com.example.videoalarm.R
import com.example.videoalarm.VideoAlarmTopAppBar
import com.example.videoalarm.daysList_en2
import com.example.videoalarm.navigation.NavigationDestination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AlarmEntryDestination : NavigationDestination {
    override val route: String
        get() = "alarmEntry"
    override val titleRes: Int
        get() = R.string.alarmEntry
}

/**
 * AlarmEntryScreen
 * 사용자에게 알람 시간, 이름, 날짜, 소리 or 비디오 등을 입력 받아서
 * 알람으로 저장하는 화면
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEntryScreen(
    navigateBack: () -> Unit,
    navigateToPermissions: () -> Unit,
    navigateUp : () -> Unit,
    modifier : Modifier = Modifier,
    viewModel : AlarmEntryViewModel = hiltViewModel(),
){
    val context = LocalContext.current
    val schedule = viewModel.savedSchedule
    if (schedule != null) {
        LaunchedEffect(schedule) {
            if (!viewModel.audioDetected) Toast.makeText(context,
                "未检测到音轨，请检查视频闹钟通知音和联动备用铃声。", Toast.LENGTH_LONG).show()
        }
        com.example.videoalarm.trial.AfterSaveWake(schedule.first, schedule.second, navigateUp)
    }
    if (viewModel.saving) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在保存视频和闹钟") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {}
        )
    }

    Scaffold (
        topBar = {VideoAlarmTopAppBar(title = stringResource(id = R.string.alarmEntry), canNavigateBack = true,
            navigateUp = navigateUp)},
        bottomBar = {
            Column {
                viewModel.message?.let { message ->
                    Text(message, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
                    if (viewModel.needsPermission) {
                        TextButton(onClick = navigateToPermissions) { Text("查看权限引导") }
                    }
                }
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = navigateBack, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Text("取消")
                    }
                    Button(onClick = { viewModel.saveAlarm(context) },
                        modifier = Modifier.weight(1.75f).heightIn(min = 52.dp)) {
                        Icon(Icons.Default.Done, contentDescription = null)
                        Text("  保存闹钟")
                    }
                }
            }
        }
    ) {
        innerPadding ->
        AlarmEntryBody(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            timePickerState = viewModel.alarmEntryUiState.alarmDetails.clockTime,
            isClicked = viewModel.alarmEntryUiState.alarmDetails.daysOfWeek,
            daysPick = {
                viewModel.updateDaysOfWeek(it)
            },
            openDatePickDialog = viewModel.alarmEntryUiState.openDatePickDialog,
            datePickerState = viewModel.alarmEntryUiState.alarmDetails.date,
            updateOpenDatePickDialog = {
                viewModel.updateOpenDatePickDialog()
            },
            clearSelectedDate = {
                viewModel.clearSelectedDate()
            },
            alarmName = viewModel.alarmEntryUiState.alarmDetails.name,
            alarmNameChange = {
                viewModel.alarmNameChange(it)
            },
            videoUri = viewModel.alarmEntryUiState.videoUri,
            updateVideoUri = {
                viewModel.updateVideoUri(it)
            }
        )
    }
}

/**
 * TimePick : 시간 선택
 * WeekPick : 요일 선택
 * DatePick : (요일을 선택하지 않았을 시) 달력에서 특정한 날짜 선택 가능
 * NamePick : 알람 이름
 * ResourcePick : 미디어 리소스 선택
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEntryBody(
    modifier: Modifier,
    timePickerState : TimePickerState,
    isClicked : MutableList<Boolean>,
    daysPick : (Int) -> Unit,
    openDatePickDialog: Boolean,
    datePickerState: DatePickerState,
    updateOpenDatePickDialog : () -> Unit,
    clearSelectedDate : () -> Unit,
    alarmName: String,
    alarmNameChange : (String) -> Unit,
    videoUri : Uri?,
    updateVideoUri : (Uri) -> Unit
){
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TimeEntry(timePickerState, datePickerState, isClicked.any { it })
            }
        }
        EntryCard("重复日期") {
            WeekPick(isClicked, daysPick)
            if (!isClicked.contains(true)) {
                DatePick(timePickerState, openDatePickDialog, datePickerState, updateOpenDatePickDialog)
            } else {
                LaunchedEffect(Unit) { clearSelectedDate() }
                Text("每周按选中的日期重复", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        EntryCard("闹钟视频") { ResourcePick(videoUri, updateVideoUri) }
        EntryCard("名称") { NamePick(alarmName, alarmNameChange) }
    }
}

@Composable
private fun EntryCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
fun ResourcePick(
    videoUri : Uri?,
    updateVideoUri : (Uri) -> Unit
){
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") updateVideoUri(uri)
    }
    Text("仅复制所选视频到本机，删除闹钟时移除副本。", style = MaterialTheme.typography.bodySmall)
    FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = {
        try {
            launcher.launch(arrayOf("video/*"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "系统文件选择器不可用", Toast.LENGTH_SHORT).show()
        }
    }) { Text(if (videoUri == null) "选择视频（最多 256 MB）" else "重新选择视频") }

    videoUri?.let {
        val loader = remember(context) {
            ImageLoader.Builder(context.applicationContext)
                .components { add(VideoFrameDecoder.Factory()) }.build()
        }
        AsyncImage(
            model = videoUri,
            contentDescription = "所选视频预览",
            imageLoader = loader,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
    }
}

@Composable
fun NamePick(
    alarmName : String,
    alarmNameChange : (String) -> Unit
){
    TextField(value = alarmName, onValueChange = alarmNameChange, singleLine = true,
        placeholder = { Text("闹钟名称（选填）") }, modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small, colors = TextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.background,
            focusedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            unfocusedIndicatorColor = Color.Transparent, focusedIndicatorColor = Color.Transparent
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePick(timePickerState: TimePickerState) {
    val c = MaterialTheme.colorScheme
    TimePicker(state = timePickerState, colors = TimePickerDefaults.colors(
        clockDialColor = c.secondaryContainer, timeSelectorSelectedContainerColor = c.primaryContainer,
        timeSelectorSelectedContentColor = c.onPrimaryContainer, timeSelectorUnselectedContainerColor = c.background,
        timeSelectorUnselectedContentColor = c.onSurface, selectorColor = c.primary,
        clockDialSelectedContentColor = c.onPrimary, clockDialUnselectedContentColor = c.onSurface
    ))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePick(
    time: TimePickerState,
    openDatePickDialog : Boolean,
    datePickerState: DatePickerState,
    updateOpenDatePickDialog : () -> Unit
){
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val selected = datePickerState.selectedDateMillis ?: nextDatePickerMillis(time.hour, time.minute)
        val formatter = SimpleDateFormat("yyyy/MM/dd (EEE)", Locale.getDefault()).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        Text("仅一次  ·  " + formatter.format(Date(selected)), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = { updateOpenDatePickDialog() }) {
            Icon(imageVector = Icons.Default.DateRange, contentDescription = "选择日期", tint = MaterialTheme.colorScheme.primary)
        }
    }

    if(openDatePickDialog){
        DatePickerDialog(datePickerState = datePickerState, updateOpenDatePickDialog = updateOpenDatePickDialog)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialog(
    datePickerState: DatePickerState,
    updateOpenDatePickDialog : () -> Unit
) {
    val draft = rememberDatePickerState(initialSelectedDateMillis = datePickerState.selectedDateMillis)
    val today = java.time.LocalDate.now().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    DatePickerDialog(
        onDismissRequest = updateOpenDatePickDialog,
        confirmButton = {
            TextButton(
                enabled = (draft.selectedDateMillis ?: Long.MIN_VALUE) >= today,
                onClick = {
                    datePickerState.selectedDateMillis = draft.selectedDateMillis
                    updateOpenDatePickDialog()
                }
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = updateOpenDatePickDialog) { Text("取消") } }
    ) { DatePicker(state = draft) }
}

@Composable
fun WeekPick(
    isClicked : MutableList<Boolean>,
    daysPick : (Int) -> Unit
){
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (week in 0..6) {
            val selected = isClicked[week]
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { daysPick(week) }),
                contentAlignment = Alignment.Center) {
                Box(Modifier.sizeIn(maxWidth = 42.dp, maxHeight = 42.dp).aspectRatio(1f)
                    .clip(CircleShape).background(if (selected) c.primary else c.background),
                    contentAlignment = Alignment.Center) {
                    Text(stringResource(daysList_en2[week]), color = if (selected) c.onPrimary else c.onSurface,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 1)
@Composable
fun WeekPickPreview(){
    WeekPick(mutableListOf(true,true,false,false,false,true,true),{})
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, backgroundColor = 200)
@Composable
fun TimePickPreview(){
    val timePickerState = rememberTimePickerState(
        initialHour = 6,
        initialMinute = 0,
        is24Hour = false
    )
    TimePick(timePickerState)
}
