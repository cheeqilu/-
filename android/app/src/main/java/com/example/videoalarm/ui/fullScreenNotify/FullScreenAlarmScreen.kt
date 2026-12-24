package com.example.videoalarm.ui.fullScreenNotify

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView

@Composable
fun FullScreenAlarmScreen(viewModel: FullScreenAlarmViewModel, label: String?, close: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context -> PlayerView(context).apply { player = viewModel.player } }
        )
        viewModel.error?.let { Text(it, Modifier.align(Alignment.Center), color = Color.White) }
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(14.dp)
                .clip(RoundedCornerShape(26.dp)).background(Color.Black.copy(alpha = .56f)).padding(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            Button(onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("关闭视频闹钟") }
            if (label != null) Text(
                "同时请求停止时钟 " + label,
                color = Color.White,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp)
            )
        }
    }
}
