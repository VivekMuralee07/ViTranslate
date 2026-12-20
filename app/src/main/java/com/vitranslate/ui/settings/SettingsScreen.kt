package com.vitranslate.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.models.ModelCatalog
import com.vitranslate.ui.appContainer
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onDone: () -> Unit) {
    val c = appContainer()
    val s by c.settings.settings.collectAsStateWithLifecycle()
    // Leaving settings always goes back through setup, so new choices are downloaded and loaded.
    BackHandler(onBack = onDone)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Done") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Languages", style = MaterialTheme.typography.titleMedium)
            LanguageChooser("Me (bottom)", s.pair.near) { lang ->
                c.settings.update { it.copy(pair = LanguagePair(lang, if (lang == it.pair.far) it.pair.near else it.pair.far)) }
            }
            LanguageChooser("Them (top)", s.pair.far) { lang ->
                c.settings.update { it.copy(pair = LanguagePair(if (lang == it.pair.near) it.pair.far else it.pair.near, lang)) }
            }
            OutlinedButton(onClick = { c.settings.update { it.copy(pair = it.pair.swapped()) } }) {
                Icon(Icons.Default.SwapVert, null)
                Text("  Swap sides")
            }
            HorizontalDivider()

            Text("Turn taking", style = MaterialTheme.typography.titleMedium)
            Text("End a turn after ${s.endSilenceMs} ms of silence")
            Slider(
                value = s.endSilenceMs.toFloat(),
                onValueChange = { v -> c.settings.update { it.copy(endSilenceMs = (v / 100).roundToInt() * 100) } },
                valueRange = 300f..1500f,
                steps = 11,
            )
            Text("Cut long speech at ${s.maxTurnSeconds} s")
            Slider(
                value = s.maxTurnSeconds.toFloat(),
                onValueChange = { v -> c.settings.update { it.copy(maxTurnSeconds = v.roundToInt()) } },
                valueRange = 5f..30f,
                steps = 24,
            )
            ToggleRow("Speak translations aloud", s.speakTranslations) { on ->
                c.settings.update { it.copy(speakTranslations = on) }
            }
            ToggleRow("Show latency under my captions", s.showLatency) { on ->
                c.settings.update { it.copy(showLatency = on) }
            }
            HorizontalDivider()

            Text("Speech recognition models", style = MaterialTheme.typography.titleMedium)
            Text(
                "Compare models on your own voice; missing ones are downloaded when you leave this screen.",
                style = MaterialTheme.typography.bodySmall,
            )
            listOf(s.pair.near, s.pair.far).distinct().forEach { lang ->
                Text(lang.englishName, style = MaterialTheme.typography.titleSmall)
                val chosen = ModelCatalog.recogniserFor(lang, s.asrModel)
                ModelCatalog.recognisersFor(lang).forEach { spec ->
                    val installed = c.modelStore.isInstalled(spec)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = spec.id == chosen.id, role = Role.RadioButton) {
                                c.settings.update { it.copy(asrModel = it.asrModel + (lang to spec.id)) }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = spec.id == chosen.id, onClick = null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(spec.displayName)
                            Text(
                                "${spec.approxDownloadMb} MB · ${if (installed) "downloaded" else "not downloaded"}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
            HorizontalDivider()
            UpdateSection(c)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageChooser(label: String, selected: Language, onSelect: (Language) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Language.entries.forEach { lang ->
                FilterChip(
                    selected = lang == selected,
                    onClick = { onSelect(lang) },
                    label = { Text("${lang.englishName} · ${lang.nativeName}") },
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
