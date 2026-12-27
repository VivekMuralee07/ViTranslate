package com.vitranslate.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.border
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import com.vitranslate.core.Language
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vitranslate.ui.theme.glass
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vitranslate.pipeline.Phase
import com.vitranslate.ui.theme.SpeakerColors

/**
 * The talk button: a large circle in the speaker's colour. While listening, a soft ring
 * breathes and swells with the voice level so the speaker can see they are being heard.
 */
@Composable
fun MicButton(
    colors: SpeakerColors,
    listening: Boolean,
    busy: Boolean,
    enabled: Boolean,
    level: Float,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = 84.dp,
    /** Show a stop icon while listening; off when a tap starts a turn rather than ending one. */
    showStop: Boolean = listening,
    /** Changes to play a one-off ring around the button ("your turn"). */
    cue: Int = 0,
) {
    val ring = remember { Animatable(1f) }
    LaunchedEffect(cue) {
        if (cue > 0) {
            ring.snapTo(0f)
            ring.animateTo(1f, tween(900, easing = LinearOutSlowInEasing))
        }
    }
    val breathe = loopingFloat(
        from = 1f,
        to = 1.08f,
        spec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        still = 1.06f,
        label = "breathe",
    )
    // Follows the voice, softly: a low-stiffness, well-damped spring.
    val voice by animateFloatAsState(if (listening) level else 0f, spring(dampingRatio = 0.85f, stiffness = 180f), label = "voice")
    val container by animateColorAsState(
        when {
            !enabled && !busy -> MaterialTheme.colorScheme.surfaceVariant
            else -> colors.accent
        },
        label = "container",
    )

    Box(Modifier.size(size * 1.55f), contentAlignment = Alignment.Center) {
        if (ring.value < 1f) {
            Box(
                Modifier
                    .size(size)
                    .scale(1f + ring.value * 0.5f)
                    .border(3.dp, colors.accent.copy(alpha = 1f - ring.value), CircleShape)
            )
        }
        if (listening) {
            Box(
                Modifier
                    .size(size)
                    .scale(breathe + voice * 0.45f)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.18f))
            )
            Box(
                Modifier
                    .size(size)
                    .scale(1f + voice * 0.22f)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.22f))
            )
        }
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = container,
            contentColor = if (enabled || busy) colors.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            shadowElevation = if (enabled) 6.dp else 0.dp,
            modifier = Modifier
                .size(size)
                .semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    busy -> CircularProgressIndicator(
                        color = colors.onAccent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(size * 0.42f),
                    )
                    else -> Icon(
                        if (listening && showStop) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(size * 0.42f),
                    )
                }
            }
        }
    }
}

/** A rounded label with a coloured dot, e.g. a language name or the pipeline state. */
@Composable
fun Pill(
    text: String,
    dot: Color?,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

/** The pipeline state as a small chip whose dot pulses while work is in progress. */
@Composable
fun StatusChip(phase: Phase, text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val color = when (phase) {
        Phase.READY -> scheme.tertiary
        Phase.LISTENING -> scheme.error
        Phase.FAILED -> scheme.error
        Phase.LOADING, Phase.RECOGNISING, Phase.TRANSLATING, Phase.SPEAKING -> scheme.primary
    }
    val working = phase != Phase.READY && phase != Phase.FAILED
    val alpha = loopingFloat(
        from = 1f,
        to = if (working) 0.25f else 1f,
        spec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        still = 1f,
        label = "alpha",
    )
    Row(
        modifier
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { this.alpha = alpha }.clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/** A titled group on a card, for settings and setup. */
@Composable
fun SectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = modifier.fillMaxWidth().then(Modifier.glass(MaterialTheme.shapes.large)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(com.vitranslate.ui.theme.LocalGlass.current.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            content()
        }
    }
}

/**
 * A value that loops forever, such as a breathing ring or a blinking dot. In previews and
 * screenshot tests (inspection mode) it holds still at [still], so rendering can settle.
 */
@Composable
fun loopingFloat(
    from: Float,
    to: Float,
    spec: androidx.compose.animation.core.InfiniteRepeatableSpec<Float>,
    still: Float,
    label: String,
): Float {
    if (androidx.compose.ui.platform.LocalInspectionMode.current) return still
    val transition = rememberInfiniteTransition(label = label)
    val value by transition.animateFloat(from, to, spec, label = label)
    return value
}

/**
 * The language pill doubles as a drop-down: tap it to change this half's language.
 * Picking the other half's language swaps the two sides.
 */
@Composable
fun LanguageMenu(
    selected: Language,
    other: Language,
    accent: Color,
    enabled: Boolean,
    onSelect: (Language) -> Unit,
    modifier: Modifier = Modifier,
    initiallyOpen: Boolean = false,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    verticalPadding: Dp = 6.dp,
    languages: List<Language> = Language.entries,
    otherNote: String = "swaps sides",
    contentColor: Color = Color.Unspecified,
) {
    var open by remember { mutableStateOf(initiallyOpen) }
    Box(modifier) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(container)
                .clickable(enabled = enabled, onClickLabel = "Change language") { open = true }
                .padding(start = 12.dp, end = 6.dp, top = verticalPadding, bottom = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(8.dp))
            Text(selected.nativeName, style = textStyle, maxLines = 1, color = contentColor)
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = (if (contentColor == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else contentColor)
                    .copy(alpha = if (enabled) 1f else 0.4f),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            languages.forEach { lang ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(lang.nativeName, style = MaterialTheme.typography.bodyLarge)
                            val note = when (lang) {
                                selected -> lang.englishName
                                other -> "${lang.englishName} · $otherNote"
                                else -> lang.englishName
                            }
                            if (lang.nativeName != lang.englishName || lang == other) {
                                Text(
                                    note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    leadingIcon = {
                        if (lang == selected) {
                            Icon(Icons.Default.Check, null, tint = accent)
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                    onClick = {
                        open = false
                        if (lang != selected) onSelect(lang)
                    },
                )
            }
        }
    }
}

/** True when the screen is wider than it is tall (a phone turned on its side): layouts go side by side. */
@Composable
fun isLandscape(): Boolean {
    val size = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    return size.width > size.height
}

/** A large title bar in portrait; a compact one on its side, where height is short. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TitleBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    windowInsets: androidx.compose.foundation.layout.WindowInsets = androidx.compose.material3.TopAppBarDefaults.windowInsets,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior? = null,
    colors: androidx.compose.material3.TopAppBarColors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(),
) {
    if (isLandscape()) {
        androidx.compose.material3.TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions, windowInsets = windowInsets, scrollBehavior = scrollBehavior, colors = colors)
    } else {
        androidx.compose.material3.LargeTopAppBar(title = title, navigationIcon = navigationIcon, actions = actions, windowInsets = windowInsets, scrollBehavior = scrollBehavior, colors = colors)
    }
}
