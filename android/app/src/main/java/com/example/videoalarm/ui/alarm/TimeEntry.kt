package com.example.videoalarm.ui.alarm

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeEntry(time: TimePickerState, date: DatePickerState, recurring: Boolean) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var feedback by rememberSaveable { mutableStateOf("") }
    // Do not persist any recognized speech or send the current alarm or video to the recognizer.
    var choices by remember { mutableStateOf(emptyList<TimeChoice>()) }
    var baseDay by remember { mutableStateOf(LocalDate.now()) }
    var revision by remember { mutableIntStateOf(0) }

    fun apply(choice: TimeChoice) {
        if (choice.dayOffset != null && (recurring || baseDay != LocalDate.now())) {
            feedback = "日期或重复设置已变化，请重新输入时间。"
            choices = emptyList()
            return
        }
        choice.pickerDate(baseDay)?.let { date.selectedDateMillis = it }
        time.hour = choice.time.hour
        time.minute = choice.time.minute
        revision++
        feedback = ""
        choices = emptyList()
        editing = false
        draft = ""
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val best = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            val parsed = best?.let { spokenTimes(it) }.orEmpty()
            baseDay = LocalDate.now()
            when {
                parsed.isEmpty() -> feedback = "没有识别到明确时间，请说「早上七点半」或使用键盘。"
                recurring && parsed.any { it.dayOffset != null } ->
                    feedback = "已设置重复日期，请只说时间，例如「早上七点半」。"
                else -> {
                    choices = parsed
                    feedback = ""
                }
            }
        } else feedback = "未取得语音结果，原时间已保留。"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(onClick = { draft = ""; editing = true },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("键盘输入") }
        FilledTonalButton(onClick = { explain = true },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("语音输入") }
    }
    if (feedback.isNotBlank()) Text(feedback, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(10.dp))
    key(revision) { TimePick(time) }

    if (editing) {
        val value = typedTime(draft)
        val focus = remember { FocusRequester() }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("输入闹钟时间") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("24 小时制，输入 730 或 0730 表示早上 7 点半。")
                    OutlinedTextField(value = draft, onValueChange = {
                        if (it.length <= 5) draft = it
                    }, label = { Text("时间") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        isError = draft.length >= 4 && value == null,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus))
                    Text(value?.let { "将设为 " + it.label } ?: "请输入 0:00 至 23:59 范围内的时间",
                        color = MaterialTheme.colorScheme.primary)
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            },
            confirmButton = { Button(enabled = value != null, onClick = { value?.let { apply(it) } }) {
                Text("确认时间")
            } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } })
    }

    if (explain) AlertDialog(
        onDismissRequest = { explain = false }, title = { Text("使用手机语音识别") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("可说「早上七点半」「晚上九点一刻」。单次闹钟还可以说「明天早上七点」。")
                Text("将打开手机的语音服务，优先离线识别。该服务可能使用麦克风或联网。本应用不保存录音或识别原文。")
                Text("识别后由你确认，保存前仍可修改。")
            }
        },
        confirmButton = { Button(onClick = {
            explain = false
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "请说闹钟时间，例如早上七点半")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                voice.launch(request)
            } catch (_: ActivityNotFoundException) {
                feedback = "手机没有可用的语音服务，请改用键盘输入。"
            } catch (_: SecurityException) {
                feedback = "系统限制了语音识别，请检查手机语音服务或使用键盘。"
            }
        }) { Text("开始识别") } },
        dismissButton = { TextButton(onClick = { explain = false }) { Text("取消") } }
    )

    if (choices.isNotEmpty()) AlertDialog(
        onDismissRequest = { choices = emptyList() },
        title = { Text(if (choices.size > 1) "请选择上午或下午" else "确认识别时间") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("点选后填入闹钟，最后点「保存闹钟」才会生效。")
                choices.forEach { choice ->
                    val day = choice.dayOffset?.let { baseDay.plusDays(it.toLong()) }
                    val past = day == LocalDate.now() && !choice.time.isAfter(LocalTime.now())
                    val dayLabel = day?.format(DateTimeFormatter.ofPattern("M 月 d 日  ")) ?: ""
                    val period = if (choices.size == 1) "" else if (choice.time.hour < 12) "上午  " else "下午  "
                    FilledTonalButton(onClick = { apply(choice) }, enabled = !past,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text(dayLabel + period + choice.label + if (past) " · 已过" else "")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choices = emptyList(); explain = true }) { Text("重新识别") } },
        dismissButton = { TextButton(onClick = { choices = emptyList() }) { Text("取消") } }
    )
}
