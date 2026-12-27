package com.vitranslate.ui.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import com.vitranslate.core.Settings
import com.vitranslate.ui.components.SectionCard
import com.vitranslate.ui.theme.Backdrop
import com.vitranslate.ui.theme.LocalGlass
import com.vitranslate.ui.theme.Palette
import com.vitranslate.ui.theme.ThemeMode
import com.vitranslate.ui.theme.ViTranslateTheme
import com.vitranslate.ui.theme.glass

/** Pick a palette from live previews, each drawn in the palette itself, and light, dark or follow-phone. */
@Composable
fun ThemePicker(s: Settings, onChange: ((Settings) -> Settings) -> Unit) {
    val mode = ThemeMode.of(s.themeMode)
    val current = Palette.of(s.theme)
    val dark = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    SectionCard("Appearance", Icons.Default.DarkMode, subtitle = "Light, dark, or match the phone") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = m == mode,
                    onClick = { onChange { it.copy(themeMode = m.name) } },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) { Text(m.label, maxLines = 1) }
            }
        }
    }
    SectionCard("Theme", Icons.Default.Palette, subtitle = "Each preview shows the theme as it will look") {
        Palette.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { p ->
                    PreviewCard(p, dark, selected = p == current, Modifier.weight(1f)) {
                        onChange { it.copy(theme = p.name) }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A tiny home screen in [palette]: backdrop, a glass input, the gradient translation card and a button. */
@Composable
private fun PreviewCard(palette: Palette, dark: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val ring by animateDpAsState(if (selected) 2.5.dp else 0.dp, label = "ring")
    val accentRing = MaterialTheme.colorScheme.primary
    Column(
        modifier
            .clip(shape)
            .then(if (selected) Modifier.border(ring, accentRing, shape) else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape))
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClickLabel = "Use ${palette.label}", onClick = onClick),
    ) {
        ViTranslateTheme(darkTheme = dark, palette = palette) {
            Backdrop(Modifier.height(132.dp)) {
                val g = LocalGlass.current
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(g.accent))
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.height(8.dp).width(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)))
                    }
                    Box(Modifier.fillMaxWidth().height(30.dp).glass(RoundedCornerShape(12.dp), elevated = false)) {
                        Box(Modifier.padding(8.dp).height(6.dp).width(54.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)))
                    }
                    Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp)).background(g.accent)) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.height(6.dp).width(70.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)))
                            Box(Modifier.height(6.dp).width(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)))
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.tertiary).forEach {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(it).border(1.dp, MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(palette.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (selected) Icon(Icons.Default.Check, "Selected", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
