package com.vitranslate.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Blue = Color(0xFF1E5AA8)
private val Amber = Color(0xFFFFB300)

private val Light = lightColorScheme(
    primary = Blue,
    secondary = Color(0xFF8A5A00),
    secondaryContainer = Color(0xFFFFE0A3),
    tertiary = Color(0xFF00696B),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA8C8FF),
    secondary = Amber,
    tertiary = Color(0xFF4FD8DA),
)

@Composable
fun ViTranslateTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
