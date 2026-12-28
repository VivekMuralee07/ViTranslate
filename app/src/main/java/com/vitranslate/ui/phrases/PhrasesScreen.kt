package com.vitranslate.ui.phrases

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.core.PhrasePack
import com.vitranslate.core.Side
import com.vitranslate.ui.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import com.vitranslate.data.PhraseEntity
import com.vitranslate.ui.components.Pill
import com.vitranslate.ui.containerViewModel
import com.vitranslate.ui.theme.AppText
import com.vitranslate.ui.theme.LocalSpeakers

@Composable
fun PhrasesScreen(onBack: () -> Unit) {
    val vm = containerViewModel { PhrasesViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    PhrasesContent(
        state = state,
        saved = saved,
        onBack = onBack,
        onInput = vm::onInput,
        onTranslate = vm::translateInput,
        onSwitchWriter = vm::switchWriter,
        onUsePhrase = vm::usePhrase,
        onDelete = vm::delete,
        onPlay = vm::play,
        onSave = vm::saveResult,
        onClear = vm::clearResult,
        onOpenPack = vm::openPack,
        onUsePack = vm::usePackPhrase,
    )
}

/**
 * The plan's text fallback: when speaking is not practical, type a sentence or pick a
 * saved phrase card, then play the translation or show it large to the other person.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PhrasesContent(
    state: PhrasesState,
    saved: List<PhraseEntity>,
    onBack: () -> Unit,
    onInput: (String) -> Unit,
    onTranslate: () -> Unit,
    onSwitchWriter: () -> Unit,
    onUsePhrase: (String, Long?) -> Unit,
    onDelete: (PhraseEntity) -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit,
    initiallyShowing: Boolean = false,
    onOpenPack: (PhrasePack?) -> Unit = {},
    onUsePack: (String) -> Unit = {},
) {
    var showing by remember { mutableStateOf(initiallyShowing) }
    val speakers = LocalSpeakers.current
    val writer = speakers.of(state.writer)
    val reader = speakers.of(state.pair.otherSide(state.writer))
    val starters = state.source.starterPhrases.filter { s -> saved.none { it.text == s } }

    com.vitranslate.ui.theme.Backdrop {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text("Phrases") },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                )
            },
        ) { padding ->
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            // A phrase picked further down brings its card into view.
            androidx.compose.runtime.LaunchedEffect(state.result) { if (state.result != null) list.animateScrollToItem(3) }
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                state = list,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(
                            (if (state.writer == Side.NEAR) "Me · " else "Them · ") + state.source.nativeName,
                            dot = writer.accent,
                        )
                        IconButton(onClick = onSwitchWriter) { Icon(Icons.Default.SwapHoriz, "Switch who is writing") }
                        Pill(state.target.nativeName, dot = reader.accent)
                    }
                }
                item {
                    OutlinedTextField(
                        value = state.input,
                        onValueChange = onInput,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Type in ${state.source.englishName}") },
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onTranslate() }),
                        shape = MaterialTheme.shapes.medium,
                    )
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(onClick = onTranslate, enabled = state.input.isNotBlank() && !state.busy) {
                            Text("Translate")
                        }
                        if (state.busy) {
                            Spacer(Modifier.width(12.dp))
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                        state.error?.let {
                            Spacer(Modifier.width(12.dp))
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                state.result?.let { r ->
                    item {
                        Surface(shape = MaterialTheme.shapes.large, color = reader.bubble, contentColor = reader.onBubble) {
                            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                Text(r.translatedText, style = AppText.translation)
                                Spacer(Modifier.height(6.dp))
                                Text(r.sourceText, style = MaterialTheme.typography.bodyMedium, color = reader.onBubble.copy(alpha = 0.7f))
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = onPlay) {
                                        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Play")
                                    }
                                    TextButton(onClick = { showing = true }) {
                                        Icon(Icons.Default.Fullscreen, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Show")
                                    }
                                    TextButton(onClick = onSave, enabled = !r.saved) {
                                        Icon(if (r.saved) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (r.saved) "Saved" else "Save card")
                                    }
                                }
                            }
                        }
                    }
                }
                item { SectionLabel("Travel packs") }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PhrasePack.entries.toList(), key = { it.name }) { pack ->
                            PackChip(pack, selected = pack == state.pack, onClick = { onOpenPack(pack) })
                        }
                    }
                }
                state.pack?.let { pack ->
                    item(key = "packhint") {
                        Text(
                            "Tap a phrase to play it or show it to them in ${state.packTarget.englishName}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    state.packError?.let { e -> item(key = "packerror") { Text(e, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
                    items(pack.phrases, key = { "p:${pack.name}:$it" }) { phrase ->
                        PackPhrase(phrase, state.packTranslations[phrase], onClick = { onUsePack(phrase) })
                    }
                }
                if (saved.isNotEmpty()) {
                    item { SectionLabel("Your phrase cards") }
                    items(saved, key = { it.id }) { p ->
                        PhraseCard(p.text, onClick = { onUsePhrase(p.text, p.id) }, onDelete = { onDelete(p) })
                    }
                }
                if (starters.isNotEmpty()) {
                    item { SectionLabel("Suggestions") }
                    items(starters, key = { "s:$it" }) { text ->
                        PhraseCard(text, onClick = { onUsePhrase(text, null) }, onDelete = null)
                    }
                }
            }
        }

        val r = state.result
        if (showing && r != null) {
            BackHandler { showing = false }
            FullBrightness()
            // Full screen for the other person; turned to face them when the phone lies between you.
            Surface(
                Modifier.fillMaxSize().clickable { showing = false },
                color = reader.bubble,
                contentColor = reader.onBubble,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .rotate(if (state.writer == Side.NEAR) 180f else 0f)
                        .padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        r.translatedText,
                        fontSize = 48.sp,
                        lineHeight = 56.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        style = AppText.translation,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(28.dp))
                    Text(
                        "You wrote",
                        style = MaterialTheme.typography.labelMedium,
                        color = reader.onBubble.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(r.sourceText, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = reader.onBubble.copy(alpha = 0.75f))
                }
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), contentAlignment = Alignment.BottomCenter) {
                    TextButton(onClick = { showing = false }, colors = ButtonDefaults.textButtonColors(contentColor = reader.onBubble)) {
                        Icon(Icons.Default.Close, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp).semantics { heading() },
    )
}

private fun packIcon(pack: PhrasePack) = when (pack) {
    PhrasePack.TAXI -> Icons.Default.LocalTaxi
    PhrasePack.RESTAURANT -> Icons.Default.Restaurant
    PhrasePack.HOTEL -> Icons.Default.Hotel
    PhrasePack.PHARMACY -> Icons.Default.LocalPharmacy
    PhrasePack.SHOPPING -> Icons.Default.ShoppingBag
    PhrasePack.EMERGENCY -> Icons.Default.Emergency
}

@Composable
private fun PackChip(pack: PhrasePack, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.CircleShape
    val accent = com.vitranslate.ui.theme.LocalGlass.current.accent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .then(if (selected) Modifier.clip(shape).background(accent) else Modifier.glass(shape, elevated = false).clip(shape))
            .semantics { this.selected = selected }
            .clickable(onClickLabel = if (selected) "Close ${pack.label}" else "Open ${pack.label}", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            packIcon(pack), null, Modifier.size(18.dp),
            tint = if (pack == PhrasePack.EMERGENCY && !selected) MaterialTheme.colorScheme.error else fg,
        )
        Spacer(Modifier.width(6.dp))
        Text(pack.label, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** A pack phrase: the English, and under it the translation once it is ready. */
@Composable
private fun PackPhrase(phrase: String, translated: String?, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .fillMaxWidth()
            .glass(shape, elevated = false)
            .clip(shape)
            .clickable(enabled = translated != null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(phrase, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(2.dp))
        Text(
            translated ?: "Translating…",
            style = MaterialTheme.typography.titleMedium,
            color = if (translated != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PhraseCard(text: String, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth().glass(MaterialTheme.shapes.medium, elevated = false).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Close, "Delete card", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Turns the screen up to full brightness while shown, so the card reads in sunlight; restores it after. */
@Composable
private fun FullBrightness() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val before = window?.attributes?.screenBrightness
        window?.attributes = window?.attributes?.apply { screenBrightness = 1f }
        onDispose {
            if (window != null && before != null) window.attributes = window.attributes.apply { screenBrightness = before }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
