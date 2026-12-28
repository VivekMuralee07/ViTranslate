package com.vitranslate.screenshots

import androidx.compose.ui.graphics.toArgb

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.ui.unit.sp

import androidx.compose.ui.unit.dp

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

import androidx.compose.ui.Alignment

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.offset

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.background

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Settings
import com.vitranslate.core.DeviceProfile
import com.vitranslate.core.DeviceTier
import com.vitranslate.data.PhraseEntity
import com.vitranslate.ui.phrases.PhraseResult
import com.vitranslate.ui.phrases.PhrasesContent
import com.vitranslate.ui.phrases.PhrasesState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.vitranslate.core.Side
import com.vitranslate.data.ConversationEntity
import com.vitranslate.data.ConversationSummary
import com.vitranslate.data.UtteranceEntity
import com.vitranslate.models.ModelCatalog
import com.vitranslate.pipeline.EngineState
import com.vitranslate.pipeline.Line
import com.vitranslate.pipeline.Phase
import com.vitranslate.pipeline.TurnLatency
import com.vitranslate.tts.Speaker
import com.vitranslate.ui.conversation.ConversationContent
import com.vitranslate.ui.history.HistoryContent
import com.vitranslate.ui.history.TranscriptContent
import com.vitranslate.ui.settings.SettingsContent
import com.vitranslate.ui.settings.SettingsTab
import com.vitranslate.ui.settings.UpdateContent
import com.vitranslate.ui.setup.PackItem
import com.vitranslate.ui.setup.PackKind
import com.vitranslate.ui.setup.PackStatus
import com.vitranslate.ui.setup.SetupContent
import com.vitranslate.ui.setup.SetupState
import com.vitranslate.ui.setup.VoiceItem
import com.vitranslate.ui.theme.ViTranslateTheme
import com.vitranslate.update.UpdateManifest
import com.vitranslate.update.UpdateState
import org.junit.Rule
import org.junit.Test
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders each screen with sample data, light and dark, into docs/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h860dp-xxhdpi", application = android.app.Application::class)
class ScreensTest {
    private val dir = System.getProperty("screenshots.dir") ?: "build/screenshots"

    @get:Rule val compose = createComposeRule()

