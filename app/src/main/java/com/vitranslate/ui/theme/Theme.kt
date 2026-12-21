package com.vitranslate.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitranslate.core.Side

/*
 * Design system. Each person in a conversation owns a colour (you: lapis blue,
 * them: coral) used for their bubbles, mic button and language pill on both halves,
 * so who-said-what reads at a glance. Neutrals are warm paper in light mode and
 * deep ink in dark mode.
 */

private val Lapis = Color(0xFF2F4BD8)
private val LapisLight = Color(0xFFA9B8FF)
// Deep enough for white text and labels on paper to pass WCAG AA (5.2:1 and 4.7:1).
private val Coral = Color(0xFFBF4423)
private val CoralLight = Color(0xFFFF9E80)
private val Teal = Color(0xFF0F8B7D)
private val TealLight = Color(0xFF5DD9C7)

private val LightColors = lightColorScheme(
    primary = Lapis,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDEE3FF),
    onPrimaryContainer = Color(0xFF0A1A6B),
    secondary = Coral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE1D6),
    onSecondaryContainer = Color(0xFF5A1A06),
    tertiary = Teal,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF3EC),
    onTertiaryContainer = Color(0xFF00382F),
    background = Color(0xFFF6F4F0),
    onBackground = Color(0xFF1B1C22),
    surface = Color(0xFFF6F4F0),
    onSurface = Color(0xFF1B1C22),
    surfaceVariant = Color(0xFFE6E3DD),
    onSurfaceVariant = Color(0xFF5B5C66),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFBF8),
    surfaceContainer = Color(0xFFF0EDE8),
    surfaceContainerHigh = Color(0xFFEAE7E1),
    surfaceContainerHighest = Color(0xFFE3E0DA),
    outline = Color(0xFF8C8D96),
    outlineVariant = Color(0xFFD6D3CC),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = LapisLight,
    onPrimary = Color(0xFF0A1A6B),
    primaryContainer = Color(0xFF26368F),
    onPrimaryContainer = Color(0xFFDEE3FF),
    secondary = CoralLight,
    onSecondary = Color(0xFF5A1A06),
    secondaryContainer = Color(0xFF7A2E16),
    onSecondaryContainer = Color(0xFFFFE1D6),
    tertiary = TealLight,
    onTertiary = Color(0xFF00382F),
    tertiaryContainer = Color(0xFF005046),
    onTertiaryContainer = Color(0xFFCDF3EC),
    background = Color(0xFF101220),
    onBackground = Color(0xFFE5E4EC),
    surface = Color(0xFF101220),
    onSurface = Color(0xFFE5E4EC),
    surfaceVariant = Color(0xFF2A2D3E),
    onSurfaceVariant = Color(0xFFB4B5C4),
    surfaceContainerLowest = Color(0xFF0B0D18),
    surfaceContainerLow = Color(0xFF161929),
    surfaceContainer = Color(0xFF1B1E2F),
    surfaceContainerHigh = Color(0xFF22263A),
    surfaceContainerHighest = Color(0xFF2B2F45),
    outline = Color(0xFF8C8EA0),
    outlineVariant = Color(0xFF3A3E52),
)

@Immutable
data class SpeakerColors(
    val accent: Color,
    val onAccent: Color,
    val bubble: Color,
    val onBubble: Color,
)

@Immutable
data class SpeakerPalette(val near: SpeakerColors, val far: SpeakerColors) {
    fun of(side: Side) = if (side == Side.NEAR) near else far
}

private val LightSpeakers = SpeakerPalette(
    near = SpeakerColors(Lapis, Color.White, Color(0xFFDEE3FF), Color(0xFF0A1A6B)),
    far = SpeakerColors(Coral, Color.White, Color(0xFFFFE1D6), Color(0xFF5A1A06)),
)

private val DarkSpeakers = SpeakerPalette(
    near = SpeakerColors(LapisLight, Color(0xFF0A1A6B), Color(0xFF26368F), Color(0xFFE6EAFF)),
    far = SpeakerColors(CoralLight, Color(0xFF5A1A06), Color(0xFF6E2A14), Color(0xFFFFE8DF)),
)

val LocalSpeakers = staticCompositionLocalOf { LightSpeakers }

private val base = Typography()

/** System fonts carry Devanagari and CJK; sizes favour reading at arm's length across a table. */
private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

object AppText {
    /** The other person's words, translated: the thing you came to read. */
    val translation = TextStyle(fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.Medium)
    /** Your own words, shown back to you smaller. */
    val own = TextStyle(fontSize = 17.sp, lineHeight = 24.sp)
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

@Composable
fun ViTranslateTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSpeakers provides if (darkTheme) DarkSpeakers else LightSpeakers) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
