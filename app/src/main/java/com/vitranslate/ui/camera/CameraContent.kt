package com.vitranslate.ui.camera

import android.content.ClipData
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitranslate.camera.CameraText
import com.vitranslate.core.Language
import com.vitranslate.ui.components.LanguageMenu
import com.vitranslate.ui.theme.LocalSpeakers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Everything the camera page can be asked to do, so the page itself can be drawn without a camera. */
class CameraActions(
    val onBack: () -> Unit = {},
    val onAuto: () -> Unit = {},
    val onFrom: (Language) -> Unit = {},
    val onTo: (Language) -> Unit = {},
    val onSwap: () -> Unit = {},
    val onTorch: () -> Unit = {},
    val onFreeze: () -> Unit = {},
    val onSelect: (Long?) -> Unit = {},
    val onSpeak: (OverlayItem) -> Unit = {},
    val onExplain: (OverlayItem) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
    val onGallery: () -> Unit = {},
    val onDocument: (Boolean) -> Unit = {},
    val onReadAll: () -> Unit = {},
    val onStopReading: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onOnline: () -> Unit = {},
    val onZoom: (Float) -> Unit = {},
    val onShareText: (String) -> Unit = {},
)

/** A picture kept in history, shown instead of the camera: its date, and a way to delete it. */
data class SavedScanUi(val title: String, val onDelete: () -> Unit)

/** The zoom the camera is at, and the steps offered. */
data class ZoomUi(val ratio: Float, val steps: List<Float>)

/**
 * The camera page without the camera: [camera] fills the background (or [still], a held frame
 * or a photo, drawn whole), and each translation sits over the text it came from.
 */
