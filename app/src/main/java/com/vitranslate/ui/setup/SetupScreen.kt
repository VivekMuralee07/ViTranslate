package com.vitranslate.ui.setup

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.tts.Speaker
import com.vitranslate.ui.containerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(onReady: () -> Unit, onSettings: () -> Unit) {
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Set up offline translation") },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Everything runs on this phone. Download these packs once, preferably on Wi-Fi; " +
                    "after that, conversations work with no network and no audio leaves the phone.",
                style = MaterialTheme.typography.bodyMedium,
            )

            Text("Speech", style = MaterialTheme.typography.titleMedium)
            state.speechPacks.forEach { PackRow(it) }
            Text("Translation", style = MaterialTheme.typography.titleMedium)
            state.translationPacks.forEach { PackRow(it) }

            val anyMissing = (state.speechPacks + state.translationPacks)
                .any { it.status == PackStatus.Missing || it.status is PackStatus.Failed }
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else vm.downloadAll()
                },
                enabled = anyMissing,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (anyMissing) "Download packs" else "Downloading…") }

            Spacer(Modifier.size(8.dp))
            Text("Voices", style = MaterialTheme.typography.titleMedium)
            Text(
                "Translations are spoken with the phone's own voices. Captions work without them.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.voices.forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusIcon(v.status == Speaker.VoiceStatus.READY, v.status == null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${v.language.englishName} voice")
                        Text(
                            when (v.status) {
                                null -> "Checking…"
                                Speaker.VoiceStatus.READY -> "Installed"
                                Speaker.VoiceStatus.NEEDS_DOWNLOAD -> "Voice data needs downloading"
                                Speaker.VoiceStatus.UNSUPPORTED -> "Not offered by this phone's speech engine"
                                Speaker.VoiceStatus.ENGINE_UNAVAILABLE -> "No text-to-speech engine found"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (v.status == Speaker.VoiceStatus.NEEDS_DOWNLOAD || v.status == Speaker.VoiceStatus.UNSUPPORTED) {
                        OutlinedButton(onClick = {
                            runCatching { installVoices.launch(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
                        }) { Text("Get voice") }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackRow(item: PackItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusIcon(item.status == PackStatus.Installed, item.status is PackStatus.Downloading, item.status is PackStatus.Failed)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title)
            val detail = when (val s = item.status) {
                is PackStatus.Failed -> "Failed: ${s.reason}"
                PackStatus.Installed -> "Installed"
                else -> item.detail
            }
            Text(detail, style = MaterialTheme.typography.bodySmall)
            (item.status as? PackStatus.Downloading)?.let { d ->
                if (d.fraction > 0f) {
                    LinearProgressIndicator(progress = { d.fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun StatusIcon(done: Boolean, busy: Boolean, failed: Boolean = false) {
    when {
        done -> Icon(Icons.Default.CheckCircle, "Ready", tint = MaterialTheme.colorScheme.tertiary)
        busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        failed -> Icon(Icons.Default.ErrorOutline, "Failed", tint = MaterialTheme.colorScheme.error)
        else -> Icon(Icons.Default.CheckCircle, "Missing", tint = MaterialTheme.colorScheme.outlineVariant)
    }
}
