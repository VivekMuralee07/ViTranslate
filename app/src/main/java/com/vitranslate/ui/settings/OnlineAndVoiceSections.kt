package com.vitranslate.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.vitranslate.AppContainer
import com.vitranslate.core.Settings
import com.vitranslate.models.ModelCatalog
import com.vitranslate.models.ModelDownloadWorker
import kotlinx.coroutines.launch

/** Download state of the Kokoro voice pack, with a button to fetch it. */
@Composable
fun KokoroPack(c: AppContainer) {
    val spec = ModelCatalog.kokoroEnglish
    val info by remember { ModelDownloadWorker.observe(c.app, spec) }.collectAsState(initial = null)
    val installed = c.modelStore.isInstalled(spec)
    when {
        installed -> Text(
            "Voice downloaded",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
        info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED -> {
            val p = info?.progress?.getFloat(ModelDownloadWorker.KEY_PROGRESS, 0f) ?: 0f
            Text("Downloading voice…", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress = { p.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = { ModelDownloadWorker.enqueue(c.app, spec) }) {
                Text("Download voice (${spec.approxDownloadMb} MB)")
            }
            if (info?.state == WorkInfo.State.FAILED) {
                Text("Last try failed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** "Test connection": asks the relay's health check which services it offers. */
@Composable
fun RelayCheck(c: AppContainer, s: Settings) {
    var result by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(s.relayUrl, s.relayToken) { result = null }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            enabled = s.relayConfigured && !checking,
            onClick = {
                checking = true
                scope.launch {
                    result = c.relay.check(s.relayUrl, s.relayToken)
                    checking = false
                }
            },
        ) { Text(if (checking) "Testing…" else "Test connection") }
        result?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)) }
    }
}
