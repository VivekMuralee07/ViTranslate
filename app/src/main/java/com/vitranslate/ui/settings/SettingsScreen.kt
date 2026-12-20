package com.vitranslate.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.BuildConfig
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Settings
import com.vitranslate.models.ModelCatalog
import com.vitranslate.models.ModelSpec
import com.vitranslate.ui.appContainer
import com.vitranslate.ui.components.SectionCard
import com.vitranslate.ui.theme.LocalSpeakers
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onDone: () -> Unit) {
    val c = appContainer()
    val s by c.settings.settings.collectAsStateWithLifecycle()
    // Leaving settings always goes back through setup, so new choices are downloaded and loaded.
    BackHandler(onBack = onDone)
    SettingsContent(
        settings = s,
        onChange = c.settings::update,
        isInstalled = c.modelStore::isInstalled,
        onDone = onDone,
        updates = { UpdateSection(c) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    isInstalled: (ModelSpec) -> Boolean,
    onDone: () -> Unit,
    updates: @Composable () -> Unit,
) {
    val s = settings
    val speakers = LocalSpeakers.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Done") } },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard("Languages", Icons.Default.Language, subtitle = "You sit at the bottom of the screen; they read the top.") {
                LanguageChooser("Me", s.pair.near, speakers.near.accent) { lang ->
                    onChange { it.copy(pair = LanguagePair(lang, if (lang == it.pair.far) it.pair.near else it.pair.far)) }
                }
                LanguageChooser("Them", s.pair.far, speakers.far.accent) { lang ->
                    onChange { it.copy(pair = LanguagePair(if (lang == it.pair.near) it.pair.far else it.pair.near, lang)) }
                }
                OutlinedButton(onClick = { onChange { it.copy(pair = it.pair.swapped()) } }) {
                    Icon(Icons.Default.SwapVert, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Swap sides")
                }
            }

            SectionCard("Conversation", Icons.Default.Forum) {
                LabeledSlider(
                    label = "End a turn after silence",
                    value = "${s.endSilenceMs} ms",
                    current = s.endSilenceMs.toFloat(),
                    range = 300f..1500f,
                ) { v -> onChange { it.copy(endSilenceMs = (v / 100).roundToInt() * 100) } }
                LabeledSlider(
                    label = "Cut long speech at",
                    value = "${s.maxTurnSeconds} s",
                    current = s.maxTurnSeconds.toFloat(),
                    range = 5f..30f,
                ) { v -> onChange { it.copy(maxTurnSeconds = v.roundToInt()) } }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ToggleRow("Speak translations aloud", null, s.speakTranslations) { on ->
                    onChange { it.copy(speakTranslations = on) }
                }
                ToggleRow("Show latency", "Under your own lines, to check speed on this phone", s.showLatency) { on ->
                    onChange { it.copy(showLatency = on) }
                }
            }

            SectionCard(
                "Speech recognition",
                Icons.Default.RecordVoiceOver,
                subtitle = "Compare models on your own voice. Missing ones download when you leave.",
            ) {
                listOf(s.pair.near, s.pair.far).distinct().forEachIndexed { i, lang ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(lang.englishName, style = MaterialTheme.typography.titleSmall)
                    val chosen = ModelCatalog.recogniserFor(lang, s.asrModel)
                    ModelCatalog.recognisersFor(lang).forEach { spec ->
                        ModelRow(spec, spec.id == chosen.id, isInstalled(spec)) {
                            onChange { it.copy(asrModel = it.asrModel + (lang to spec.id)) }
                        }
                    }
                }
            }

            SectionCard("App updates", Icons.Default.Info) { updates() }

            Text(
                "ViTranslate ${BuildConfig.VERSION_NAME} · speech by sherpa-onnx · translation by Google ML Kit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageChooser(label: String, selected: Language, accent: Color, onSelect: (Language) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = accent)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Language.entries.forEach { lang ->
                FilterChip(
                    selected = lang == selected,
                    onClick = { onSelect(lang) },
                    label = { Text(lang.nativeName) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.16f),
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: String,
    current: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = current,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        )
    }
}

@Composable
private fun ToggleRow(label: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ModelRow(spec: ModelSpec, selected: Boolean, installed: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(spec.displayName, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${spec.approxDownloadMb} MB · ${if (installed) "downloaded" else "not downloaded"}",
                style = MaterialTheme.typography.bodySmall,
                color = if (installed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