@Composable
fun CameraTranslateContent(
    state: CameraState,
    still: ImageBitmap?,
    actions: CameraActions,
    zoom: ZoomUi? = null,
    focus: Offset? = null,
    saved: SavedScanUi? = null,
    camera: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        camera()
        if (still != null) {
            Image(still, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        OverlayLayer(state.items, state.selectedId, animate = !state.frozen, onSelect = { actions.onSelect(it) })
        if (focus != null && !state.frozen) FocusRing(focus)

        if (com.vitranslate.ui.components.isLandscape() && saved == null) {
            // On its side: the buttons in a column on the right, the rest over the picture.
            Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TopBar(state, actions)
                    if (state.onlineUsed || state.items.any { it.online && it.visible }) {
                        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                            Note("Translated online by Gemini", Icons.Default.Cloud)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val selected = state.selected
                    if (selected != null) {
                        SelectedCard(selected, state, actions)
                    } else {
                        StatusLine(state, actions)
                        if (zoom != null && !state.frozen && zoom.steps.size > 1) ZoomRow(zoom, actions.onZoom)
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (state.selected == null) SideBar(state, actions)
            }
            if (state.document) DocumentPanel(state, actions)
            return@Box
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (saved != null) SavedTopBar(saved, actions) else TopBar(state, actions)
            if (state.onlineUsed || state.items.any { it.online && it.visible }) {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    Note("Translated online by Gemini", Icons.Default.Cloud)
                }
            }
            Spacer(Modifier.weight(1f))
            val selected = state.selected
            if (selected != null) {
                SelectedCard(selected, state, actions)
            } else {
                StatusLine(state, actions)
                if (zoom != null && !state.frozen && zoom.steps.size > 1) ZoomRow(zoom, actions.onZoom)
                Spacer(Modifier.height(12.dp))
                if (saved == null) BottomBar(state, actions) else SavedBottomBar(state, actions)
            }
        }
        if (state.document) DocumentPanel(state, actions)
    }
}

// ---- Overlay -------------------------------------------------------------------------------

/** The translations, each drawn over its text in the sign's own colours and turned with it. */
@Composable
fun OverlayLayer(items: List<OverlayItem>, selectedId: Long?, animate: Boolean, onSelect: (Long) -> Unit) {
    // Boxes first, then price tags, so a tag is never hidden under the next line of a menu.
    items.forEach { item ->
        if (item.visible) androidx.compose.runtime.key(item.id) { TranslatedText(item, item.id == selectedId, animate, prices = false) { onSelect(item.id) } }
    }
    items.forEach { item ->
        if (item.visible && item.prices.isNotEmpty()) androidx.compose.runtime.key("p", item.id) { TranslatedText(item, false, animate, prices = true) {} }
    }
}

@Composable
private fun TranslatedText(item: OverlayItem, selected: Boolean, animate: Boolean, prices: Boolean, onClick: () -> Unit) {
    val density = LocalDensity.current
    val spec = if (animate) tween<Float>(140, easing = LinearEasing) else snap()
    val p = item.placement
    val cx by animateFloatAsState(p.cx, spec, label = "cx")
    val cy by animateFloatAsState(p.cy, spec, label = "cy")
    val w by animateFloatAsState(p.width, spec, label = "w")
    val h by animateFloatAsState(p.height, spec, label = "h")
    val angle by animateFloatAsState(p.angle, spec, label = "angle")
    // A little larger than the letters, so none of the original shows round the edges.
    val pad = with(density) { 4.dp.toPx() }
    val colors = item.colors
    val bg = colors?.let { Color(it.background) } ?: Color.White
    val fg = colors?.let { Color(it.text) } ?: Color(0xFF14161C)
    val label = item.translated.orEmpty()
    // The largest size at which the translation fits its framed box without breaking a word in the
    // middle. Text never gets smaller than a readable size: a translation that needs more room gets
    // a box that grows round the original's centre, wider first, then a line taller.
    val measurer = rememberTextMeasurer()
    val padH = with(density) { LABEL_PAD_H.toPx() }
    val padV = with(density) { LABEL_PAD_V.toPx() }
    // Spare room in the measurement so the last line is never clipped by rounding or font padding.
    val slack = with(density) { 2.dp.toPx() }
    val fitted = remember(label, w, h) {
        val baseW = w + 2 * pad
        val baseH = h + 2 * pad
        if (label.isEmpty()) return@remember Triple(baseW, baseH, MIN_LABEL_SP)
        fun measure(sp: Float, width: Float) = measurer.measure(
            label,
            TextStyle(fontWeight = FontWeight.SemiBold, fontSize = sp.sp, lineHeight = 1.15.em),
            constraints = Constraints(maxWidth = (width - 2 * padH).roundToInt().coerceAtLeast(1)),
        )
        fun fits(sp: Float, width: Float, height: Float): Boolean {
            val r = measure(sp, width)
            return r.size.height + slack <= height - 2 * padV && !r.didOverflowWidth && !breaksWord(label, r)
        }
        fun largest(width: Float, height: Float): Float? {
            if (!fits(MIN_LABEL_SP, width, height)) return null
            var lo = MIN_LABEL_SP
            var hi = 40f
            repeat(8) {
                val mid = (lo + hi) / 2
                if (fits(mid, width, height)) lo = mid else hi = mid
            }
            return lo
        }
        largest(baseW, baseH)?.let { return@remember Triple(baseW, baseH, it) }
        // Too small to read in the box as it is: wider (up to 1.35×), and if that's not enough, taller.
        for (grow in floatArrayOf(1.15f, 1.35f)) {
            largest(baseW * grow, baseH)?.let { return@remember Triple(baseW * grow, baseH, it) }
        }
        // Still too long: wide enough for its longest word, so no word is split, and as tall as needed.
        val longestWord = label.split(' ').filter { it.isNotEmpty() }.maxOfOrNull { word ->
            measurer.measure(word, TextStyle(fontWeight = FontWeight.SemiBold, fontSize = MIN_LABEL_SP.sp)).size.width.toFloat()
        } ?: 0f
        val wider = maxOf(baseW * 1.35f, longestWord + 2 * padH + slack)
        val r = measure(MIN_LABEL_SP, wider)
        Triple(wider, maxOf(baseH, r.size.height + slack + 2 * padV), MIN_LABEL_SP)
    }
    val (boxW, boxH, fontSp) = fitted

    Box(
        Modifier
            // Centred on the original text, so a box that had to grow covers its own cell evenly.
            .offset { IntOffset((cx - boxW / 2).coerceAtLeast(0f).roundToInt(), (cy - boxH / 2).roundToInt()) }
            .size(with(density) { boxW.toDp() }, with(density) { boxH.toDp() })
            .graphicsLayer { rotationZ = angle }
            .then(if (prices) Modifier else Modifier.semantics { contentDescription = label + item.prices.joinToString(prefix = if (item.prices.isEmpty()) "" else ". ", separator = ". ") })
            .then(if (prices) Modifier else Modifier.clickable(onClickLabel = "Open this translation", onClick = onClick)),
    ) {
        if (!item.untouched && !prices) {
            val shape = RoundedCornerShape(3.dp)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(bg, shape)
                    // A thin frame in the text's colour marks where each translation starts and ends.
                    .border(if (selected) 2.dp else 0.75.dp, if (selected) Color(0xFFFFC928) else fg.copy(alpha = 0.35f), shape)
                    .padding(horizontal = LABEL_PAD_H, vertical = LABEL_PAD_V),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    label,
                    style = TextStyle(color = fg, fontWeight = FontWeight.SemiBold, fontSize = fontSp.sp, lineHeight = 1.15.em),
                    overflow = TextOverflow.Clip,
                )
            }
        }
        if (prices) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF1B5E20),
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = 16.dp).wrapContentSize(unbounded = true),
            ) {
                Text(
                    item.prices.joinToString("  ") { "≈ " + it.substringAfter("≈ ") },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** True when a line of [r] ends inside a word ("Jington / g"); Chinese and Japanese may break anywhere. */
private fun breaksWord(text: String, r: androidx.compose.ui.text.TextLayoutResult): Boolean =
    (0 until r.lineCount - 1).any { i ->
        val end = r.getLineEnd(i)
        end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit() &&
            Character.UnicodeScript.of(text[end].code) !in setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)
    }

/** The smallest translation text drawn, still readable on a phone; below this a box grows instead. */
private const val MIN_LABEL_SP = 7f

/** Room between a translation's frame and its text. */
private val LABEL_PAD_H = 3.dp
private val LABEL_PAD_V = 1.5.dp

private val Double.em get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

@Composable
private fun FocusRing(at: Offset) {
    val density = LocalDensity.current
    val r = with(density) { 32.dp.toPx() }
    Box(
        Modifier
            .offset { IntOffset((at.x - r).roundToInt(), (at.y - r).roundToInt()) }
            .size(64.dp)
            .border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape)
    )
}

