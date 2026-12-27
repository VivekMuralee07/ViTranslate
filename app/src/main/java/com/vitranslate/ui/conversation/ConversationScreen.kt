package com.vitranslate.ui.conversation

import android.Manifest
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.vitranslate.ui.theme.SpeakerColors
import kotlinx.coroutines.delay
import android.content.ClipData
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.HearingDisabled
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.launch
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import com.vitranslate.ui.components.loopingFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.pipeline.EngineState
import com.vitranslate.pipeline.Line
import com.vitranslate.pipeline.Phase
import com.vitranslate.ui.components.LanguageMenu
import com.vitranslate.ui.components.MicButton
import com.vitranslate.ui.components.StatusChip
import com.vitranslate.ui.containerViewModel
import com.vitranslate.ui.theme.AppText
import com.vitranslate.ui.theme.LocalSpeakers
import com.vitranslate.update.UpdateState

@Composable
fun ConversationScreen(
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onPhrases: () -> Unit,
    onCamera: () -> Unit,
    onLanguage: (Side, Language) -> Unit,
    /** The settings now need a pack that isn't on the phone; setup downloads it. */
    onNeedPacks: () -> Unit,
) {
    val vm = containerViewModel { ConversationViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val update by vm.updates.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    // The phone lies on a table between two people; it must not go dark mid-conversation.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingSide by remember { mutableStateOf<Side?>(null) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (granted) pendingSide?.let(vm::onTalk)
        pendingSide = null
    }

    ConversationContent(
        pair = vm.pair,
        state = state,
        showLatency = vm.showLatency,
        captionScale = vm.captionScale,
        updateWaiting = update.needsAttention(),
        onTalk = { side ->
            if (micGranted) vm.onTalk(side) else {
                pendingSide = side
                askMic.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onReplay = vm::replay,
        onHistory = onHistory,
        onSettings = onSettings,
        onToggleOnline = vm::toggleOnline,
        onToggleHandsFree = { if (!vm.toggleHandsFree()) onNeedPacks() },
        onPhrases = onPhrases,
        onCamera = onCamera,
        onLanguage = onLanguage,
    )
}

/**
 * Face-to-face split screen. The phone lies flat between two people: the bottom half
 * faces the owner, the top half is turned 180° to face the other person, and each half
 * shows the whole conversation in its reader's language.
 */
@Composable
fun ConversationContent(
    pair: LanguagePair,
    state: EngineState,
    showLatency: Boolean,
    updateWaiting: Boolean,
    onTalk: (Side) -> Unit,
    onReplay: (Line, Side) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onToggleOnline: () -> Unit = {},
    onToggleHandsFree: () -> Unit = {},
    captionScale: Float = 1f,
    onPhrases: () -> Unit = {},
    onCamera: () -> Unit = {},
    onLanguage: (Side, Language) -> Unit = { _, _ -> },
    /** For screenshots: opens this side's language menu. */
    menuOpenFor: Side? = null,
) {
    val idle = state.isIdle
    val haptics = LocalHapticFeedback.current
    // A small tick when a new line arrives, so a glance isn't needed.
    var seenLines by remember { mutableStateOf(state.lines.size) }
    LaunchedEffect(state.lines.size) {
        if (state.lines.size > seenLines) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        seenLines = state.lines.size
    }
    // When the phone finishes speaking a translation, the listener's mic gives a short ring: your turn.
    var cue by remember { mutableStateOf(TurnCue(Side.NEAR, 0)) }
    var lastPhase by remember { mutableStateOf(state.phase) }
    LaunchedEffect(state.phase) {
        val last = state.lines.lastOrNull()
        if (lastPhase == Phase.SPEAKING && state.phase == Phase.READY && last != null) {
            cue = TurnCue(if (last.side == Side.NEAR) Side.FAR else Side.NEAR, cue.count + 1)
        }
        lastPhase = state.phase
    }
    @Composable
    fun half(viewer: Side, modifier: Modifier) = Half(
        viewer = viewer,
        pair = pair,
        state = state,
        showLatency = showLatency && viewer == Side.NEAR,
        captionScale = captionScale,
        onTalk = onTalk,
        onReplay = { onReplay(it, viewer) },
        languageEnabled = idle,
        onLanguage = { onLanguage(viewer, it) },
        menuInitiallyOpen = menuOpenFor == viewer,
        cue = if (cue.side == viewer) cue.count else 0,
        modifier = modifier,
    )
    if (com.vitranslate.ui.components.isLandscape()) {
        // On its side: the toolbar across the top, the two halves side by side. The other person's
        // half stays turned to face them across the table.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                ControlBar(state, updateWaiting, onHistory, onSettings, onToggleOnline, onToggleHandsFree, onPhrases, onCamera)
                state.message?.let { MessageLine(it) }
                Row(Modifier.weight(1f)) {
                    half(Side.FAR, Modifier.weight(1f).fillMaxHeight().rotate(180f))
                    half(Side.NEAR, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        return
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Half(
                viewer = Side.FAR,
                pair = pair,
                state = state,
                showLatency = false,
                captionScale = captionScale,
                onTalk = onTalk,
                onReplay = { onReplay(it, Side.FAR) },
                languageEnabled = idle,
                onLanguage = { onLanguage(Side.FAR, it) },
                menuInitiallyOpen = menuOpenFor == Side.FAR,
                cue = if (cue.side == Side.FAR) cue.count else 0,
                modifier = Modifier.weight(1f).rotate(180f),
            )
            ControlBar(state, updateWaiting, onHistory, onSettings, onToggleOnline, onToggleHandsFree, onPhrases, onCamera)
            state.message?.let { MessageLine(it) }
            Half(
                viewer = Side.NEAR,
                pair = pair,
                state = state,
                showLatency = showLatency,
                captionScale = captionScale,
                onTalk = onTalk,
                onReplay = { onReplay(it, Side.NEAR) },
                languageEnabled = idle,
                onLanguage = { onLanguage(Side.NEAR, it) },
                menuInitiallyOpen = menuOpenFor == Side.NEAR,
                cue = if (cue.side == Side.NEAR) cue.count else 0,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ControlBar(
    state: EngineState,
    updateWaiting: Boolean,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onToggleOnline: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onPhrases: () -> Unit,
    onCamera: () -> Unit,
) {
    val idle = state.isIdle
    // One rounded toolbar; toggles show their state as a filled circle.
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolButton(Icons.Default.History, "Conversations", onClick = onHistory)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                StatusChip(state.phase, statusText(state))
            }
            ToolButton(Icons.Default.Keyboard, "Type or use a phrase", onClick = onPhrases)
            ToolButton(Icons.Default.PhotoCamera, "Translate text with the camera", enabled = state.isIdle, onClick = onCamera)
            ToolButton(
                if (state.handsFree) Icons.Default.Hearing else Icons.Default.HearingDisabled,
                if (state.handsFree) "Hands-free on; tap to use the talk buttons" else "Hands-free: listen to both people without tapping",
                on = state.handsFree,
                onColor = MaterialTheme.colorScheme.primary,
                enabled = idle,
                onClick = onToggleHandsFree,
            )
            if (state.onlineAvailable) {
                ToolButton(
                    if (state.online) Icons.Default.Cloud else Icons.Default.CloudOff,
                    if (state.online) "Online mode on; tap for offline" else "Offline; tap for online mode",
                    on = state.online,
                    onColor = MaterialTheme.colorScheme.secondary,
                    enabled = idle,
                    onClick = onToggleOnline,
                )
            }
            IconButton(onClick = onSettings) {
                BadgedBox(badge = { if (updateWaiting) Badge() }) {
                    Icon(Icons.Default.Settings, if (updateWaiting) "Settings, update available" else "Settings")
                }
            }
        }
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    description: String,
    on: Boolean = false,
    onColor: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = if (on) IconButtonDefaults.filledIconButtonColors(containerColor = onColor) else IconButtonDefaults.iconButtonColors(),
        modifier = Modifier.semantics { stateDescription = if (on) "On" else "Off" },
    ) {
        Icon(icon, description)
    }
}

/** Notes such as "No speech heard" or a fallback reason, full width so they can be read. */
@Composable
private fun MessageLine(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
    )
}

/** Nothing is in progress: either ready, or hands-free waiting for someone to speak. */
private val EngineState.isIdle: Boolean
    get() = phase == Phase.READY || phase == Phase.FAILED ||
        (handsFree && phase == Phase.LISTENING && activeSide == null && !hearing)

/** Kept to one short word or two: the cloud and ear buttons already show online and hands-free. */
private fun statusText(state: EngineState) = when (state.phase) {
    Phase.LOADING -> "Loading"
    Phase.READY -> "Ready"
    Phase.LISTENING -> when {
        state.activeSide != null -> "Listening"
        state.hearing -> "Hearing…"
        else -> "Hands-free"
    }
    Phase.RECOGNISING -> "Recognising"
    Phase.TRANSLATING -> "Translating"
    Phase.SPEAKING -> "Speaking"
    Phase.FAILED -> "Error"
}

@Composable
private fun Half(
    viewer: Side,
    pair: LanguagePair,
    state: EngineState,
    showLatency: Boolean,
    captionScale: Float,
    onTalk: (Side) -> Unit,
    onReplay: (Line) -> Unit,
    languageEnabled: Boolean,
    onLanguage: (Language) -> Unit,
    menuInitiallyOpen: Boolean,
    cue: Int,
    modifier: Modifier = Modifier,
) {
    val language = pair.languageOf(viewer)
    val speakers = LocalSpeakers.current
    val mine = speakers.of(viewer)
    val listState = rememberLazyListState()
    val live = state.activeSide != null || state.hearing
    // Lines already there when the screen opened appear at once; new ones are revealed word by word.
    val firstNewId = remember { (state.lines.lastOrNull()?.id ?: 0L) + 1 }
    val itemCount = state.lines.size + if (live) 1 else 0
    LaunchedEffect(itemCount, state.partial.length) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxSize().padding(top = 14.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LanguageMenu(
                    selected = language,
                    other = pair.languageOf(pair.otherSide(viewer)),
                    accent = mine.accent,
                    enabled = languageEnabled,
                    initiallyOpen = menuInitiallyOpen,
                    onSelect = onLanguage,
                )
                Spacer(Modifier.weight(1f))
                if (state.online) {
                    // Both people see, in their own language, that speech now leaves the phone.
                    OnlineNote(language)
                } else if (viewer == Side.FAR) {
                    // The other person is recorded by a phone they don't own; tell them, in their language,
                    // until the conversation is under way.
                    AnimatedVisibility(state.lines.isEmpty(), enter = fadeIn(), exit = fadeOut()) {
                        PrivacyNote(language)
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (itemCount == 0) {
                    EmptyHint(language, mine, state.handsFree, Modifier.align(Alignment.Center))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().fadeTopEdge(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.lines, key = { it.id }) { line ->
                            Bubble(line, viewer, showLatency, captionScale, reveal = line.id >= firstNewId, onReplay = onReplay)
                        }
                        if (live) {
                            item(key = "live") {
                                LiveBubble(state, viewer, language, captionScale)
                            }
                        }
                    }
                }
            }

            TalkArea(viewer, language, state, onTalk, cue)
        }
    }
}

@Composable
private fun PrivacyNote(language: Language) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .widthIn(max = 230.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Lock,
            null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            language.translatingNotice,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            maxLines = 2,
        )
    }
}

