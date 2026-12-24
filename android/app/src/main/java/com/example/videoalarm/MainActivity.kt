package com.example.videoalarm

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.videoalarm.alarmSystem.AlarmScheduler
import com.example.videoalarm.ui.theme.VideoAlarmTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var alarmScheduler: AlarmScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VideoAlarmTheme {
                var showGuide by remember { mutableStateOf(!AlarmPermissions.guideSeen(this)) }
                if (showGuide) {
                    PermissionComposable(firstVisit = true) {
                        AlarmPermissions.markGuideSeen(this)
                        showGuide = false
                    }
                } else {
                    VideoAlarmApp()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Special access can change while the user is in the system settings.
        lifecycleScope.launch {
            try {
                alarmScheduler.restore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e("VideoAlarm", "Could not restore scheduled alarms", failure)
                Toast.makeText(
                    this@MainActivity, "恢复闹钟失败，请重新打开应用并检查闹钟", Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
