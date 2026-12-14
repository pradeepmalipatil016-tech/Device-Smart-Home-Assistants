package com.scrollless.app.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LesslyDarkColors = darkColorScheme(
    primary = Color(0xFFB5C6FF),
    onPrimary = Color(0xFF172C5D),
    primaryContainer = Color(0xFF30477D),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFC4B5FF),
    onSecondary = Color(0xFF30245D),
    secondaryContainer = Color(0xFF493B75),
    onSecondaryContainer = Color(0xFFE8DDFF),
    tertiary = Color(0xFF8DE3F2),
    onTertiary = Color(0xFF00363D),
    background = Color(0xFF060916),
    onBackground = Color(0xFFF0F2FF),
    surface = Color(0xFF10162B),
    onSurface = Color(0xFFF0F2FF),
    surfaceVariant = Color(0xFF19213C),
    onSurfaceVariant = Color(0xFFAEB8D8)
)

private val LesslyLightColors = lightColorScheme(
    primary = Color(0xFF3D579B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF101C39),
    secondary = Color(0xFF66518F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9DEFF),
    onSecondaryContainer = Color(0xFF21143F),
    tertiary = Color(0xFF006874),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF171B28),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171B28),
    surfaceVariant = Color(0xFFE8EAF2),
    onSurfaceVariant = Color(0xFF454B5B)
)

@Composable
fun ScrollLessTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) LesslyDarkColors else LesslyLightColors,
        content = content
    )
}
