package com.example.videoalarm.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)

val Typography = Typography(
    headlineMedium = style(26, 36, FontWeight.SemiBold),
    titleLarge = style(21, 29, FontWeight.SemiBold),
    titleMedium = style(17, 25, FontWeight.SemiBold),
    titleSmall = style(15, 22, FontWeight.Medium),
    bodyLarge = style(16, 25), bodyMedium = style(14, 22), bodySmall = style(13, 20),
    labelLarge = style(15, 21, FontWeight.Medium), labelMedium = style(13, 19, FontWeight.Medium)
)
