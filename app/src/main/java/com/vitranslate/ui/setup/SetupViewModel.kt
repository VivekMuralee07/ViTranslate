package com.vitranslate.ui.setup

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.vitranslate.AppContainer
import com.google.mlkit.nl.translate.TranslateLanguage
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.models.ModelCatalog
import com.vitranslate.models.ModelDownloadWorker
import com.vitranslate.models.ModelKind
import com.vitranslate.models.ModelSpec
import com.vitranslate.tts.Speaker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PackStatus {
    data object Installed : PackStatus
    data object Missing : PackStatus
    data class Downloading(val fraction: Float) : PackStatus
    data class Failed(val reason: String) : PackStatus
}

enum class PackKind { VOICE_DETECTION, SPEECH, TRANSLATION }

data class PackItem(
    val key: String,
    val title: String,
    val detail: String,
    val sizeMb: Int,
    val kind: PackKind,
    val status: PackStatus,
)

data class VoiceItem(val language: Language, val status: Speaker.VoiceStatus?)

data class SetupState(
    val pair: LanguagePair = LanguagePair(Language.ENGLISH, Language.HINDI),
    val speechPacks: List<PackItem> = emptyList(),
    val translationPacks: List<PackItem> = emptyList(),
    val voices: List<VoiceItem> = emptyList(),
) {
    val ready: Boolean
        get() = (speechPacks + translationPacks).let { all ->
            all.isNotEmpty() && all.all { it.status == PackStatus.Installed }
        }
    val missingMb: Int
        get() = (speechPacks + translationPacks).filter { it.status != PackStatus.Installed }.sumOf { it.sizeMb }
}

class SetupViewModel(private val app: Application, private val c: AppContainer) : ViewModel() {
    private val settings = c.settings.current
    private val languages = listOf(settings.pair.near, settings.pair.far).distinct()
    private val recognisers = languages.map { ModelCatalog.recogniserFor(it, settings.pair, settings.asrModel, c.device.tier) }
    private val specs: List<ModelSpec> =
        ModelCatalog.packsFor(settings.pair, settings.asrModel, c.device.tier, settings.handsFree)
    /** ML Kit models by code, with their titles. English is built in. */
    private val mlKitModels: List<Pair<String, String>> = buildList {
        languages.filter { it != Language.ENGLISH }.forEach { add(it.mlKitCode to "${it.englishName} ⇄ English") }
        // Whisper writes Hindi speech in Urdu script, which is translated with the Urdu model.
        val hindiRecogniser = languages.indexOf(Language.HINDI).takeIf { it >= 0 }?.let(recognisers::get)
        if (hindiRecogniser?.kind is ModelKind.Whisper) {
            add(TranslateLanguage.URDU to "Hindi speech, read as Urdu script")
        }
    }

    private val _state = MutableStateFlow(
        SetupState(
            pair = settings.pair,
            speechPacks = specs.map { packItem(it, if (c.modelStore.isInstalled(it)) PackStatus.Installed else PackStatus.Missing) },
            translationPacks = mlKitModels.map { (code, title) -> mlKitItem(code, title, PackStatus.Missing) },
            voices = languages.map { VoiceItem(it, null) },
        )
    )
    val state: StateFlow<SetupState> = _state.asStateFlow()

    init {
        specs.forEach { spec ->
            viewModelScope.launch {
                ModelDownloadWorker.observe(app, spec).collect { info -> onWorkInfo(spec, info) }
            }
        }
        viewModelScope.launch { refreshMlKit() }
        refreshVoices()
    }

    private fun packItem(spec: ModelSpec, status: PackStatus): PackItem {
        val kind = if (spec.kind is ModelKind.SileroVad) PackKind.VOICE_DETECTION else PackKind.SPEECH
        val title = when {
            kind == PackKind.VOICE_DETECTION -> "Voice detection"
            spec.kind is ModelKind.Punctuation -> "Punctuation · English"
            spec !in recognisers -> "Language detection · hands-free"
            else -> "Speech recognition · " + spec.languages.filter { it in languages }.joinToString(", ") { it.englishName }
        }
        return PackItem(spec.id, title, spec.displayName, spec.approxDownloadMb, kind, status)
    }

    private fun mlKitItem(code: String, title: String, status: PackStatus) =
        PackItem("mlkit-$code", "Translation · $title", "Google ML Kit, on-device", 30, PackKind.TRANSLATION, status)

    private fun onWorkInfo(spec: ModelSpec, info: WorkInfo?) {
        val status = when {
            c.modelStore.isInstalled(spec) -> PackStatus.Installed
            info == null -> PackStatus.Missing
            info.state == WorkInfo.State.RUNNING ->
                PackStatus.Downloading(info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, 0f))
            info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED ->
                PackStatus.Downloading(0f)
            info.state == WorkInfo.State.FAILED ->
                PackStatus.Failed(info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "Download failed")
            else -> PackStatus.Missing
        }
        _state.update { s ->
            s.copy(speechPacks = s.speechPacks.map { if (it.key == spec.id) packItem(spec, status) else it })
        }
    }

    private suspend fun refreshMlKit() {
        mlKitModels.forEach { (code, _) ->
            val ok = runCatching { c.translator.isDownloaded(code) }.getOrDefault(false)
            setMlKit(code, if (ok) PackStatus.Installed else PackStatus.Missing)
        }
    }

    private fun setMlKit(code: String, status: PackStatus) = _state.update { s ->
        val title = mlKitModels.first { it.first == code }.second
        s.copy(translationPacks = s.translationPacks.map { if (it.key == "mlkit-$code") mlKitItem(code, title, status) else it })
    }

    fun refreshVoices() {
        viewModelScope.launch {
            val voices = languages.map { VoiceItem(it, c.speaker.voiceStatus(it)) }
            _state.update { it.copy(voices = voices) }
        }
    }

    fun downloadAll() {
        specs.filterNot(c.modelStore::isInstalled).forEach { ModelDownloadWorker.enqueue(app, it) }
        mlKitModels.forEach { (code, _) ->
            val current = _state.value.translationPacks.first { it.key == "mlkit-$code" }.status
            if (current == PackStatus.Installed || current is PackStatus.Downloading) return@forEach
            viewModelScope.launch {
                setMlKit(code, PackStatus.Downloading(-1f))
                runCatching { c.translator.download(code) }
                    .onSuccess { setMlKit(code, PackStatus.Installed) }
                    .onFailure { setMlKit(code, PackStatus.Failed(it.message ?: "Download failed")) }
            }
        }
    }
}
