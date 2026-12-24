package com.example.videoalarm.ui.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

internal fun rgb(value: Int) = Color(value or 0xFF000000.toInt())
internal val LocalLook = staticCompositionLocalOf { Look() }
internal val LocalTones = staticCompositionLocalOf { Tones(Palette.BLUE, false) }
private fun Context.stylePrefs() = getSharedPreferences("appearance", Context.MODE_PRIVATE)
private fun SharedPreferences.look() = Look.from(getString("palette", null), getString("mode", null))
internal fun Context.saveLook(value: Look) {
    stylePrefs().edit().putString("palette", value.palette.key).putString("mode", value.mode.key).apply()
}

private val SoftShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

internal fun Tones.scheme(): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val accent = rgb(primary)
    val foreground = rgb(text)
    val card = rgb(panel)
    val low = rgb(soft)
    val bg = rgb(background)
    val high = rgb(tint)
    return base.copy(
        primary = accent, onPrimary = rgb(onPrimary), primaryContainer = high, onPrimaryContainer = foreground,
        secondary = accent, onSecondary = rgb(onPrimary), secondaryContainer = low, onSecondaryContainer = accent,
        tertiary = accent, onTertiary = rgb(onPrimary), tertiaryContainer = high, onTertiaryContainer = foreground,
        background = bg, onBackground = foreground, surface = bg, onSurface = foreground,
        surfaceVariant = card, onSurfaceVariant = rgb(muted), outline = rgb(edge),
        outlineVariant = rgb(edge).copy(alpha = .48f), surfaceTint = accent,
        surfaceDim = bg, surfaceBright = card, surfaceContainerLowest = card,
        surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = card, surfaceContainerHighest = low,
        inversePrimary = rgb(if (dark) palette.ink else palette.petal)
    )
}

@Composable
fun VideoAlarmTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.stylePrefs() }
    var look by remember(prefs) { mutableStateOf(prefs.look()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { settings, _ -> look = settings.look() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        look = prefs.look()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val dark = look.dark(isSystemInDarkTheme())
    val tones = remember(look.palette, dark) { Tones(look.palette, dark) }
    val scheme = remember(tones) { tones.scheme() }
    val view = LocalView.current
    val window = (context as? Activity)?.window
    if (!view.isInEditMode && window != null) {
        SideEffect {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 35) {
                window.statusBarColor = scheme.background.toArgb()
                window.navigationBarColor = scheme.background.toArgb()
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalLook provides look, LocalTones provides tones) {
        MaterialTheme(colorScheme = scheme, shapes = SoftShapes, typography = Typography, content = content)
    }
}