// ---- Bars ----------------------------------------------------------------------------------

@Composable
private fun TopBar(state: CameraState, actions: CameraActions) {
    val speakers = LocalSpeakers.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = actions.onBack)
        Spacer(Modifier.weight(1f))
        FromMenu(state, speakers.far.accent, actions)
        IconButton(onClick = actions.onSwap) { Icon(Icons.Default.SwapHoriz, "Swap languages", tint = Color.White) }
        LanguageMenu(
            selected = state.to,
            other = state.from,
            accent = speakers.near.accent,
            enabled = true,
            onSelect = actions.onTo,
            otherNote = "swaps",
            container = Color.Black.copy(alpha = 0.6f),
            contentColor = Color.White,
        )
        Spacer(Modifier.weight(1f))
        RoundIcon(
            if (state.torch) Icons.Default.FlashOn else Icons.Default.FlashOff,
            if (state.torch) "Turn the light off" else "Turn the light on",
            enabled = !state.photo,
            onClick = actions.onTorch,
        )
    }
}

/** The language read: detect automatically, or one language. Arabic and Thai only online. */
@Composable
private fun FromMenu(state: CameraState, accent: Color, actions: CameraActions, initiallyOpen: Boolean = false) {
    var open by remember { mutableStateOf(initiallyOpen) }
    Box {
        Row(
            Modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClickLabel = "Change the language read") { open = true }
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.auto) {
                Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto", style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
            } else {
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(8.dp))
                Text(state.from.nativeName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
            }
            Icon(Icons.Default.ArrowDropDown, null, tint = Color.White)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Detect automatically", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Reads ${CameraTranslateViewModel.scriptName(CameraText.scriptFor(state.from) ?: com.vitranslate.camera.OcrScript.LATIN)} and English letters",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingIcon = { Icon(if (state.auto) Icons.Default.Check else Icons.Default.AutoAwesome, null) },
                onClick = { open = false; actions.onAuto() },
            )
            HorizontalDivider()
            Language.entries.forEach { lang ->
                val readable = CameraText.scriptFor(lang) != null
                val enabled = readable || state.onlineAvailable
                DropdownMenuItem(
                    enabled = enabled,
                    text = {
                        Column {
                            Text(lang.nativeName, style = MaterialTheme.typography.bodyLarge)
                            val note = when {
                                !readable && state.onlineAvailable -> "${lang.englishName} · read online"
                                !readable -> "${lang.englishName} · needs online mode"
                                lang == state.to -> "${lang.englishName} · swaps"
                                else -> lang.englishName
                            }
                            if (lang.nativeName != lang.englishName || note != lang.englishName) {
                                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    leadingIcon = { if (!state.auto && lang == state.from) Icon(Icons.Default.Check, null) else Spacer(Modifier.size(24.dp)) },
                    onClick = { open = false; actions.onFrom(lang) },
                )
            }
        }
    }
}

