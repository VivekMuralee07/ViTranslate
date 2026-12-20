package com.vitranslate.ui.settings

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.AppContainer
import com.vitranslate.BuildConfig
import com.vitranslate.update.UpdateInstaller
import com.vitranslate.update.UpdateManifest
import com.vitranslate.update.UpdateState
import kotlinx.coroutines.launch

@Composable
fun UpdateSection(c: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by c.updates.state.collectAsStateWithLifecycle()
    val settings by c.settings.settings.collectAsStateWithLifecycle()

    val allowInstalls = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (UpdateInstaller.canInstall(context)) scope.launch { c.updates.resumeInstall() }
    }

    UpdateContent(
        state = state,
        enabled = c.updates.enabled,
        autoUpdate = settings.autoUpdate,
        onAutoUpdate = { on ->
            c.settings.update { it.copy(autoUpdate = on) }
            c.updates.schedule()
        },
        onCheck = { scope.launch { c.updates.check() } },
        onInstall = { m -> scope.launch { c.updates.downloadAndInstall(m) } },
        onAllowInstalls = {
            allowInstalls.launch(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            )
        },
    )
}

@Composable
fun UpdateContent(
    state: UpdateState,
    enabled: Boolean,
    autoUpdate: Boolean,
    onAutoUpdate: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onInstall: (UpdateManifest) -> Unit,
    onAllowInstalls: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Installed: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!enabled) {
            Text(
                "This is a development build; it doesn't check for updates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Update automatically", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Downloads on Wi-Fi and installs new versions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = autoUpdate, onCheckedChange = onAutoUpdate)
        }

        val status = when (val s = state) {
            UpdateState.Idle -> null
            UpdateState.Checking -> "Checking…"
            UpdateState.UpToDate -> "You have the latest version."
            is UpdateState.Available -> "Version ${s.manifest.versionName} is available." +
                (if (s.manifest.notes.isNotBlank()) "\n${s.manifest.notes}" else "")
            is UpdateState.Downloading -> "Downloading ${s.manifest.versionName}…"
            is UpdateState.NeedsPermission ->
                "Downloaded ${s.manifest.versionName}. Allow ViTranslate to install apps to finish."
            is UpdateState.Installing -> "Installing ${s.versionName}…"
            is UpdateState.AwaitingConfirmation -> "Confirm the install of ${s.versionName} on the system prompt."
            is UpdateState.Failed -> s.reason
        }
        status?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state is UpdateState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
        (state as? UpdateState.Downloading)?.let { d ->
            if (d.fraction > 0) LinearProgressIndicator(progress = { d.fraction }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val s = state) {
                is UpdateState.Available -> Button(onClick = { onInstall(s.manifest) }) { Text("Download and install") }
                is UpdateState.NeedsPermission -> Button(onClick = onAllowInstalls) { Text("Allow installs") }
                else -> Unit
            }
            val busy = state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing
            OutlinedButton(onClick = onCheck, enabled = !busy) { Text("Check now") }
        }
    }
}