    /**
     * Captures [content] in light and dark. The clock is paused so looping animations
     * (spinners, the breathing mic ring) cannot keep the renderer from settling.
     */
    /** [screen] also captures popups such as drop-down menus. */
    private fun shot(name: String, screen: Boolean = false, palette: com.vitranslate.ui.theme.Palette = com.vitranslate.ui.theme.Palette.LAPIS, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        var dark by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                ViTranslateTheme(darkTheme = dark, palette = palette, content = content)
            }
        }
        for (d in listOf(false, true)) {
            compose.runOnUiThread { dark = d }
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(1_000)
            val file = "$dir/$name-${if (d) "dark" else "light"}.png"
            if (screen) captureScreenRoboImage(file) else compose.onRoot().captureRoboImage(file)
        }
    }

    private val enHi = LanguagePair(Language.ENGLISH, Language.HINDI)

    private val lines = listOf(
        Line(1, Side.NEAR, Language.ENGLISH, Language.HINDI, "Where is the railway station?", "रेलवे स्टेशन कहाँ है?", TurnLatency(310, 140, 820)),
        Line(2, Side.FAR, Language.HINDI, Language.ENGLISH, "सीधे जाइए, फिर बाएँ मुड़िए।", "Go straight, then turn left.", TurnLatency(900, 120)),
        Line(3, Side.NEAR, Language.ENGLISH, Language.HINDI, "How long does it take to walk?", "पैदल कितना समय लगता है?", TurnLatency(280, 130, 760)),
    )

    @Test fun conversation() = shot("conversation") {
        ConversationContent(
            pair = enHi,
            state = EngineState(phase = Phase.LISTENING, activeSide = Side.FAR, lines = lines, level = 0.6f),
            showLatency = true, updateWaiting = false,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Test fun conversationListening() = shot("conversation-listening") {
        ConversationContent(
            pair = enHi,
            state = EngineState(
                phase = Phase.LISTENING, activeSide = Side.NEAR, lines = lines.take(2),
                partial = "Thank you, is there a", level = 0.7f,
            ),
            showLatency = true, updateWaiting = true,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Test fun conversationLanguageMenu() = shot("conversation-language-menu", screen = true) {
        ConversationContent(
            pair = enHi,
            state = EngineState(phase = Phase.READY, lines = lines),
            showLatency = false, updateWaiting = false,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
            menuOpenFor = Side.NEAR,
        )
    }

    @Test fun conversationHandsFree() = shot("conversation-hands-free") {
        ConversationContent(
            pair = enHi,
            state = EngineState(
                phase = Phase.LISTENING, lines = lines, level = 0.5f,
                handsFree = true, handsFreeAvailable = true, hearing = true,
            ),
            showLatency = false, updateWaiting = false, captionScale = 1.2f,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Test fun conversationEmptyMandarin() = shot("conversation-empty-mandarin") {
        ConversationContent(
            pair = LanguagePair(Language.ENGLISH, Language.MANDARIN_TAIWAN),
            state = EngineState(phase = Phase.READY),
            showLatency = false, updateWaiting = false,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Test fun conversationArabic() = shot("conversation-arabic") {
        ConversationContent(
            pair = LanguagePair(Language.SPANISH, Language.ARABIC),
            state = EngineState(
                phase = Phase.READY,
                lines = listOf(
                    Line(1, Side.NEAR, Language.SPANISH, Language.ARABIC, "¿Dónde está la estación de tren?", "أين محطة القطار؟", TurnLatency(420, 150, 900)),
                    Line(2, Side.FAR, Language.ARABIC, Language.SPANISH, "امشِ مباشرة ثم انعطف يسارًا.", "Siga recto y luego gire a la izquierda.", TurnLatency(980, 130)),
                ),
            ),
            showLatency = false, updateWaiting = false,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Test fun setup() = shot("setup") {
        SetupContent(
            state = SetupState(
                pair = LanguagePair(Language.ENGLISH, Language.MANDARIN_TAIWAN),
                speechPacks = listOf(
                    PackItem("vad", "Voice detection", "Silero VAD", 2, PackKind.VOICE_DETECTION, PackStatus.Installed),
                    PackItem("en", "Speech recognition · English", ModelCatalog.zipformerEn.displayName, 72, PackKind.SPEECH, PackStatus.Downloading(0.42f)),
                    PackItem("zh", "Speech recognition · Mandarin (Taiwan)", ModelCatalog.senseVoice.displayName, 230, PackKind.SPEECH, PackStatus.Missing),
                ),
                translationPacks = listOf(
                    PackItem("mlkit-zh", "Translation · Mandarin (Taiwan) ⇄ English", "Google ML Kit, on-device", 30, PackKind.TRANSLATION, PackStatus.Missing),
                ),
                voices = listOf(
                    VoiceItem(Language.ENGLISH, Speaker.VoiceStatus.READY),
                    VoiceItem(Language.MANDARIN_TAIWAN, Speaker.VoiceStatus.NEEDS_DOWNLOAD),
                ),
            ),
            onDownload = {}, onGetVoice = {}, onSettings = {},
        )
    }

    @Test fun history() = shot("history") {
        val now = 1_766_246_400_000L // 2025-12-20 16:00 UTC
        HistoryContent(
            conversations = listOf(
                ConversationSummary(1, now - 3_600_000, "en", "hi", 12, "Where is the railway station?", now - 3_000_000, anyOnline = true),
                ConversationSummary(2, now - 7_200_000, "en", "zh-TW", 6, "Two bubble teas, less sugar please", now - 7_100_000),
                ConversationSummary(3, now - 90_000_000, "en", "hi", 21, "How much is a ticket to Mysuru?", now - 89_100_000),
                ConversationSummary(4, now - 400_000_000, "hi", "en", 4, "नमस्ते, आप कैसे हैं?", now - 399_970_000),
            ),
            onOpen = {}, onBack = {}, now = now,
            scans = listOf(
                com.vitranslate.data.ScanEntity(1, now - 1_800_000, "auto", "en", "/none.jpg", 1, 1, "Beef noodle soup NT$120", "[]"),
                com.vitranslate.data.ScanEntity(2, now - 95_000_000, "auto", "en", "/none.jpg", 1, 1, "No smoking. Violators will be fined", "[]", online = true),
            ),
        )
    }

    @Test fun historySearch() = shot("history-search") {
        val now = 1_766_246_400_000L
        HistoryContent(
            conversations = listOf(
                ConversationSummary(2, now - 7_200_000, "en", "zh-TW", 6, "Two bubble teas, less sugar please", now - 7_100_000),
            ),
            onOpen = {}, onBack = {}, now = now, query = "tea",
        )
    }

    @Test fun historySearchEmpty() = shot("history-search-empty") {
        HistoryContent(conversations = emptyList(), onOpen = {}, onBack = {}, query = "airport")
    }

    @Test fun transcript() = shot("transcript") {
        TranscriptContent(
            conversation = ConversationEntity(1, 1_766_242_800_000L, "en", "zh-TW"),
            lines = listOf(
                UtteranceEntity(1, 1, 0, "NEAR", "en", "zh-TW", "Two bubble teas, less sugar please.", "兩杯珍珠奶茶，少糖。", 300, 120),
                UtteranceEntity(2, 1, 1, "FAR", "zh-TW", "en", "好的，要冰的還是熱的？", "OK, iced or hot?", 400, 110),
                UtteranceEntity(3, 1, 2, "NEAR", "en", "zh-TW", "Iced, thank you.", "冰的，謝謝。", 250, 90),
            ),
            onBack = {}, onPlay = { _, _ -> }, onShare = {}, onDelete = {},
        )
    }

    @Test fun conversationOnline() = shot("conversation-online") {
        ConversationContent(
            pair = enHi,
            state = EngineState(
                phase = Phase.READY, onlineAvailable = true, online = true,
                lines = lines.take(2) + Line(
                    4, Side.NEAR, Language.ENGLISH, Language.HINDI, "Is there a shop near the station that sells SIM cards?",
                    "क्या स्टेशन के पास कोई दुकान है जो सिम कार्ड बेचती है?", TurnLatency(1450, 0, 1620), online = true,
                ),
            ),
            showLatency = true, updateWaiting = true,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    private val phraseState = PhrasesState(
        pair = enHi,
        input = "Where can I buy a SIM card?",
        result = PhraseResult(
            Language.ENGLISH, Language.HINDI, "Where can I buy a SIM card?", "मैं सिम कार्ड कहाँ से खरीद सकता हूँ?", saved = false,
        ),
    )
    private val savedPhrases = listOf(
        PhraseEntity(1, "en", "Please take me to Hotel Ashoka, MG Road.", 0),
        PhraseEntity(2, "en", "I am allergic to peanuts.", 0),
    )

    @Test fun phrases() = shot("phrases") {
        PhrasesContent(
            state = phraseState, saved = savedPhrases,
            onBack = {}, onInput = {}, onTranslate = {}, onSwitchWriter = {}, onUsePhrase = { _, _ -> },
            onDelete = {}, onPlay = {}, onSave = {}, onClear = {},
        )
    }

    @Config(qualifiers = "w400dp-h1400dp-xxhdpi")
    @Test fun phrasesPack() = shot("phrases-pack") {
        val pack = com.vitranslate.core.PhrasePack.RESTAURANT
        val zh = listOf(
            "請給我兩個人的桌子。", "可以給我看菜單嗎？", "你推薦什麼？", "我吃素，請不要肉或魚。", "我對堅果過敏。這個有堅果嗎？",
            "請不要辣。", "可以給我一些水嗎？", "這很好吃，謝謝。", "請給我帳單。", "我可以刷卡嗎？",
        )
        PhrasesContent(
            state = com.vitranslate.ui.phrases.PhrasesState(pair = LanguagePair(Language.ENGLISH, Language.MANDARIN_TAIWAN), pack = pack, packTranslations = pack.phrases.zip(zh).toMap()),
            saved = emptyList(),
            onBack = {}, onInput = {}, onTranslate = {}, onSwitchWriter = {}, onUsePhrase = { _, _ -> },
            onDelete = {}, onPlay = {}, onSave = {}, onClear = {},
        )
    }

    @Test fun phrasesShown() = shot("phrases-shown") {
        PhrasesContent(
            state = phraseState, saved = savedPhrases,
            onBack = {}, onInput = {}, onTranslate = {}, onSwitchWriter = {}, onUsePhrase = { _, _ -> },
            onDelete = {}, onPlay = {}, onSave = {}, onClear = {}, initiallyShowing = true,
        )
    }

    @Config(qualifiers = "w400dp-h1600dp-xxhdpi")
    @Test fun settings() = shot("settings") { SettingsShot(SettingsTab.CONVERSATION) }

    @Config(qualifiers = "w400dp-h1600dp-xxhdpi")
    @Test fun settingsSpeech() = shot("settings-speech") { SettingsShot(SettingsTab.SPEECH) }

    @Config(qualifiers = "w400dp-h1600dp-xxhdpi")
    @Test fun settingsOnline() = shot("settings-online") { SettingsShot(SettingsTab.ONLINE) }

    @Config(qualifiers = "w400dp-h1600dp-xxhdpi")
    @Test fun settingsAbout() = shot("settings-about") { SettingsShot(SettingsTab.ABOUT) }

    @Composable
    private fun SettingsShot(tab: SettingsTab) {
        SettingsContent(
            initialTab = tab,
            settings = Settings(
                pair = enHi,
                relayUrl = "wss://vitranslate-relay.onrender.com",
                relayToken = "0123456789abcdef",
                naturalEnglishVoice = true,
            ),
            device = DeviceProfile(DeviceTier.MID, 6.0, 8),
            relayCheck = { Text("Connected: Gemini, Sarvam", style = MaterialTheme.typography.bodySmall) },
            kokoroPack = { Text("Voice downloaded", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) },
            onChange = {},
            isInstalled = { it.id == ModelCatalog.zipformerEn.id || it.id == ModelCatalog.whisperBase.id },
            onDone = {},
            updates = {
                UpdateContent(
                    state = UpdateState.Available(
                        UpdateManifest(108, "0.2.8", "https://example.com/a.apk", "0".repeat(64), 1, "Taiwan Mandarin and a new look")
                    ),
                    enabled = true, autoUpdate = true,
                    onAutoUpdate = {}, onCheck = {}, onInstall = {}, onAllowInstalls = {},
                )
            },
        )
    }

    /** A street at night with shop signs and a menu board, standing in for the camera picture. */
    private data class Sign(
        val x: Int, val y: Int, val w: Int, val h: Int, val text: String, val bg: Color, val fg: Color, val sp: Int,
        val angle: Float = 0f, val translation: String,
    )

    private val signs = listOf(
        Sign(30, 140, 230, 70, "珍珠奶茶", Color(0xFF1E7A4C), Color.White, 34, translation = "Bubble milk tea"),
        Sign(150, 250, 220, 56, "營業時間 10:00-22:00", Color(0xFFF2C94C), Color(0xFF3A2A00), 17, angle = -6f, translation = "Open 10:00-22:00"),
        Sign(40, 350, 320, 44, "牛肉麵 NT$120", Color(0xFF2B2B2B), Color(0xFFFFE9B0), 22, translation = "Beef noodle soup NT$120"),
        Sign(40, 400, 320, 44, "滷肉飯 NT$35", Color(0xFF2B2B2B), Color(0xFFFFE9B0), 22, translation = "Braised pork rice NT$35"),
        Sign(40, 500, 300, 90, "請勿吸菸 違者罰款", Color(0xFFB3261E), Color.White, 26, translation = "No smoking. Violators will be fined"),
        Sign(230, 640, 120, 50, "EXIT 出口", Color(0xFF1E7A4C), Color.White, 22, translation = "EXIT Exit"),
    )

    private fun cameraItems(density: Float) = signs.mapIndexed { i, sg ->
        com.vitranslate.ui.camera.OverlayItem(
            id = i.toLong(),
            placement = com.vitranslate.camera.Placement(
                (sg.x + sg.w / 2f) * density, (sg.y + sg.h / 2f) * density, (sg.w - 20) * density, (sg.h - 16) * density, sg.angle,
            ),
            original = sg.text,
            source = Language.MANDARIN_TAIWAN,
            translated = sg.translation,
            colors = com.vitranslate.camera.SignColors(sg.bg.toArgb(), sg.fg.toArgb()),
        )
    }

    @Composable
    private fun StreetScene() {
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF2B2F3A), Color(0xFF15171D)))
            )
        ) {
            signs.forEach { sg ->
                Box(
                    Modifier.offset(sg.x.dp, sg.y.dp).size(sg.w.dp, sg.h.dp).graphicsLayer { rotationZ = sg.angle }
                        .background(sg.bg, androidx.compose.foundation.shape.RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(sg.text, color = sg.fg, fontSize = sg.sp.sp) }
            }
        }
    }

    @Composable
    private fun CameraShot(
        frozen: Boolean = false,
        selected: Long? = null,
        message: String? = null,
        busy: Boolean = false,
        document: Boolean = false,
        explanation: com.vitranslate.online.Explanation? = null,
        saved: Boolean = false,
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current.density
        val items = cameraItems(density)
        val state = com.vitranslate.ui.camera.CameraState(
            auto = true,
            from = Language.MANDARIN_TAIWAN, to = Language.ENGLISH,
            items = if (message != null) emptyList() else items, frozen = frozen || saved, photo = saved,
            selectedId = selected, message = message, busy = busy, document = document,
            onlineAvailable = true, onlineUsed = saved,
            explanation = explanation?.let { com.vitranslate.ui.camera.Explanation(selected ?: 0, it) },
        )
        com.vitranslate.ui.camera.CameraTranslateContent(
            state = state,
            still = null,
            actions = com.vitranslate.ui.camera.CameraActions(),
            zoom = com.vitranslate.ui.camera.ZoomUi(1f, listOf(1f, 2f, 5f)),
            saved = if (saved) com.vitranslate.ui.camera.SavedScanUi("Dec 24, 2026, 7:42 PM") {} else null,
            camera = { StreetScene() },
        )
    }

    @Test fun cameraLive() = shot("camera-live") { CameraShot() }

    @Test fun cameraSelected() = shot("camera-selected") {
        CameraShot(
            frozen = true, selected = 2,
            explanation = com.vitranslate.online.Explanation(
                summary = "Taiwanese beef noodle soup: braised beef shank in a rich, slightly spicy soy broth with wheat noodles.",
                kind = "dish",
                ingredients = listOf("beef shank", "wheat noodles", "soy sauce", "star anise", "pickled mustard greens"),
                allergens = listOf("gluten", "soy"),
                contains = listOf("beef"),
                vegetarian = "no", vegan = "no", spice = "mild",
            ),
        )
    }

    @Test fun cameraDocument() = shot("camera-document") { CameraShot(frozen = true, document = true) }

    @Test fun cameraSaved() = shot("camera-saved") { CameraShot(saved = true) }

    @Test fun cameraDownloading() = shot("camera-downloading") {
        CameraShot(message = "Getting the text reader for Chinese…", busy = true)
    }

    // The home: the Text page, like a sheet of paper, with the tabs below.
    private val enZh = Pair(Language.ENGLISH, Language.MANDARIN_TAIWAN)
    private val recents = listOf(
        com.vitranslate.ui.text.RecentTranslation(Language.ENGLISH, Language.MANDARIN_TAIWAN, "Where is the MRT station?", "捷運站在哪裡？"),
        com.vitranslate.ui.text.RecentTranslation(Language.ENGLISH, Language.MANDARIN_TAIWAN, "Two bubble teas, less sugar please", "兩杯珍珠奶茶，少糖"),
        com.vitranslate.ui.text.RecentTranslation(Language.MANDARIN_TAIWAN, Language.ENGLISH, "請問廁所在哪裡？", "Excuse me, where is the restroom?"),
    )

    @Composable
    private fun HomeShot(tab: com.vitranslate.ui.home.HomeTab = com.vitranslate.ui.home.HomeTab.TEXT, text: com.vitranslate.ui.text.TextState) {
        com.vitranslate.ui.home.HomeContent(
            tab = tab, onTab = {}, onPhrases = {}, onSettings = {},
            text = { m -> com.vitranslate.ui.text.TextTranslateContent(text, com.vitranslate.ui.text.TextActions(onConversation = {}, onCamera = {}, onPhrases = {}), m) },
            history = { m ->
                val now = 1_766_246_400_000L
                Box(m) {
                    HistoryContent(
                        conversations = listOf(ConversationSummary(1, now - 3_600_000, "en", "zh-TW", 12, "Where is the MRT station?", now - 3_000_000)),
                        onOpen = {}, onBack = null, now = now,
                    )
                }
            },
        )
    }

    // The home screen in each curated theme, light and dark.
    @Test fun themeMidnight() = shot("theme-midnight", palette = com.vitranslate.ui.theme.Palette.MIDNIGHT) { HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, recent = recents)) }
    @Test fun themeEmerald() = shot("theme-emerald", palette = com.vitranslate.ui.theme.Palette.EMERALD) { HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, recent = recents)) }
    @Test fun themeSunset() = shot("theme-sunset", palette = com.vitranslate.ui.theme.Palette.SUNSET) { HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, recent = recents)) }
    @Test fun themeRose() = shot("theme-rose", palette = com.vitranslate.ui.theme.Palette.ROSE) { HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, recent = recents)) }
    @Test fun themeGraphite() = shot("theme-graphite", palette = com.vitranslate.ui.theme.Palette.GRAPHITE) { HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, recent = recents)) }

    @Test fun settingsTheme() = shot("settings-theme") { SettingsShot(SettingsTab.THEME) }

    /** The launcher icon as the phone shows it (a circle mask) and as a themed icon. */
    @Test fun icon() = shot("icon") {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(28.dp)) {
                Box(Modifier.size(140.dp).then(Modifier.clip(androidx.compose.foundation.shape.CircleShape))) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vitranslate.R.drawable.ic_launcher_background), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vitranslate.R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                }
                Box(Modifier.size(140.dp).then(Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.primaryContainer))) {
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(com.vitranslate.R.drawable.ic_launcher_monochrome), null, Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer),
                    )
                }
            }
        }
    }

    @Test fun homeEmpty() = shot("home") {
        HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second))
    }

    @Test fun homeRecent() = shot("home-recent") {
        HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, recent = recents))
    }

    @Test fun homeTranslated() = shot("home-translated") {
        HomeShot(
            text = com.vitranslate.ui.text.TextState(
                enZh.first, enZh.second,
                input = "Could you recommend a good beef noodle place nearby?",
                translated = "你能推薦附近好吃的牛肉麵店嗎？",
            ),
        )
    }

    @Config(qualifiers = "w400dp-h1300dp-xxhdpi")
    @Test fun homeExplain() = shot("home-explain") {
        HomeShot(
            text = com.vitranslate.ui.text.TextState(
                enZh.first, enZh.second,
                input = "Give me water",
                translated = "給我水",
                online = true,
                meaning = com.vitranslate.ui.text.MeaningUi(
                    "給我水",
                    com.vitranslate.online.Meaning(
                        literal = "Give me water.",
                        tone = "casual",
                        toneNote = "Fine with friends, a little blunt with staff.",
                        notes = listOf("Starting with 請 (qǐng, please) sounds polite in shops and restaurants."),
                        alternatives = listOf(
                            com.vitranslate.online.Alternative("請給我一杯水，謝謝。", "more polite", "Please give me a glass of water, thank you."),
                            com.vitranslate.online.Alternative("可以給我一杯水嗎？", "more natural", "Could I have a glass of water?"),
                        ),
                    ),
                ),
            ),
        )
    }

    @Test fun homeDownloading() = shot("home-downloading") {
        HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, input = "Thank you", downloading = Language.MANDARIN_TAIWAN, translating = true))
    }

    @Test fun homeHistory() = shot("home-history") {
        HomeShot(tab = com.vitranslate.ui.home.HomeTab.HISTORY, text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second))
    }

    // A timetable: small cells, each station name translated on its own, the times left alone.
    private val stations = listOf("八堵" to "Badu", "暖暖" to "Nuannuan", "瑞芳" to "Ruifang", "猴硐" to "Houtong", "三貂嶺" to "Sandiaoling", "十分" to "Shifen", "平溪" to "Pingxi", "菁桐" to "Jingtong")
    private val rows = listOf("八斗子一菁桐" to "Badouzi–Jingtong", "瑞芳一菁桐" to "Ruifang–Jingtong", "八堵一菁桐" to "Badu–Jingtong", "區間車" to "Local train")

    @Composable
    private fun TimetableScene() {
        Box(Modifier.fillMaxSize().background(Color(0xFFF3D3EC))) {
            Text("平溪/深澳線 區間車時刻表", Modifier.offset(16.dp, 110.dp), fontSize = 13.sp, color = Color(0xFF222222))
            stations.forEachIndexed { c, (zh, _) ->
                Text(zh, Modifier.offset((96 + c * 37).dp, 140.dp), fontSize = 9.sp, color = Color(0xFF222222))
            }
            for (r in 0 until 12) {
                val (zh, _) = rows[r % rows.size]
                Text(zh, Modifier.offset(12.dp, (162 + r * 22).dp), fontSize = 9.sp, color = Color(0xFF222222))
                for (c in stations.indices) {
                    Text("%02d:%02d".format(6 + r, (c * 7) % 60), Modifier.offset((96 + c * 37).dp, (162 + r * 22).dp), fontSize = 9.sp, color = Color(0xFF222222))
                }
            }
        }
    }

    @Test fun cameraTimetable() = shot("camera-timetable") {
        val d = androidx.compose.ui.platform.LocalDensity.current.density
        val bg = com.vitranslate.camera.SignColors(Color(0xFFF3D3EC).toArgb(), Color(0xFF222222).toArgb())
        var id = 0L
        val items = buildList {
            add(com.vitranslate.ui.camera.OverlayItem(id++, com.vitranslate.camera.Placement((16 + 80) * d, 118 * d, 160 * d, 16 * d, 0f), "平溪/深澳線 區間車時刻表", Language.MANDARIN_TAIWAN, "Pingxi / Shen'ao Line local train timetable", colors = bg))
            stations.forEachIndexed { c, (zh, en) ->
                add(com.vitranslate.ui.camera.OverlayItem(id++, com.vitranslate.camera.Placement((96 + c * 37 + 11) * d, 147 * d, (zh.length * 9 + 2) * d, 12 * d, 0f), zh, Language.MANDARIN_TAIWAN, en, colors = bg))
            }
            for (r in 0 until 12) {
                val (zh, en) = rows[r % rows.size]
                add(com.vitranslate.ui.camera.OverlayItem(id++, com.vitranslate.camera.Placement((12 + zh.length * 4.5f) * d, (169 + r * 22) * d, (zh.length * 9) * d, 12 * d, 0f), zh, Language.MANDARIN_TAIWAN, en, colors = bg))
            }
        }
        com.vitranslate.ui.camera.CameraTranslateContent(
            state = com.vitranslate.ui.camera.CameraState(auto = true, from = Language.MANDARIN_TAIWAN, to = Language.ENGLISH, items = items, frozen = true, held = true),
            still = null,
            actions = com.vitranslate.ui.camera.CameraActions(),
            camera = { TimetableScene() },
        )
    }

    // Landscape, at a common phone size turned on its side.
    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landHome() = shot("land-home") {
        HomeShot(text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second, input = "Could you recommend a good beef noodle place nearby?", translated = "你能推薦附近好吃的牛肉麵店嗎？", recent = recents))
    }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landHomeHistory() = shot("land-home-history") {
        HomeShot(tab = com.vitranslate.ui.home.HomeTab.HISTORY, text = com.vitranslate.ui.text.TextState(enZh.first, enZh.second))
    }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landConversation() = shot("land-conversation") {
        ConversationContent(
            pair = enHi,
            state = EngineState(phase = Phase.LISTENING, activeSide = Side.FAR, lines = lines, level = 0.6f),
            showLatency = true, updateWaiting = false,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landConversationEmpty() = shot("land-conversation-empty") {
        ConversationContent(
            pair = enHi,
            state = EngineState(phase = Phase.READY),
            showLatency = false, updateWaiting = false,
            onTalk = {}, onReplay = { _, _ -> }, onHistory = {}, onSettings = {},
        )
    }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landCamera() = shot("land-camera") { CameraShot(frozen = true) }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landCameraLive() = shot("land-camera-live") { CameraShot() }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landPhrases() = shot("land-phrases") {
        PhrasesContent(
            state = phraseState, saved = savedPhrases,
            onBack = {}, onInput = {}, onTranslate = {}, onSwitchWriter = {}, onUsePhrase = { _, _ -> },
            onDelete = {}, onPlay = {}, onSave = {}, onClear = {}, initiallyShowing = true,
        )
    }

    @Config(qualifiers = "w860dp-h400dp-land-xxhdpi")
    @Test fun landSettings() = shot("land-settings") { SettingsShot(SettingsTab.CONVERSATION) }
}
