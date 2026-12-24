package com.example.videoalarm.ui.fullScreenNotify

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.example.videoalarm.AlarmTrace
import com.example.videoalarm.notification.AudioBackup
import com.example.videoalarm.R
import com.example.videoalarm.trial.LockTrial
import com.example.videoalarm.trial.TrialStage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.example.videoalarm.data.AlarmDao
import com.example.videoalarm.localVideo
import com.example.videoalarm.notification.OnReceiveNotificationService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class FullScreenAlarmViewModel @Inject constructor(
    private val dao: AlarmDao,
    private val notices: OnReceiveNotificationService,
    @ApplicationContext private val app: Context,
    val player: Player
) : ViewModel() {
    private var id = -1L
    private var due = 0L
    val started get() = id != -1L
    private var hadAudio = false
    private var automatic = false
    var error by mutableStateOf<String?>(null)
        private set
    private var timeout: Job? = null
    private var loading: Job? = null
    private var stopped = false

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                AlarmTrace.note(app, id, "播放异常 " + error.errorCode)
                fail()
            }
            override fun onRenderedFirstFrame() {
                if (started && !stopped) AlarmTrace.note(app, id, "视频首帧已渲染")
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    timeout?.cancel()
                    val locked = AlarmTrace.isLocked(app)
                    AlarmTrace.note(app, id, "播放器开始播放")
                    if (id < -1L) LockTrial.record(app, id, when {
                        !automatic -> TrialStage.MANUAL_PLAY
                        locked -> TrialStage.AUTO_PLAY
                        else -> TrialStage.UNLOCKED_PLAY
                    })
                    if (player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) {
                        hadAudio = true
                        OnReceiveNotificationService.dismiss(app, id)
                    } else if (!stopped) {
                        AudioBackup.alert(app, id, due)
                    }
                }
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!stopped && error == null && !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                    timeout?.cancel()
                    OnReceiveNotificationService.dismiss(app, id)
                }
            }
        })
    }

    fun loadAlarm(alarmId: Long, fromFullScreen: Boolean, occurrence: Long) {
        automatic = fromFullScreen
        if (started || stopped) return
        id = alarmId
        due = occurrence
        timeout = viewModelScope.launch {
            delay(12_000)
            fail()
        }
        loading = viewModelScope.launch {
            try {
                val trial = if (id < -1) LockTrial.read(app) else null
                if (trial != null && !trial.playable(id, SystemClock.elapsedRealtime())) {
                    timeout?.cancel()
                    error = "测试已结束"
                    return@launch
                }
                val uri = if (trial?.source == 0L) {
                    Uri.parse("android.resource://${app.packageName}/${R.raw.alarm_check}")
                } else {
                    val row = dao.getById(trial?.source ?: id)
                    if (row == null) {
                        timeout?.cancel()
                        error = "所选闹钟已删除"
                        if (trial != null) LockTrial.record(app, id, TrialStage.FAILED)
                        return@launch
                    }
                    withContext(Dispatchers.IO) {
                        val file = localVideo(app, row.fileName)
                        check(file.isFile && file.length() > 0)
                        Uri.fromFile(file)
                    }
                }
                if (stopped || error != null) return@launch
                if (trial != null && !LockTrial.read(app).playable(id, SystemClock.elapsedRealtime())) return@launch
                player.setMediaItem(MediaItem.fromUri(uri))
                player.prepare()
                player.play()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail()
            }
        }
    }

    private fun fail() {
        if (error != null || stopped) return
        AlarmTrace.note(app, id, "加载超时或失败")
        error = "视频无法播放，请检查文件"
        timeout?.cancel()
        player.stop()
        if (id < -1L) LockTrial.record(app, id, TrialStage.FAILED)
        notices.reportPlaybackError(id, due, hadAudio)
    }

    fun stop(userClosed: Boolean = true) {
        if (stopped) return
        stopped = true
        loading?.cancel()
        timeout?.cancel()
        player.stop()
        if (started && userClosed) OnReceiveNotificationService.dismiss(app, id)
    }

    override fun onCleared() {
        stop(userClosed = false)
        player.release()
        super.onCleared()
    }
}
