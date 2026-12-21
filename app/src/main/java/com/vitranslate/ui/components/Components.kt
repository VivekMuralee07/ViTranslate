package com.vitranslate.ui.components

import androidx.compose.animation.animateColorAsState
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
) {
    val breathe = loopingFloat(
        from = 1f,
        to = 1.12f,
        spec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        still = 1.06f,
        label = "breathe",
    )
    val voice by animateFloatAsState(if (listening) level else 0f, spring(stiffness = 400f), label = "voice")
    val container by animateColorAsState(
        when {
            !enabled && !busy -> MaterialTheme.colorScheme.surfaceVariant
            else -> colors.accent
        },
        label = "container",
    )

    Box(Modifier.size(size * 1.55f), contentAlignment = Alignment.Center) {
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
                        if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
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
            maxLines = 2,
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
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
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
