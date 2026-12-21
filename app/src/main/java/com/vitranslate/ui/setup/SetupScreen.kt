package com.vitranslate.ui.setup

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.tts.Speaker
import com.vitranslate.ui.components.SectionCard
import com.vitranslate.ui.containerViewModel
import com.vitranslate.ui.components.LanguageMenu
import com.vitranslate.ui.theme.LocalSpeakers

@Composable
fun SetupScreen(onReady: () -> Unit, onSettings: () -> Unit, onLanguage: (Side, Language) -> Unit) {
    val context = LocalContext.current
    val vm = containerViewModel { SetupViewModel(context.applicationContext as Application, it) }
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.ready) { if (state.ready) onReady() }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.downloadAll()
    }
    val installVoices = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshVoices()
    }

    SetupContent(
        state = state,
        onDownload = {
            if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else vm.downloadAll()
        },
        onGetVoice = {
            runCatching { installVoices.launch(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
        },
        onSettings = onSettings,
        onLanguage = onLanguage,
    )
}

@Composable
fun SetupContent(
    state: SetupState,
    onDownload: () -> Unit,
    onGetVoice: () -> Unit,
    onSettings: () -> Unit,
    onLanguage: (Side, Language) -> Unit = { _, _ -> },
) {
    val packs = state.speechPacks + state.translationPacks
    val anyMissing = packs.any { it.status == PackStatus.Missing || it.status is PackStatus.Failed }
    val downloading = packs.any { it.status is PackStatus.Downloading }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                }
                Hero(state, onLanguage)
                SectionCard(
                    title = "Offline packs",
                    icon = Icons.Default.CloudDownload,
                    subtitle = "Downloaded once. After that, no network is needed and no audio leaves the phone.",
                ) {
                    packs.forEach { PackRow(it) }
                }
                SectionCard(
                    title = "Voices",
                    icon = Icons.Default.RecordVoiceOver,
                    subtitle = "Translations are spoken with the phone's own voices. Captions work without them.",
                ) {
                    state.voices.forEach { VoiceRow(it, onGetVoice) }
                }
                Spacer(Modifier.height(8.dp))
            }

            Surface(color = MaterialTheme.colorScheme.background, shadowElevation = 8.dp) {
                Button(
                    onClick = onDownload,
                    enabled = anyMissing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .height(56.dp),
                ) {
                    Text(
                        when {
                            anyMissing -> "Download ${state.missingMb} MB"
                            downloading -> "Downloading…"
                            else -> "Ready"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun Hero(state: SetupState, onLanguage: (Side, Language) -> Unit) {
    val speakers = LocalSpeakers.current
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(speakers.near.accent, speakers.far.accent))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Translate, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
            }
        }
        Text("Talk across languages,\neven offline", style = MaterialTheme.typography.headlineMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LanguageBadge(state.pair, Side.NEAR, speakers.near.accent, onLanguage)
            Text("⇄", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LanguageBadge(state.pair, Side.FAR, speakers.far.accent, onLanguage)
        }
        Text(
            "Tap a language to change it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LanguageBadge(
    pair: LanguagePair,
    side: Side,
    color: androidx.compose.ui.graphics.Color,
    onLanguage: (Side, Language) -> Unit,
) {
    LanguageMenu(
        selected = pair.languageOf(side),
        other = pair.languageOf(pair.otherSide(side)),
        accent = color,
        enabled = true,
        onSelect = { onLanguage(side, it) },
        container = color.copy(alpha = 0.14f),
        textStyle = MaterialTheme.typography.titleSmall,
        verticalPadding = 8.dp,
    )
}

@Composable
private fun PackRow(item: PackItem) {
    val icon: ImageVector = when (item.kind) {
        PackKind.VOICE_DETECTION -> Icons.Default.GraphicEq
        PackKind.SPEECH -> Icons.Default.RecordVoiceOver
        PackKind.TRANSLATION -> Icons.Default.Translate
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            val detail = when (val s = item.status) {
                is PackStatus.Failed -> "Failed: ${s.reason}"
                else -> "${item.detail} · ${item.sizeMb} MB"
            }
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.status is PackStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            (item.status as? PackStatus.Downloading)?.let { d ->
                Spacer(Modifier.height(6.dp))
                if (d.fraction > 0f) {
                    LinearProgressIndicator(progress = { d.fraction }, modifier = Modifier.fillMaxWidth().clip(CircleShape))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        StatusMark(item.status)
    }
}

@Composable
private fun StatusMark(status: PackStatus) {
    when (status) {
        PackStatus.Installed -> Icon(Icons.Default.CheckCircle, "Ready", tint = MaterialTheme.colorScheme.tertiary)
        is PackStatus.Downloading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        is PackStatus.Failed -> Icon(Icons.Default.ErrorOutline, "Failed", tint = MaterialTheme.colorScheme.error)
        PackStatus.Missing -> Box(
            Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        )
    }
}

@Composable
private fun VoiceRow(v: VoiceItem, onGetVoice: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("${v.language.englishName} voice", style = MaterialTheme.typography.bodyLarge)
            Text(
                when (v.status) {
                    null -> "Checking…"
                    Speaker.VoiceStatus.READY -> "Installed"
                    Speaker.VoiceStatus.NEEDS_DOWNLOAD -> "Voice data needs downloading"
                    Speaker.VoiceStatus.UNSUPPORTED -> "Not offered by this phone's speech engine"
                    Speaker.VoiceStatus.ENGINE_UNAVAILABLE -> "No text-to-speech engine found"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (v.status) {
            Speaker.VoiceStatus.READY -> Icon(Icons.Default.CheckCircle, "Ready", tint = MaterialTheme.colorScheme.tertiary)
            Speaker.VoiceStatus.NEEDS_DOWNLOAD, Speaker.VoiceStatus.UNSUPPORTED ->
                FilledTonalButton(onClick = onGetVoice) { Text("Get voice") }
            null -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else -> TextButton(onClick = onGetVoice) { Text("Fix") }
        }
    }
}