@Composable
private fun ZoomRow(zoom: ZoomUi, onZoom: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.55f)) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                zoom.steps.forEach { step ->
                    val on = kotlin.math.abs(zoom.ratio - step) < 0.15f ||
                        (step == zoom.steps.last { it <= zoom.ratio + 0.15f } && zoom.steps.none { kotlin.math.abs(zoom.ratio - it) < 0.15f })
                    val text = if (on && kotlin.math.abs(zoom.ratio - step) >= 0.15f) "%.1f×".format(zoom.ratio) else "${step.toInt()}×"
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (on) Color.White else Color.Transparent)
                            .clickable(onClickLabel = "Zoom to ${step.toInt()} times") { onZoom(step) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(text, color = if (on) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(state: CameraState, actions: CameraActions) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) { CameraButtons(state, actions) }
}

/** The same buttons as [BottomBar], in a column down the right side for landscape. */
@Composable
private fun SideBar(state: CameraState, actions: CameraActions) {
    Column(
        Modifier.fillMaxHeight().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { CameraButtons(state, actions) }
}

@Composable
private fun CameraButtons(state: CameraState, actions: CameraActions) {
    val anyText = state.items.any { it.visible }
    run {
        RoundIcon(Icons.Default.PhotoLibrary, "Translate a photo from the gallery", onClick = actions.onGallery)
        RoundIcon(Icons.AutoMirrored.Filled.ViewList, "Show all the text as a list", enabled = anyText) { actions.onDocument(true) }
        FilledIconButton(
            onClick = actions.onFreeze,
            modifier = Modifier.size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black),
        ) {
            Icon(
                if (state.frozen) Icons.Default.Replay else Icons.Default.Translate,
                when {
                    state.photo -> "Back to the camera"
                    state.frozen -> "Look again"
                    else -> "Translate what's in view"
                },
                Modifier.size(32.dp),
            )
        }
        RoundIcon(Icons.Default.BookmarkAdd, "Save to history", enabled = anyText, onClick = actions.onSave)
        if (state.onlineAvailable) {
            RoundIcon(
                Icons.Default.Cloud,
                if (state.frozen) "Translate this picture online" else "Hold still and translate online",
                enabled = !state.onlineBusy,
                highlighted = state.onlineUsed,
                onClick = actions.onOnline,
            )
        }
    }
}

@Composable
private fun SavedTopBar(saved: SavedScanUi, actions: CameraActions) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = actions.onBack)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), contentColor = Color.White) {
                Text(saved.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        RoundIcon(Icons.Default.Delete, "Delete this picture", onClick = saved.onDelete)
    }
}

@Composable
private fun SavedBottomBar(state: CameraState, actions: CameraActions) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        FilledTonalButton(onClick = { actions.onDocument(true) }, enabled = state.items.any { it.visible }) {
            Icon(Icons.AutoMirrored.Filled.ViewList, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("All text")
        }
    }
}

