package com.vitranslate.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import com.vitranslate.camera.Money
import java.util.Locale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitranslate.BuildConfig
import com.vitranslate.core.DeviceProfile
import com.vitranslate.core.DeviceTier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
        device = c.device,
        kokoroPack = { KokoroPack(c) },
        relayCheck = { RelayCheck(c, s) },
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
    device: DeviceProfile = DeviceProfile(DeviceTier.MID, 8.0, 8),
    kokoroPack: @Composable () -> Unit = {},
    relayCheck: @Composable () -> Unit = {},
    initialTab: SettingsTab = SettingsTab.CONVERSATION,
) {
    val s = settings
    var tab by rememberSaveable { mutableIntStateOf(initialTab.ordinal) }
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
      Column(Modifier.fillMaxSize().padding(padding)) {
        PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            SettingsTab.entries.forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t.label, maxLines = 1) })
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (SettingsTab.entries[tab]) {
                SettingsTab.CONVERSATION -> {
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
                    ToggleRow(
                        "Hands-free",
                        "Listen all the time and tell who is speaking from their language. " +
                            "Uses a Whisper model for language detection (100 MB if you don't have one).",
                        s.handsFree,
                    ) { on -> onChange { it.copy(handsFree = on) } }
                    ToggleRow("Show latency", "Under your own lines, to check speed on this phone", s.showLatency) { on ->
                        onChange { it.copy(showLatency = on) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Caption size", style = MaterialTheme.typography.bodyLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        CAPTION_SIZES.forEachIndexed { i, (label, scale) ->
                            SegmentedButton(
                                selected = s.captionScale == scale,
                                onClick = { onChange { it.copy(captionScale = scale) } },
                                shape = SegmentedButtonDefaults.itemShape(i, CAPTION_SIZES.size),
                                label = { Text(label, maxLines = 1) },
                            )
                        }
                    }
                }
                SectionCard("Camera", Icons.Default.PhotoCamera) {
                    CurrencyRow(s) { code -> onChange { it.copy(homeCurrency = code) } }
                    ToggleRow("Translate as soon as text is steady", "Takes the picture by itself, like pressing the translate button", s.cameraAutoHold) { on ->
                        onChange { it.copy(cameraAutoHold = on) }
                    }
                    ToggleRow(
                        "Better translations online",
                        if (s.relayConfigured) "Each picture's text goes to your relay and is translated together, so names and timetable words come out right" else "Needs online mode (Online tab)",
                        s.cameraOnlineText && s.relayConfigured,
                    ) { on -> onChange { it.copy(cameraOnlineText = on) } }
                }
                }
                SettingsTab.SPEECH -> {
                SectionCard(
                    "Speech recognition",
                    Icons.Default.RecordVoiceOver,
                    subtitle = "Defaults suit this phone (${device.summary}). " +
                        "Compare models on your own voice; missing ones download when you leave.",
                ) {
                    listOf(s.pair.near, s.pair.far).distinct().forEachIndexed { i, lang ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(lang.englishName, style = MaterialTheme.typography.titleSmall)
                        val chosen = ModelCatalog.recogniserFor(lang, s.pair, s.asrModel, device.tier)
                        ModelCatalog.recognisersFor(lang).forEach { spec ->
                            ModelRow(spec, spec.id == chosen.id, isInstalled(spec)) {
                                onChange { it.copy(asrModel = it.asrModel + (lang to spec.id)) }
                            }
                        }
                    }
                }
                SectionCard(
                    "Voices",
                    Icons.AutoMirrored.Filled.VolumeUp,
                    subtitle = "Hindi and Mandarin use the phone's own voices.",
                ) {
                    ToggleRow(
                        "Natural English voice",
                        if (device.tier.canRunKokoro) {
                            "Kokoro, on the phone. ${ModelCatalog.kokoroEnglish.approxDownloadMb} MB download; " +
                                "English may start a moment later."
                        } else {
                            "Kokoro is too slow for this phone, so the phone's own voice is used."
                        },
                        s.naturalEnglishVoice && device.tier.canRunKokoro,
                        enabled = device.tier.canRunKokoro,
                    ) { on -> onChange { it.copy(naturalEnglishVoice = on) } }
                    if (s.naturalEnglishVoice && device.tier.canRunKokoro) kokoroPack()
                }
                }
                SettingsTab.ONLINE -> {
                SectionCard(
                    "Online mode",
                    Icons.Default.Cloud,
                    subtitle = "Better translation through your own relay to Gemini Live Translate. " +
                        "Off by default; switch it on per conversation with the cloud button.",
                ) {
                    OutlinedTextField(
                        value = s.relayUrl,
                        onValueChange = { v -> onChange { it.copy(relayUrl = v) } },
                        label = { Text("Relay address") },
                        placeholder = { Text("wss://vitranslate-relay.onrender.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.relayToken,
                        onValueChange = { v -> onChange { it.copy(relayToken = v) } },
                        label = { Text("Relay token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    relayCheck()
                    ToggleRow(
                        "Mixed Hindi and English",
                        "Hindi turns go to Sarvam, which keeps English words as spoken. Needs a Sarvam key on the relay.",
                        s.codeMixHindi,
                    ) { on -> onChange { it.copy(codeMixHindi = on) } }
                }
                }
                SettingsTab.ABOUT -> {
                    SectionCard("Privacy", Icons.Default.Lock) {
                        Text(
                            "Offline, audio never leaves the phone and only the text transcript is kept, here. " +
                                "Online mode is chosen per conversation, always shown by a banner, and goes only to your relay. " +
                                "No analytics.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                SectionCard("App updates", Icons.Default.Info) { updates() }

                Text(
                    "ViTranslate ${BuildConfig.VERSION_NAME} · speech by sherpa-onnx · translation by Google ML Kit" +
                        " · online by Gemini and Sarvam",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
      }
    }
}

/** Settings are split into a few short pages instead of one long scroll. */
enum class SettingsTab(val label: String) { CONVERSATION("Chat"), SPEECH("Speech"), ONLINE("Online"), ABOUT("About") }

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

/** The currency prices on signs and menus are converted into. */
@Composable
private fun CurrencyRow(s: Settings, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val phone = Money.home(LocalConfiguration.current.locales[0] ?: Locale.ENGLISH, s.pair.near)
    val current = Money.of(s.homeCurrency)
    Box {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { open = true }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Convert prices to", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Prices the camera reads are also shown in this currency",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                (current ?: phone).let { "${it.code} ${it.symbol.trim()}" },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Phone's currency (${phone.code})") },
                leadingIcon = { if (current == null) Icon(Icons.Default.Check, null) else Spacer(Modifier.size(24.dp)) },
                onClick = { open = false; onPick("") },
            )
            Money.entries.forEach { m ->
                DropdownMenuItem(
                    text = { Text("${m.englishName} (${m.code})") },
                    leadingIcon = { if (current == m) Icon(Icons.Default.Check, null) else Spacer(Modifier.size(24.dp)) },
                    onClick = { open = false; onPick(m.code) },
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    detail: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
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

private val CAPTION_SIZES = listOf("Small" to 0.85f, "Normal" to 1f, "Large" to 1.2f, "Huge" to 1.45f)
