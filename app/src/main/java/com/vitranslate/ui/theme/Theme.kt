package com.vitranslate.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitranslate.core.Side

/*
 * Design system. The app comes in curated palettes, each with a light and a dark version. In a
 * conversation each person owns a colour (you: the palette's primary, them: its secondary) used for
 * their bubbles, mic button and language pill on both halves, so who-said-what reads at a glance.
 * Screens sit on a soft gradient backdrop tinted by the palette, with translucent "glass" cards.
 */

/** A curated palette: the colours for you, the other person and accents, in light and dark. */
enum class Palette(
    val label: String,
    val primary: Color,
    val primaryDark: Color,
    val secondary: Color,
    val secondaryDark: Color,
    val tertiary: Color,
    val tertiaryDark: Color,
) {
    // Deep enough for white text on each light colour to pass WCAG AA.
    LAPIS("Lapis", Color(0xFF2F4BD8), Color(0xFFA9B8FF), Color(0xFFBF4423), Color(0xFFFF9E80), Color(0xFF0F8B7D), Color(0xFF5DD9C7)),
    MIDNIGHT("Midnight", Color(0xFF6242E8), Color(0xFFC6B8FF), Color(0xFF0B7593), Color(0xFF7FD6F2), Color(0xFFAD2F78), Color(0xFFFFA8D6)),
    EMERALD("Emerald", Color(0xFF0B7A5C), Color(0xFF6FDDB5), Color(0xFF9A5200), Color(0xFFFFC27A), Color(0xFF2D5BD0), Color(0xFFA9BEFF)),
    SUNSET("Sunset", Color(0xFFC2410C), Color(0xFFFFB38A), Color(0xFF4F46E5), Color(0xFFB9B5FF), Color(0xFFBE185D), Color(0xFFFFA8C8)),
    ROSE("Rose", Color(0xFFB4235A), Color(0xFFFFB0C8), Color(0xFF0F766E), Color(0xFF7FE0D4), Color(0xFF7C3AED), Color(0xFFCDB8FF)),
    GRAPHITE("Graphite", Color(0xFF3B4A55), Color(0xFFB8C7D2), Color(0xFFB8470D), Color(0xFFFFB38A), Color(0xFF0F766E), Color(0xFF7FE0D4)),
    ;

    companion object {
        fun of(name: String?): Palette = entries.firstOrNull { it.name == name } ?: LAPIS
    }
}

/** Light, dark, or whatever the phone is set to. */
enum class ThemeMode(val label: String) {
    SYSTEM("Follow phone"), LIGHT("Light"), DARK("Dark");

