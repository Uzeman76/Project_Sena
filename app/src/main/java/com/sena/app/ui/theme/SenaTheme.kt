package com.sena.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sena.app.model.ThemeMode

private val SenaLightColors = lightColorScheme(
    primary = Color(0xFF6B5CE7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9E6FF),
    onPrimaryContainer = Color(0xFF21166B),
    secondary = Color(0xFFFF6584),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDCE3),
    onSecondaryContainer = Color(0xFF5C0B23),
    tertiary = Color(0xFF26A69A),
    onTertiary = Color.White,
    background = Color(0xFFF8F7FC),
    onBackground = Color(0xFF1A1926),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1926),
    surfaceVariant = Color(0xFFEFEDF7),
    onSurfaceVariant = Color(0xFF55536B),
    outline = Color(0xFFD5D2E3)
)

private val SenaDarkColors = darkColorScheme(
    primary = Color(0xFFA79BFF),
    onPrimary = Color(0xFF1D115D),
    primaryContainer = Color(0xFF3E30A1),
    onPrimaryContainer = Color(0xFFE9E6FF),
    secondary = Color(0xFFFF8BA3),
    onSecondary = Color(0xFF5B0B21),
    secondaryContainer = Color(0xFF81203B),
    onSecondaryContainer = Color(0xFFFFDCE3),
    tertiary = Color(0xFF5DD5C7),
    onTertiary = Color(0xFF003731),
    background = Color(0xFF12111A),
    onBackground = Color(0xFFECEAF5),
    surface = Color(0xFF1B1A26),
    onSurface = Color(0xFFECEAF5),
    surfaceVariant = Color(0xFF272536),
    onSurfaceVariant = Color(0xFFB8B4CC),
    outline = Color(0xFF454259)
)

@Composable
fun SenaTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (darkTheme) SenaDarkColors else SenaLightColors,
        content = content
    )
}
