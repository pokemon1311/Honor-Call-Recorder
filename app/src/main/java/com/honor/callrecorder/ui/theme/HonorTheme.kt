package com.honor.callrecorder.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val HonorBlue = Color(0xFF007DFF)
val HonorBlueDeep = Color(0xFF004FC4)
val HonorCyan = Color(0xFF00A8E8)
val HonorGreen = Color(0xFF1DB954)
val HonorOrange = Color(0xFFFF9500)
val HonorRed = Color(0xFFFF3B30)
val HonorRedDeep = Color(0xFFC62828)

val AvatarColors = listOf(
    Color(0xFF007DFF),
    Color(0xFF00A896),
    Color(0xFF5856D6),
    Color(0xFFFF6B35),
    Color(0xFF2E7D32),
    Color(0xFF8E24AA)
)

@Composable
fun HonorMagicTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = HonorBlue,
            background = Color(0xFF0A0B0E),
            surface = Color(0xFF17191E),
            surfaceVariant = Color(0xFF22252D),
            onBackground = Color(0xFFF3F5F8),
            onSurface = Color(0xFFF3F5F8)
        )
    } else {
        lightColorScheme(
            primary = HonorBlue,
            background = Color(0xFFF3F5F8),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9EDF3),
            onBackground = Color(0xFF14161A),
            onSurface = Color(0xFF14161A)
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
