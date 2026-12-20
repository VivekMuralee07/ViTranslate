package com.vitranslate.ui.conversation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.core.Language
import com.vitranslate.core.Side
import com.vitranslate.pipeline.EngineState
import com.vitranslate.pipeline.Line
import com.vitranslate.pipeline.Phase
import com.vitranslate.ui.containerViewModel
import com.vitranslate.update.UpdateState

/**
 * Face-to-face split screen. The phone lies flat between two people: the bottom half
 * faces the owner, the top half is turned 180° to face the other person, and each
 * half shows the whole conversation in its reader's language.
 */
@Composable
fun ConversationScreen(onHistory: () -> Unit, onSettings: () -> Unit) {
    val vm = containerViewModel { ConversationViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
    val talk: (Side) -> Unit = { side ->
        if (micGranted) vm.onTalk(side) else {
            pendingSide = side
            askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Half(
                viewer = Side.FAR,
                language = vm.pair.far,
                state = state,
                facingOther = true,
                showLatency = false,
                onTalk = talk,
                onReplay = { vm.replay(it, Side.FAR) },
                modifier = Modifier.weight(1f).rotate(180f),
            )
            val update by vm.updates.collectAsStateWithLifecycle()
            MiddleBar(state, updateReady = update.needsAttention(), onHistory, onSettings)
            Half(
                viewer = Side.NEAR,
                language = vm.pair.near,
                state = state,
                facingOther = false,
                showLatency = vm.showLatency,
                onTalk = talk,
                onReplay = { vm.replay(it, Side.NEAR) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MiddleBar(state: EngineState, updateReady: Boolean, onHistory: () -> Unit, onSettings: () -> Unit) {
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onHistory) { Icon(Icons.Default.History, "History") }
        Text(
            text = state.message ?: when (state.phase) {
                Phase.LOADING -> "Loading models…"
                Phase.READY -> "Offline · ready"
                Phase.LISTENING -> "Listening"
                Phase.RECOGNISING -> "Recognising"
                Phase.TRANSLATING -> "Translating"
                Phase.SPEAKING -> "Speaking"
                Phase.FAILED -> "Error"
            },
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
            maxLines = 2,
        )
        if (updateReady) {
            IconButton(onClick = onSettings) {
                Icon(Icons.Default.SystemUpdate, "Update available", tint = MaterialTheme.colorScheme.primary)
            }
        }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
    }
    HorizontalDivider()
}

@Composable
private fun Half(
    viewer: Side,
    language: Language,
    state: EngineState,
    facingOther: Boolean,
    showLatency: Boolean,
    onTalk: (Side) -> Unit,
    onReplay: (Line) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val itemCount = state.lines.size + if (state.activeSide != null) 1 else 0
    LaunchedEffect(itemCount, state.partial.length) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (facingOther) {
            // The other person is recorded by a phone they don't own; tell them, in their language.
            Text(
                language.translatingNotice,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
                    .padding(6.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.lines, key = { it.id }) { line ->
                Bubble(line, viewer, showLatency, onReplay)
            }
            if (state.activeSide != null) {
                item(key = "live") {
                    val mine = state.activeSide == viewer
                    LiveBubble(text = if (mine) state.partial else "…", mine = mine, language = language)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TalkButton(viewer, language, state, onTalk)
    }
}

@Composable
private fun Bubble(line: Line, viewer: Side, showLatency: Boolean, onReplay: (Line) -> Unit) {
    val mine = line.side == viewer
    // Your own words stay in your language; the other person's arrive translated.
    val text = if (mine) line.sourceText else line.translatedText
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mine) ReplayButton { onReplay(line) }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (mine) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text,
                    style = if (mine) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
                )
                if (line.cutAtMaxLength) {
                    Text("(cut at maximum length)", style = MaterialTheme.typography.labelSmall)
                }
                if (showLatency && mine && line.latency != null) {
                    val l = line.latency
                    Text(
                        "text ${l.recognitionMs} ms · translated ${l.captionMs} ms" +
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

@Composable
private fun ReplayButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LiveBubble(text: String, mine: Boolean, language: Language) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Text(
            text.ifBlank { language.listening },
            style = MaterialTheme.typography.bodyLarge,
            // Partial captions are greyed until the turn is final.
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            modifier = Modifier.widthIn(max = 320.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun TalkButton(side: Side, language: Language, state: EngineState, onTalk: (Side) -> Unit) {
    val listeningHere = state.phase == Phase.LISTENING && state.activeSide == side
    val enabled = when (state.phase) {
        Phase.READY, Phase.SPEAKING -> true
        Phase.LISTENING -> listeningHere
        else -> false
    }
    val busy = state.phase == Phase.RECOGNISING || state.phase == Phase.TRANSLATING
    val color by animateColorAsState(
        if (listeningHere) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        label = "talk",
    )
    Button(
        onClick = { onTalk(side) },
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = color),
        modifier = Modifier.fillMaxWidth().height(64.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (listeningHere) Icons.Default.Stop else Icons.Default.Mic, null)
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (listeningHere) language.listening else "${language.tapToSpeak} · ${language.nativeName}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

private fun UpdateState.needsAttention() =
    this is UpdateState.Available || this is UpdateState.NeedsPermission || this is UpdateState.AwaitingConfirmation