@Composable
private fun OnlineNote(language: Language) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .widthIn(max = 240.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Cloud,
            null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            language.onlineNotice,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 2,
        )
    }
}

@Composable
private fun EmptyHint(language: Language, colors: SpeakerColors, handsFree: Boolean, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(colors.bubble), contentAlignment = Alignment.Center) {
            Icon(
                if (handsFree) Icons.Default.Hearing else Icons.Default.RecordVoiceOver,
                contentDescription = null,
                tint = colors.onBubble,
                modifier = Modifier.size(30.dp),
            )
        }
        Text(
            if (handsFree) language.listeningAll else language.emptyHint,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Bubble(
    line: Line,
    viewer: Side,
    showLatency: Boolean,
    captionScale: Float,
    reveal: Boolean,
    onReplay: (Line) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val copyScope = rememberCoroutineScope()
    val mine = line.side == viewer
    val colors = LocalSpeakers.current.of(line.side)
    // Your own words stay in your language; the other person's arrive translated, large.
    val text = if (mine) line.sourceText else line.translatedText
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically { it / 3 },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            if (mine) ReplayButton { onReplay(line) }
            Surface(
                shape = RoundedCornerShape(
                    topStart = 22.dp, topEnd = 22.dp,
                    bottomStart = if (mine) 22.dp else 6.dp,
                    bottomEnd = if (mine) 6.dp else 22.dp,
                ),
                color = if (mine) MaterialTheme.colorScheme.surfaceContainer else colors.bubble,
                contentColor = if (mine) MaterialTheme.colorScheme.onSurface else colors.onBubble,
                // Your own lines get a thin edge in your colour, so whose words are whose reads at a glance.
                border = if (mine) BorderStroke(1.5.dp, colors.accent.copy(alpha = 0.45f)) else null,
                modifier = Modifier.widthIn(max = 330.dp).weight(1f, fill = false),
            ) {
                Column(
                    Modifier
                        // Long-press copies the text as this reader sees it.
                        .combinedClickable(onLongClickLabel = "Copy", onClick = {}, onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            copyScope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("ViTranslate", text))) }
                        })
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    RevealText(text, (if (mine) AppText.own else AppText.translation).scaled(captionScale), animate = reveal)
                    if (line.online && !(showLatency && mine)) {
                        Icon(
                            Icons.Default.Cloud,
                            contentDescription = "Translated online",
                            tint = LocalContentColor.current.copy(alpha = 0.55f),
                            modifier = Modifier.padding(top = 4.dp).size(14.dp),
                        )
                    }
                    if (line.cutAtMaxLength) {
                        Text(
                            "Cut at maximum length",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (showLatency && mine && line.latency != null) {
                        val l = line.latency
                        Spacer(Modifier.height(4.dp))
                        Text(
                            (if (line.online) "online · translated ${l.captionMs} ms" else "text ${l.recognitionMs} ms · translated ${l.captionMs} ms") +
                                (l.firstSoundMs?.let { " · voice $it ms" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!mine) ReplayButton { onReplay(line) }
        }
    }
}

@Composable
private fun ReplayButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(
            Icons.AutoMirrored.Filled.VolumeUp,
            "Play this line aloud",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun LiveBubble(state: EngineState, viewer: Side, language: Language, captionScale: Float) {
    val mine = state.activeSide == viewer
    val colors = LocalSpeakers.current.of(state.activeSide ?: viewer)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.bubble.copy(alpha = 0.45f),
            modifier = Modifier.widthIn(max = 330.dp),
        ) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (mine && state.partial.isNotBlank()) {
                    // Partial captions are greyed until the turn is final.
                    Text(
                        state.partial,
                        style = AppText.own.scaled(captionScale),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                } else if (mine) {
                    Text(language.listening, style = AppText.own.scaled(captionScale), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    TypingDots(colors.accent)
                }
            }
        }
    }
}

@Composable
private fun TypingDots(color: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        repeat(3) { i ->
            val a = loopingFloat(
                from = 0.25f,
                to = 1f,
                spec = infiniteRepeatable(tween(500, delayMillis = i * 160), RepeatMode.Reverse),
                still = 1f - i * 0.3f,
                label = "dot$i",
            )
            Box(Modifier.size(9.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun TalkArea(side: Side, language: Language, state: EngineState, onTalk: (Side) -> Unit, cue: Int) {
    // Big while the half is empty; smaller once there are lines to read.
    val buttonSize by animateDpAsState(if (state.lines.isEmpty()) 76.dp else 60.dp, label = "talkSize")
    val colors = LocalSpeakers.current.of(side)
    val listeningHere = state.phase == Phase.LISTENING && state.activeSide == side
    // Hands-free: both halves listen; either talk button still forces a turn for its side.
    val waitingForAnyone = state.handsFree && state.phase == Phase.LISTENING && state.activeSide == null
    val busyHere = (state.phase == Phase.RECOGNISING || state.phase == Phase.TRANSLATING) && state.activeSide == side
    val enabled = when (state.phase) {
        Phase.READY, Phase.SPEAKING -> true
        Phase.LISTENING -> listeningHere || waitingForAnyone
        else -> false
    }
    val label = when {
        listeningHere -> language.listening
        waitingForAnyone -> language.listeningAll
        else -> language.tapToSpeak
    }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MicButton(
            colors = colors,
            listening = listeningHere || waitingForAnyone,
            busy = busyHere,
            enabled = enabled,
            level = if (listeningHere || waitingForAnyone) state.level else 0f,
            contentDescription = label,
            onClick = { onTalk(side) },
            size = buttonSize,
            showStop = listeningHere,
            cue = cue,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (listeningHere || waitingForAnyone) colors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun UpdateState.needsAttention() =
    this is UpdateState.Available || this is UpdateState.NeedsPermission || this is UpdateState.AwaitingConfirmation

/** Softens the top of a scrolled list so clipped bubbles fade out instead of being cut off. */
private fun Modifier.fadeTopEdge(height: androidx.compose.ui.unit.Dp = 28.dp): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black,
                    startY = 0f,
                    endY = height.toPx(),
                ),
                size = androidx.compose.ui.geometry.Size(size.width, height.toPx()),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
        }

/** Caption text at the reader's chosen size. */
private fun TextStyle.scaled(scale: Float): TextStyle =
    if (scale == 1f) this else copy(fontSize = fontSize * scale, lineHeight = lineHeight * scale)

private data class TurnCue(val side: Side, val count: Int)

/**
 * Shows new captions a word at a time (a character at a time for scripts without spaces),
 * quick enough not to slow reading. Screenshots and old lines show the whole text.
 */
@Composable
private fun RevealText(text: String, style: TextStyle, animate: Boolean) {
    val still = LocalInspectionMode.current || !animate
    val spaced = text.contains(' ')
    val units = remember(text) { if (spaced) text.split(' ') else text.map { it.toString() } }
    var shown by remember(text) { mutableIntStateOf(if (still) units.size else 0) }
    LaunchedEffect(text, still) {
        if (still) return@LaunchedEffect
        val step = if (spaced) 45L else 25L
        while (shown < units.size) {
            delay(step)
            shown++
        }
    }
    val visible = units.take(shown).joinToString(if (spaced) " " else "")
    val hidden = units.drop(shown).joinToString(if (spaced) " " else "")
    // The hidden part keeps its space, so the bubble doesn't grow line by line.
    Text(
        buildAnnotatedString {
            append(visible)
            if (hidden.isNotEmpty()) {
                if (spaced && visible.isNotEmpty()) append(' ')
                withStyle(SpanStyle(color = Color.Transparent)) { append(hidden) }
            }
        },
        style = style,
        modifier = Modifier.semantics { contentDescription = text },
    )
}
