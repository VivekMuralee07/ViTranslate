package com.vitranslate.ui.text

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vitranslate.core.Language

/** Everything the Text page can ask for; all default to doing nothing, for previews. */
class TextActions(
    val onInput: (String) -> Unit = {},
    val onClear: () -> Unit = {},
    val onSwap: () -> Unit = {},
    val onFrom: (Language) -> Unit = {},
    val onTo: (Language) -> Unit = {},
    val onMic: () -> Unit = {},
    val onPaste: () -> Unit = {},
    val onSpeak: (String, Language) -> Unit = { _, _ -> },
    val onCopy: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onShow: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRecent: (RecentTranslation) -> Unit = {},
    val onRemoveRecent: (RecentTranslation) -> Unit = {},
    val onClearRecent: () -> Unit = {},
)

/** The Text page without the phone: language buttons, the input card, the result and Recent. */
@Composable
fun TextTranslateContent(state: TextState, actions: TextActions, modifier: Modifier = Modifier, canPaste: Boolean = true) {
    if (com.vitranslate.ui.components.isLandscape()) {
        // On its side: what you type on the left, the translation (or recent ones) on the right.
        Column(modifier.fillMaxSize()) {
            LanguageBar(state.from, state.to, actions, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Row(Modifier.weight(1f).padding(horizontal = 12.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InputCard(state, actions, canPaste, Modifier.weight(1f).fillMaxHeight())
                if (state.hasInput) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { ResultCard(state, actions) }
                } else if (state.recent.isNotEmpty()) {
                    RecentList(state.recent, actions, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        return
    }
    Column(modifier.fillMaxSize()) {
        LanguageBar(state.from, state.to, actions, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (!state.hasInput) {
            InputCard(state, actions, canPaste, Modifier.padding(horizontal = 12.dp).weight(if (state.recent.isEmpty()) 1f else 0.55f).fillMaxWidth())
            if (state.recent.isNotEmpty()) RecentList(state.recent, actions, Modifier.weight(0.45f))
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { InputCard(state, actions, canPaste, Modifier.fillMaxWidth().heightIn(min = 170.dp)) }
                item { ResultCard(state, actions) }
            }
        }
    }
}

@Composable
private fun LanguageBar(from: Language, to: Language, actions: TextActions, modifier: Modifier = Modifier) {
    var turns by remember { mutableFloatStateOf(0f) }
    val angle by animateFloatAsState(turns * 180f, label = "swap")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LanguageButton(from, to, "Translate from", actions.onFrom, Modifier.weight(1f))
        IconButton(
            onClick = { turns += 1f; actions.onSwap() },
            modifier = Modifier.padding(horizontal = 6.dp).size(48.dp),
        ) {
            Icon(Icons.Default.SwapHoriz, "Swap languages", Modifier.size(28.dp).rotate(angle))
        }
        LanguageButton(to, from, "Translate into", actions.onTo, Modifier.weight(1f))
    }
}

/** A big outlined button with the language's own name; tap it for the list. */
@Composable
private fun LanguageButton(selected: Language, other: Language, role: String, onSelect: (Language) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(28.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable(onClickLabel = "$role: change language") { open = true }
                .semantics { contentDescription = "$role ${selected.englishName}" }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(selected.nativeName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (selected.nativeName != selected.englishName) {
                Text(
                    selected.englishName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            Language.entries.forEach { lang ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(lang.nativeName, style = MaterialTheme.typography.bodyLarge)
                            val note = if (lang == other) "${lang.englishName} · swaps" else lang.englishName
                            if (lang.nativeName != lang.englishName || lang == other) {
                                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    leadingIcon = {
                        if (lang == selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) else Spacer(Modifier.size(24.dp))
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

/** Long text gets smaller, like a sheet of paper filling up. */
private fun sizeFor(text: String) = when {
    text.length < 40 -> 32.sp
    text.length < 120 -> 26.sp
    text.length < 300 -> 21.sp
    else -> 18.sp
}

@Composable
private fun InputCard(state: TextState, actions: TextActions, canPaste: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(36.dp))
            .background(Brush.verticalGradient(listOf(colors.surfaceContainerHigh, colors.surfaceContainer)))
            .animateContentSize(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (state.hasInput) Modifier else Modifier.fillMaxHeight())
                .padding(start = 24.dp, end = 12.dp, top = 22.dp, bottom = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                val style = TextStyle(
                    fontSize = sizeFor(state.input),
                    lineHeight = sizeFor(state.input) * 1.25f,
                    color = colors.onSurface,
                    fontFamily = MaterialTheme.typography.headlineMedium.fontFamily,
                )
                BasicTextField(
                    value = state.input,
                    onValueChange = actions.onInput,
                    textStyle = style,
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f).padding(end = 4.dp).semantics { contentDescription = "Text to translate from ${state.from.englishName}" },
                    decorationBox = { inner ->
                        Box {
                            if (state.input.isEmpty()) {
                                Text("Translate anything", style = style.copy(fontSize = 32.sp, color = colors.onSurfaceVariant.copy(alpha = 0.85f)))
                            }
                            inner()
                        }
                    },
                )
                if (state.hasInput) {
                    IconButton(onClick = actions.onClear) { Icon(Icons.Default.Close, "Clear") }
                }
            }
            if (state.hasInput) Spacer(Modifier.size(12.dp)) else Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (state.hasInput) {
                    IconButton(onClick = { actions.onSpeak(state.input, state.from) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, "Listen in ${state.from.englishName}", tint = colors.onSurfaceVariant)
                    }
                    Text(
                        state.from.englishName,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (!state.hasInput && canPaste) {
                    Surface(
                        onClick = actions.onPaste,
                        shape = CircleShape,
                        color = colors.surfaceContainerLowest,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paste", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                FilledIconButton(
                    onClick = actions.onMic,
                    modifier = Modifier.size(if (state.hasInput) 48.dp else 64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                ) {
                    Icon(Icons.Default.Mic, "Speak in ${state.from.englishName}", Modifier.size(if (state.hasInput) 24.dp else 30.dp))
                }
            }
        }
    }
}

@Composable
private fun ResultCard(state: TextState, actions: TextActions) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(36.dp))
            .background(colors.primaryContainer)
            .padding(start = 24.dp, end = 12.dp, top = 18.dp, bottom = 8.dp)
            .animateContentSize(),
    ) {
        Text(state.to.englishName, style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer.copy(alpha = 0.75f))
        Spacer(Modifier.size(6.dp))
        val text = state.translated
        when {
            state.error != null -> {
                Text(state.error, style = MaterialTheme.typography.bodyLarge, color = colors.error)
                TextButton(onClick = actions.onRetry) { Text("Try again") }
            }
            state.downloading != null -> Busy("Getting ${state.downloading.englishName} for offline translation (about 30 MB, once)…")
            text == null -> Busy("Translating…")
            else -> {
                Text(
                    text,
                    style = TextStyle(fontSize = sizeFor(text), lineHeight = sizeFor(text) * 1.25f, fontFamily = MaterialTheme.typography.headlineMedium.fontFamily),
                    color = colors.onPrimaryContainer,
                    modifier = Modifier.padding(end = 12.dp),
                )
                ResultActions(state, actions)
            }
        }
    }
}

@Composable
private fun ColumnScope.Busy(text: String) {
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun ResultActions(state: TextState, actions: TextActions) {
    val tint = MaterialTheme.colorScheme.onPrimaryContainer
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { state.translated?.let { actions.onSpeak(it, state.to) } }) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, "Listen in ${state.to.englishName}", tint = tint)
        }
        IconButton(onClick = actions.onCopy) { Icon(Icons.Default.ContentCopy, "Copy translation", tint = tint) }
        IconButton(onClick = actions.onShare) { Icon(Icons.Default.Share, "Share translation", tint = tint) }
        IconButton(onClick = actions.onShow) { Icon(Icons.Default.Fullscreen, "Show full screen", tint = tint) }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = actions.onSave, enabled = !state.saved) {
            Icon(
                if (state.saved) Icons.Default.Star else Icons.Default.StarBorder,
                if (state.saved) "Saved as a phrase card" else "Save as a phrase card",
                tint = tint,
            )
        }
    }
    Row(Modifier.padding(start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Lock, null, Modifier.size(12.dp), tint = tint.copy(alpha = 0.6f))
        Spacer(Modifier.width(6.dp))
        Text("Translated on your phone", style = MaterialTheme.typography.labelSmall, color = tint.copy(alpha = 0.7f))
    }
}

@Composable
private fun RecentList(recent: List<RecentTranslation>, actions: TextActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.History, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text("Recent", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = actions.onClearRecent) { Text("Clear") }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(recent, key = { "${it.from.code}|${it.to.code}|${it.source}" }) { r -> RecentRow(r, actions) }
        }
    }
}

@Composable
private fun RecentRow(r: RecentTranslation, actions: TextActions) {
    Surface(
        onClick = { actions.onRecent(r) },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.source, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(r.translated, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${r.from.englishName} → ${r.to.englishName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { actions.onRemoveRecent(r) }) {
                Icon(Icons.Default.Close, "Remove from recent", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The translation big enough to show someone across a counter. */
@Composable
fun FullScreenTranslation(text: String, language: Language, onSpeak: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().clickable(onClickLabel = "Close", onClick = onDismiss).padding(28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(language.nativeName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onSpeak) { Icon(Icons.AutoMirrored.Filled.VolumeUp, "Listen") }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text,
                        style = TextStyle(fontSize = if (text.length < 60) 48.sp else 34.sp, lineHeight = if (text.length < 60) 58.sp else 42.sp),
                    )
                }
            }
        }
    }
}
