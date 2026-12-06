package com.cryptery.vault.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB2FF),
    onPrimary = Color(0xFF101830),
    primaryContainer = Color(0xFF24345C),
    onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFF8FD5C8),
    onSecondary = Color(0xFF04201C),
    background = Color(0xFF0A0E16),
    onBackground = Color(0xFFE6E9F2),
    surface = Color(0xFF121722),
    onSurface = Color(0xFFE6E9F2),
    surfaceVariant = Color(0xFF1C2331),
    onSurfaceVariant = Color(0xFFB9C0D0),
    outline = Color(0xFF3A4356),
    error = Color(0xFFFFB4AB)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF3B5BA8),
    background = Color(0xFFF6F7FB),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE7EAF1)
)

@Composable
fun CrypteryTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
