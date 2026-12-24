package com.example.videoalarm.ui.home

import androidx.compose.runtime.getValue
import com.example.videoalarm.alarmSystem.selectedAlarmIds
import com.example.videoalarm.alarmSystem.alarmChanges
import com.example.videoalarm.alarmSystem.timing
import com.example.videoalarm.LinkedClock
import com.example.videoalarm.forAlarms
import com.example.videoalarm.data.AlarmDao
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.videoalarm.alarmSystem.AlarmScheduler
import com.example.videoalarm.alarmSystem.AlarmTimeEditor
import com.example.videoalarm.alarmSystem.AlarmTiming
import com.example.videoalarm.data.Alarm
import com.example.videoalarm.data.AlarmRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.example.videoalarm.alarmSystem.nextTriggerMillis
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.localVideo
import com.example.videoalarm.notification.OnReceiveNotificationService
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val alarmRepository: AlarmRepository,
    @ApplicationContext private val context: Context,
    private val dao: AlarmDao,
    private val timeEditor: AlarmTimeEditor,
    private val alarmScheduler: AlarmScheduler
) : ViewModel(){

    var isEditMode by mutableStateOf(false)
        private set

    var checkedIds by mutableStateOf(emptySet<Long>())
        private set

    fun select(id: Long, checked: Boolean) {
        if (!updating) checkedIds = selectedAlarmIds(checkedIds, id, checked)
    }

    //DB와 연동하는 것이기 때문에 StateOf가 아닌 StateFlow를 사용
    val homeUiState : StateFlow<HomeUiState> =
        alarmRepository.getAllAlarmStream().map { HomeUiState(it) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(TIMEOUT_MILLIS), //5초 지나고 db를 구독하지 않는다면 종료
                initialValue = HomeUiState()
            )

    companion object {
        private const val TIMEOUT_MILLIS = 5000L;
    }

    fun changeEditMode() {
        isEditMode = !isEditMode
        checkedIds = emptySet()
    }

    var error by mutableStateOf<String?>(null)
        private set
    var updating by mutableStateOf(false)
        private set
    var savedTime by mutableStateOf<Pair<Long, Long>?>(null)
        private set
    var timeError by mutableStateOf<String?>(null)
        private set

    fun clearTimeResult() {
        savedTime = null
        timeError = null
    }

    internal fun saveTime(original: Alarm, draft: AlarmTiming, due: Long) {
        if (updating || savedTime != null) return
        updating = true
        timeError = null
        error = null
        viewModelScope.launch {
            try {
                if (!AlarmPermissions.read(context).canSchedule) {
                    timeError = "请先允许通知和精确闹钟，再保存。"
                    return@launch
                }
                if (!localVideo(context, original.fileName).isFile) {
                    timeError = "原视频文件已丢失，请重新添加视频闹钟。"
                    return@launch
                }
                withContext(NonCancellable + Dispatchers.IO) {
                    timeEditor.save(original, draft, due)
                }
                savedTime = original.id to due
            } catch (_: Exception) {
                timeError = "未能保存，请核对时间和权限后重试，并检查原闹钟状态。"
            } finally {
                updating = false
            }
        }
    }

    var activated by mutableStateOf<Pair<Long, Long>?>(null)
        private set

    fun clearActivation() { activated = null }

    fun updateAlarmIsActive(updatedAlarm: Alarm) {
        if (updating) return
        updating = true
        error = null
        viewModelScope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    alarmChanges.withLock {
                        val current = checkNotNull(dao.getById(updatedAlarm.id))
                        check(current.timing() == updatedAlarm.timing())
                        if (!updatedAlarm.isActive) {
                            dao.update(current.copy(isActive = false))
                            cancel(current)
                        } else {
                            check(AlarmPermissions.read(context).canSchedule)
                            val enabled = current.copy(isActive = true)
                            val due = checkNotNull(enabled.nextTriggerMillis())
                            dao.update(enabled)
                            try {
                                check(alarmScheduler.schedule(enabled))
                                activated = enabled.id to due
                            } catch (failure: Exception) {
                                dao.update(current)
                                if (!current.isActive) cancel(current)
                                throw failure
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                error = "更新失败，请检查闹钟时间和授权状态。"
            } finally {
                updating = false
            }
        }
    }

    private fun cancel(alarm: Alarm) {
        alarmScheduler.cancel(alarm)
        OnReceiveNotificationService.dismiss(context, alarm.id)
    }

    fun deleteAlarm(selected: Set<Long>) {
        if (updating || selected.isEmpty() || !checkedIds.containsAll(selected)) return
        changeEditMode()
        updating = true
        error = null
        viewModelScope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    val files = alarmChanges.withLock {
                        check(LinkedClock.pending(context).forAlarms(selected).isEmpty())
                        val rows = selected.mapNotNull { dao.getById(it) }
                        rows.map { alarm ->
                            dao.delete(alarm)
                            cancel(alarm)
                            localVideo(context, alarm.fileName)
                        }
                    }
                    for (file in files) check(!file.exists() || file.delete())
                }
            } catch (_: Exception) {
                error = "未能完成全部删除，请检查闹钟列表及存储空间。"
            } finally {
                updating = false
            }
        }
    }
}

data class HomeUiState(val alarmList: List<Alarm> = emptyList())
