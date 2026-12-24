package com.example.videoalarm.ui.alarm

import android.content.Context
import android.net.Uri
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.VideoFiles
import com.example.videoalarm.importVideo
import com.example.videoalarm.localVideo
import com.example.videoalarm.alarmSystem.nextDatePickerMillis
import com.example.videoalarm.alarmSystem.nextTriggerMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import com.example.videoalarm.alarmSystem.alarmChanges
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.videoalarm.alarmSystem.AlarmScheduler
import com.example.videoalarm.data.Alarm
import com.example.videoalarm.data.AlarmRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AlarmEntryViewModel @Inject constructor(
    private val alarmRepository: AlarmRepository,
    private val alarmScheduler: AlarmScheduler,
) : ViewModel() {

    var alarmEntryUiState by mutableStateOf(AlarmEntryUiState())
        private set

    var audioDetected = true
        private set
    var saving by mutableStateOf(false)
        private set
    var savedSchedule by mutableStateOf<Pair<Long, Long>?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var needsPermission by mutableStateOf(false)
        private set

    fun saveAlarm(context: Context) {
        if (saving || savedSchedule != null) return
        val app = context.applicationContext
        needsPermission = !AlarmPermissions.read(app).canSchedule
        if (needsPermission) {
            message = "需要开启通知和精确闹钟才能保存。锁屏展示可选。"
            return
        }
        val uri = alarmEntryUiState.videoUri
        if (uri == null) {
            message = "请先选择一个视频。"
            return
        }
        val details = alarmEntryUiState.alarmDetails
        val time = details.clockTime
        val days = details.daysOfWeek.toMutableList()
        val date = if (days.any { it }) null else
            details.date.selectedDateMillis ?: nextDatePickerMillis(time.hour, time.minute)
        // Snapshot mutable picker state before starting the asynchronous copy.
        val alarm = details.toAlarm().copy(
            clockTime = TimePickerState(time.hour, time.minute, true),
            date = DatePickerState(java.util.Locale.getDefault(), initialSelectedDateMillis = date),
            daysOfWeek = days, fileName = VideoFiles.newName()
        )
        if (alarm.nextTriggerMillis() == null) {
            message = "这个时间已经过去，请重新选择日期或时间。"
            return
        }
        saving = true
        message = null
        viewModelScope.launch {
            val file = localVideo(app, alarm.fileName)
            var committed = false
            var schedule: Pair<Long, Long>? = null
            try {
                audioDetected = withContext(Dispatchers.IO) { importVideo(app, uri, file) }
                ensureActive()
                // A navigation event must not leave a row marked active without a system alarm.
                withContext(NonCancellable + Dispatchers.IO) {
                    alarmChanges.withLock {
                        val stored = alarm.copy(id = alarmRepository.insertItem(alarm))
                        try {
                            val due = stored.nextTriggerMillis()
                            committed = due != null && AlarmPermissions.read(app).canSchedule && alarmScheduler.schedule(stored)
                            if (committed && due != null) schedule = stored.id to due
                        } finally {
                            if (!committed) {
                                alarmRepository.deleteItem(stored)
                                alarmScheduler.cancel(stored)
                            }
                        }
                    }
                }
                if (committed) savedSchedule = schedule
                else {
                    needsPermission = !AlarmPermissions.read(app).canSchedule
                    message = "闹钟未设置，请检查权限和时间后重试。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "保存失败。请选择可播放且不超过 256 MB 的视频，并检查剩余空间。"
            } finally {
                if (!committed) withContext(NonCancellable + Dispatchers.IO) { file.delete() }
                saving = false
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    fun updateDaysOfWeek(day: Int) {
        val list = alarmEntryUiState.alarmDetails.daysOfWeek.toMutableStateList()
        list[day] = !list[day]

        alarmEntryUiState = alarmEntryUiState.copy(
            alarmDetails = alarmEntryUiState.alarmDetails.copy(daysOfWeek = list)
        )
    }

    fun updateOpenDatePickDialog() {
        alarmEntryUiState =
            alarmEntryUiState.copy(openDatePickDialog = !alarmEntryUiState.openDatePickDialog)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    fun clearSelectedDate() {
        alarmEntryUiState = alarmEntryUiState.copy(
            alarmDetails = alarmEntryUiState.alarmDetails.copy(
                date = DatePickerState(java.util.Locale.getDefault(), initialSelectedDateMillis = null)
            )
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    fun alarmNameChange(newName: String) {
        alarmEntryUiState = alarmEntryUiState.copy(
            alarmDetails = alarmEntryUiState.alarmDetails.copy(name = newName)
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    fun updateVideoUri(uri : Uri){
        alarmEntryUiState = alarmEntryUiState.copy(
            //alarmDetails = alarmEntryUiState.alarmDetails.copy(videoUri = uri)
            videoUri = uri
        )
    }

}
@OptIn(ExperimentalMaterial3Api::class)
fun AlarmDetails.toAlarm() : Alarm = Alarm(
    id = id,
    name = name,
    clockTime = clockTime,
    date = date,
    isActive = isActive,
    daysOfWeek = daysOfWeek,
    //videoUri = videoUri,
    fileName = fileName
)

/**
 * Alarm을 추가하는 화면
 * 1. 사용자가 입력한 값이 올바른 값인지 판별 : isEntryValid
 * 2. 사용자가 입력한 값 : AlarmDetails
 */
data class AlarmEntryUiState @OptIn(ExperimentalMaterial3Api::class) constructor(
    val isEntryValid : Boolean = false,
    val alarmDetails : AlarmDetails = AlarmDetails(),
    val openDatePickDialog : Boolean = false,
    val videoUri : Uri? = null
)

data class AlarmDetails @OptIn(ExperimentalMaterial3Api::class) constructor(
    val id: Long = 0,
    val name: String = "",
    val clockTime: TimePickerState = TimePickerState(6,0,true),
    val date: DatePickerState = DatePickerState(java.util.Locale.getDefault(), initialSelectedDateMillis = null),
    val isActive : Boolean = true,
    val daysOfWeek : MutableList<Boolean> = mutableListOf(false,false,false,false,false,false,false),
    //val videoUri: Uri? = null,
    val fileName : String = ""
)