@Composable
private fun StatusLine(state: CameraState, actions: CameraActions) {
    val text = state.message ?: when {
        state.photo && state.items.isEmpty() -> null
        state.translating -> "Translating…"
        state.contextBusy -> "Improving the translation online…"
        state.held && state.items.any { it.visible } -> "Tap a translation for more, or ↻ to look again."
        state.frozen && state.items.any { it.visible } -> "Tap a translation to read it larger, play it or explain it."
        !state.frozen && state.seeing -> "Text in view. Tap translate when you're ready."
        state.items.isEmpty() && !state.frozen -> if (state.auto) "Point at a sign, menu or label, then tap translate." else "Point at text in ${state.from.englishName}, then tap translate."
        else -> null
    } ?: return
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.62f), contentColor = Color.White) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.busy || state.translating || state.contextBusy) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false).padding(vertical = 4.dp))
                when {
                    state.message?.startsWith("Couldn't download") == true ->
                        TextButton(onClick = actions.onRetry) { Text("Try again", color = Color.White) }
                    state.message != null && !state.busy ->
                        IconButton(onClick = actions.onDismissMessage, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, "Dismiss", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    else -> Spacer(Modifier.width(8.dp))
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, icon: ImageVector) {
    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), contentColor = Color.White) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun RoundIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (highlighted) Color(0xFF2E6BE6) else Color.Black.copy(alpha = 0.55f),
            contentColor = Color.White,
            disabledContainerColor = Color.Black.copy(alpha = 0.35f),
            disabledContentColor = Color.White.copy(alpha = 0.35f),
        ),
    ) { Icon(icon, description) }
}

// ---- A closer look ------------------------------------------------------------------------

@Composable
private fun SelectedCard(item: OverlayItem, state: CameraState, actions: CameraActions) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(12.dp).heightIn(max = 460.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    item.original,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                val source = item.source
                if (source != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(source.englishName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (item.untouched) {
                Text("Already in ${state.to.englishName}", style = MaterialTheme.typography.titleMedium)
            } else {
                Text(item.translated ?: "Translating…", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
            if (item.prices.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                item.prices.forEach { Text(it, style = MaterialTheme.typography.titleMedium, color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold) }
                Text(state.ratesNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val explanation = state.explanation?.takeIf { it.itemId == item.id }
            if (explanation != null) {
                Spacer(Modifier.height(12.dp))
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp).padding(top = 2.dp))
                        Spacer(Modifier.width(10.dp))
                        when {
                            explanation.text != null -> Text(explanation.text, style = MaterialTheme.typography.bodyMedium)
                            explanation.error != null -> Text(explanation.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            else -> Text("Asking Gemini…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { actions.onSpeak(item) }, enabled = item.translated != null, contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play")
                }
                IconButton(
                    onClick = {
                        val text = item.translated ?: return@IconButton
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Translation", text))) }
                    },
                    enabled = item.translated != null,
                ) { Icon(Icons.Default.ContentCopy, "Copy the translation") }
                if (state.onlineAvailable) {
                    OutlinedButton(
                        onClick = { actions.onExplain(item) },
                        enabled = explanation == null || explanation.error != null,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) {
                        Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Explain")
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { actions.onSelect(null) }) { Text("Close") }
            }
        }
    }
}

// ---- All the text ---------------------------------------------------------------------------

/** Every translation as a list, in reading order: for long notices, forms and menus. */
@Composable
private fun DocumentPanel(state: CameraState, actions: CameraActions) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val items = state.readingOrder
    val allText = items.joinToString("\n\n") { i ->
        buildString {
            append(i.original)
            if (!i.untouched) append('\n').append(i.translated)
            i.prices.forEach { append('\n').append(it) }
        }
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { actions.onStopReading(); actions.onDocument(false) }) { Icon(Icons.Default.Close, "Close the list") }
                Column(Modifier.weight(1f)) {
                    Text("All text", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${items.size} ${if (items.size == 1) "piece" else "pieces"} · into ${state.to.englishName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Translation", allText))) } }) {
                    Icon(Icons.Default.ContentCopy, "Copy all")
                }
                IconButton(onClick = { actions.onShareText(allText) }) { Icon(Icons.Default.Share, "Share") }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { i ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (i.online) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(i.original, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            if (i.untouched) {
                                Text("Already in ${state.to.englishName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text(i.translated.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            i.prices.forEach {
                                Text(it, style = MaterialTheme.typography.labelLarge, color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (items.any { it.prices.isNotEmpty() }) {
                    item {
                        Text(state.ratesNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                FilledTonalButton(onClick = if (state.reading) actions.onStopReading else actions.onReadAll, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(if (state.reading) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.reading) "Stop reading" else "Read all aloud in ${state.to.englishName}", textAlign = TextAlign.Center)
                }
            }
        }
    }
}
