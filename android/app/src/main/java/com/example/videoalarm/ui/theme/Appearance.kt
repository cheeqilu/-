package com.example.videoalarm.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun ClockMark(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(primary, r * .83f, style = Stroke(r * .15f))
        drawPath(Path().apply {
            moveTo(r * .8f, r * .56f)
            lineTo(r * 1.48f, r)
            lineTo(r * .8f, r * 1.44f)
            close()
        }, primary)
    }
}

/** A scalable illustration. Keep the left half quiet for the time, even in landscape. */
@Composable
internal fun Horizon(title: String, time: String, subtitle: String, modifier: Modifier = Modifier,
                     tones: Tones = LocalTones.current, compact: Boolean = false) {
    val palette = tones.palette
    val accent = rgb(tones.primary)
    val ink = rgb(tones.text)
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(if (compact) 22.dp else 28.dp))
        .background(rgb(tones.hero))) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val r = minOf(w * .078f, h * .18f)
            val centre = Offset(w * .793f, h * .385f)
            val sky = if (tones.dark) rgb(mix(tones.hero, palette.ink, 44)) else rgb(palette.sky)
            drawRect(Brush.linearGradient(listOf(rgb(tones.hero), sky), Offset(.43f*w, .32f*h), Offset(w, .86f*h)))
            val sun = if (tones.dark) Color(0xFFFFF3D6) else Color(0xFFFFF8E0)
            drawCircle(sun.copy(.12f), r*1.84f, centre)
            drawCircle(sun.copy(.23f), r*1.37f, centre)
            drawCircle(sun, r, centre)
            if (tones.dark) {
                drawCircle(sky, r*.85f, centre + Offset(r*.37f, -r*.25f))
                for ((x,y) in listOf(.62f to .24f,.91f to .19f,.68f to .47f,.57f to .14f,.94f to .42f)) {
                    val point = Offset(w*x, h*y)
                    drawLine(sun, point-Offset(0f,r*.09f), point+Offset(0f,r*.09f), 1.dp.toPx())
                    drawLine(sun, point-Offset(r*.07f,0f), point+Offset(r*.07f,0f), 1.dp.toPx())
                }
            } else {
                for ((x,y) in listOf(.58f to .35f, .91f to .26f)) {
                    val px = w*x
                    val py = h*y
                    drawPath(Path().apply {
                        moveTo(px,py)
                        quadraticTo(px+r*.19f,py-r*.08f,px+r*.32f,py+r*.08f)
                        quadraticTo(px+r*.41f,py-r*.13f,px+r*.62f,py-r*.11f)
                    }, accent.copy(.64f), style = Stroke(1.4.dp.toPx()))
                }
            }
            val hill = if (tones.dark) rgb(palette.petal) else rgb(palette.ink)
            drawPath(Path().apply {
                moveTo(w*.26f,h)
                cubicTo(.51f*w,1.04f*h,.54f*w,.47f*h,.72f*w,.58f*h)
                cubicTo(.85f*w,.67f*h,.91f*w,.54f*h,w,.48f*h)
                lineTo(w,h); close()
            }, hill.copy(.16f))
            drawPath(Path().apply {
                moveTo(.48f*w,h)
                cubicTo(.65f*w,.71f*h,.76f*w,.81f*h,.89f*w,.59f*h)
                quadraticTo(.96f*w,.5f*h,w,.55f*h)
                lineTo(w,h); close()
            }, hill.copy(.25f))
            drawPath(Path().apply {
                moveTo(.54f*w,h)
                cubicTo(.68f*w,.68f*h,.77f*w,.59f*h,w,.86f*h)
                lineTo(w,h); close()
            }, hill.copy(if (tones.dark) .26f else .48f))
            drawRect(Brush.horizontalGradient(listOf(rgb(tones.hero), rgb(tones.hero).copy(alpha = 0f)),
                startX = w*.30f, endX = w*.64f))
        }
        Column(Modifier.padding(horizontal = if (compact) 18.dp else 22.dp,
            vertical = if (compact) 14.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = ink, style = MaterialTheme.typography.labelMedium)
            Text(time, fontWeight = FontWeight.Medium, letterSpacing = (-1.4).sp, color = ink,
                fontSize = if (compact) 34.sp else 46.sp, lineHeight = if (compact) 42.sp else 55.sp)
            Text(subtitle, color = ink, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun ThemeButton() {
    var open by rememberSaveable { mutableStateOf(false) }
    val tones = LocalTones.current
    TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Box(Modifier.size(18.dp).background(Brush.linearGradient(listOf(
            rgb(tones.palette.petal), rgb(tones.palette.ink))), CircleShape))
        Spacer(Modifier.width(6.dp))
        Text("主题")
    }
    if (open) AppearancePicker { open = false }
}

@Composable
private fun AppearancePicker(close: () -> Unit) {
    val context = LocalContext.current
    val initial = LocalLook.current
    var key by rememberSaveable { mutableStateOf(initial.palette.key) }
    var mode by rememberSaveable { mutableStateOf(initial.mode.key) }
    val selection = Look.from(key, mode)
    val dark = selection.dark(isSystemInDarkTheme())
    val tones = remember(selection, dark) { Tones(selection.palette, dark) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MaterialTheme(colorScheme = tones.scheme(), typography = Typography, shapes = MaterialTheme.shapes) {
            val c = MaterialTheme.colorScheme
            Surface(Modifier.padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(),
                color = c.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(20.dp)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("主题与外观", style = MaterialTheme.typography.titleLarge)
                        Horizon("效果预览", "07:30", selection.palette.title + "  ·  " + selection.mode.title,
                            tones = tones, compact = true)
                        Text("显示模式", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(c.background).padding(4.dp).selectableGroup()) {
                            LightMode.entries.forEach { option ->
                                val selected = mode == option.key
                                Box(Modifier.weight(if (option == LightMode.AUTO) 1.38f else 1f)
                                    .heightIn(min = 46.dp).clip(MaterialTheme.shapes.small)
                                    .background(if (selected) c.primaryContainer else Color.Transparent)
                                    .selectable(selected, role = Role.RadioButton, onClick = { mode = option.key }),
                                    contentAlignment = Alignment.Center) {
                                    Text(option.title, color = if (selected) c.onPrimaryContainer else c.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Text("主题色", style = MaterialTheme.typography.titleSmall)
                        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Palette.entries.chunked(3).forEach { choices ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    choices.forEach { option ->
                                        val chosen = key == option.key
                                        Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                                            .background(if (chosen) c.secondaryContainer else Color.Transparent)
                                            .selectable(chosen, role = Role.RadioButton, onClick = { key = option.key })
                                            .padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Box(Modifier.size(38.dp).background(Brush.linearGradient(
                                                listOf(rgb(option.petal), rgb(option.ink))), CircleShape),
                                                contentAlignment = Alignment.Center) {
                                                if (chosen) Icon(Icons.Default.Done, contentDescription = null,
                                                    tint = Color.White, modifier = Modifier.size(23.dp)
                                                        .background(rgb(option.ink), CircleShape).padding(2.dp))
                                            }
                                            Text(option.title, color = if (chosen) c.primary else c.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = close, modifier = Modifier.weight(1f)) { Text("取消") }
                        Button(onClick = { context.saveLook(selection); close() },
                            modifier = Modifier.weight(1.55f).heightIn(min = 48.dp)) { Text("应用主题") }
                    }
                }
            }
        }
    }
}