    companion object {
        fun of(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

private fun mix(a: Color, b: Color, t: Float) = lerp(a, b, t)

/** The full Material colour scheme for [p]: accents from the palette, neutrals faintly tinted by it. */
fun colorSchemeFor(p: Palette, dark: Boolean): ColorScheme {
    val primary = p.primary
    if (!dark) {
        return lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = mix(Color.White, primary, 0.15f),
            onPrimaryContainer = mix(primary, Color.Black, 0.55f),
            secondary = p.secondary,
            onSecondary = Color.White,
            secondaryContainer = mix(Color.White, p.secondary, 0.15f),
            onSecondaryContainer = mix(p.secondary, Color.Black, 0.55f),
            tertiary = p.tertiary,
            onTertiary = Color.White,
            tertiaryContainer = mix(Color.White, p.tertiary, 0.15f),
            onTertiaryContainer = mix(p.tertiary, Color.Black, 0.55f),
            background = mix(Color(0xFFF7F7FA), primary, 0.035f),
            onBackground = Color(0xFF1A1B22),
            surface = mix(Color(0xFFF7F7FA), primary, 0.035f),
            onSurface = Color(0xFF1A1B22),
            surfaceVariant = mix(Color(0xFFE5E5EB), primary, 0.06f),
            onSurfaceVariant = Color(0xFF575966),
            surfaceTint = primary,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = mix(Color(0xFFFCFCFD), primary, 0.02f),
            surfaceContainer = mix(Color(0xFFF0F0F4), primary, 0.05f),
            surfaceContainerHigh = mix(Color(0xFFEAEAEF), primary, 0.06f),
            surfaceContainerHighest = mix(Color(0xFFE3E3E9), primary, 0.07f),
            outline = Color(0xFF878997),
            outlineVariant = mix(Color(0xFFD5D5DD), primary, 0.06f),
            error = Color(0xFFBA1A1A),
        )
    }
    val pd = p.primaryDark
    return darkColorScheme(
        primary = pd,
        onPrimary = mix(primary, Color.Black, 0.6f),
        primaryContainer = mix(primary, Color.Black, 0.3f),
        onPrimaryContainer = mix(Color.White, pd, 0.25f),
        secondary = p.secondaryDark,
        onSecondary = mix(p.secondary, Color.Black, 0.6f),
        secondaryContainer = mix(p.secondary, Color.Black, 0.35f),
        onSecondaryContainer = mix(Color.White, p.secondaryDark, 0.25f),
        tertiary = p.tertiaryDark,
        onTertiary = mix(p.tertiary, Color.Black, 0.6f),
        tertiaryContainer = mix(p.tertiary, Color.Black, 0.35f),
        onTertiaryContainer = mix(Color.White, p.tertiaryDark, 0.25f),
        background = mix(Color(0xFF0D0E15), primary, 0.07f),
        onBackground = Color(0xFFE6E6EE),
        surface = mix(Color(0xFF0D0E15), primary, 0.07f),
        onSurface = Color(0xFFE6E6EE),
        surfaceVariant = mix(Color(0xFF2A2C3A), primary, 0.08f),
        onSurfaceVariant = Color(0xFFB3B5C3),
        surfaceTint = pd,
        surfaceContainerLowest = mix(Color(0xFF08090F), primary, 0.05f),
        surfaceContainerLow = mix(Color(0xFF14151E), primary, 0.08f),
        surfaceContainer = mix(Color(0xFF191A25), primary, 0.09f),
        surfaceContainerHigh = mix(Color(0xFF20222E), primary, 0.10f),
        surfaceContainerHighest = mix(Color(0xFF282A38), primary, 0.11f),
        outline = Color(0xFF8C8EA0),
        outlineVariant = mix(Color(0xFF383A4C), primary, 0.10f),
    )
}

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

private fun speakersFor(s: ColorScheme) = SpeakerPalette(
    near = SpeakerColors(s.primary, s.onPrimary, s.primaryContainer, s.onPrimaryContainer),
    far = SpeakerColors(s.secondary, s.onSecondary, s.secondaryContainer, s.onSecondaryContainer),
)

val LocalSpeakers = staticCompositionLocalOf { speakersFor(colorSchemeFor(Palette.LAPIS, false)) }

/** The colours of the gradient backdrop and the glass cards that sit on it. */
@Immutable
data class Glass(
    val dark: Boolean,
    /** The backdrop's base, and the three soft glows drawn over it. */
    val base: Color,
    val glowA: Color,
    val glowB: Color,
    val glowC: Color,
    /** A glass card's fill and the light catching its edge. */
    val fill: Color,
    val edgeTop: Color,
    val edgeBottom: Color,
    /** The signature gradient: buttons, the selected tab, the translation card. */
    val accent: Brush,
)

private fun glassFor(s: ColorScheme, dark: Boolean) = Glass(
    dark = dark,
    base = s.background,
    glowA = s.primary.copy(alpha = if (dark) 0.30f else 0.20f),
    glowB = s.tertiary.copy(alpha = if (dark) 0.22f else 0.16f),
    glowC = s.secondary.copy(alpha = if (dark) 0.18f else 0.12f),
    fill = if (dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.66f),
    edgeTop = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.95f),
    edgeBottom = if (dark) Color.White.copy(alpha = 0.04f) else s.primary.copy(alpha = 0.10f),
    accent = Brush.linearGradient(listOf(s.primary, mix(s.primary, s.tertiary, 0.55f))),
)

val LocalGlass = staticCompositionLocalOf { glassFor(colorSchemeFor(Palette.LAPIS, false), false) }

/** The palette's soft gradient behind a screen: a tinted base with three blurred glows. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val g = LocalGlass.current
    Box(
        modifier
            .fillMaxSize()
            .background(g.base)
            .drawBehind {
                val w = size.width
                val h = size.height
                val r = maxOf(w, h)
                drawRect(Brush.radialGradient(listOf(g.glowA, Color.Transparent), Offset(w * 0.05f, h * 0.02f), r * 0.75f))
                drawRect(Brush.radialGradient(listOf(g.glowB, Color.Transparent), Offset(w * 1.0f, h * 0.45f), r * 0.65f))
                drawRect(Brush.radialGradient(listOf(g.glowC, Color.Transparent), Offset(w * 0.15f, h * 1.0f), r * 0.6f))
            },
    ) {
        // Text and icons on the backdrop read in the theme's own colour, as on a Surface.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() }
    }
}

/**
 * A translucent glass card: a soft fill and a light-catching edge. [elevated] cards are a little
 * more opaque, to stand forward; there's no shadow, which would show through the fill.
 */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(26.dp), elevated: Boolean = true): Modifier {
    val g = LocalGlass.current
    val fill = if (elevated) g.fill.copy(alpha = (g.fill.alpha * 1.25f).coerceAtMost(0.85f)) else g.fill
    return this
        .background(fill, shape)
        .border(1.dp, Brush.verticalGradient(listOf(g.edgeTop, g.edgeBottom)), shape)
}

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
fun ViTranslateTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    palette: Palette = Palette.LAPIS,
    content: @Composable () -> Unit,
) {
    val scheme = colorSchemeFor(palette, darkTheme)
    CompositionLocalProvider(
        LocalSpeakers provides speakersFor(scheme),
        LocalGlass provides glassFor(scheme, darkTheme),
    ) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
