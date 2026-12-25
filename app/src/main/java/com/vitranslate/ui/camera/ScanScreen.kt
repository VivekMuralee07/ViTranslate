package com.vitranslate.ui.camera

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.camera.Fit
import com.vitranslate.camera.ScanItem
import com.vitranslate.core.Language
import com.vitranslate.data.ScanEntity
import com.vitranslate.ui.containerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** A picture kept in history, with its translations in the picture's own pixels. */
data class ScanView(
    val entity: ScanEntity,
    val image: Bitmap?,
    /** Items positioned in the picture's pixels. */
    val items: List<OverlayItem>,
    val state: CameraState,
)

class ScanViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    private val _view = MutableStateFlow<ScanView?>(null)
    val view = _view.asStateFlow()
    private var readJob: Job? = null

    init {
        viewModelScope.launch {
            val e = c.scans.get(id) ?: return@launch
            val image = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(e.imagePath) }.getOrNull() }
            val items = ScanItem.fromJson(e.itemsJson).mapIndexed { i, s ->
                OverlayItem(
                    id = i.toLong(),
                    placement = s.placement,
                    original = s.original,
                    source = s.source,
                    translated = s.translated,
                    untouched = s.translated == s.original && s.prices.isNotEmpty(),
                    colors = s.colors,
                    prices = s.prices,
                    online = e.online,
                )
            }
            val to = Language.fromCode(e.toLanguage)
            val from = if (e.fromLanguage == "auto") c.settings.current.pair.far else Language.fromCode(e.fromLanguage)
            _view.value = ScanView(e, image, items, CameraState(auto = e.fromLanguage == "auto", from = from, to = to, frozen = true, photo = true, onlineUsed = e.online))
        }
    }

    private fun updateState(f: (CameraState) -> CameraState) = _view.update { it?.copy(state = f(it.state)) }

    fun select(id: Long?) = updateState { it.copy(selectedId = id) }

    fun showDocument(show: Boolean) = updateState { it.copy(document = show, selectedId = null) }

    fun speak(item: OverlayItem) {
        val to = _view.value?.state?.to ?: return
        viewModelScope.launch { c.voices.speak(item.translated ?: return@launch, if (item.untouched) item.source ?: to else to) }
    }

    /** [ordered] is the reading order on screen. */
    fun readAll(ordered: List<OverlayItem>) {
        stopReading()
        val to = _view.value?.state?.to ?: return
        readJob = viewModelScope.launch {
            updateState { it.copy(reading = true) }
            try {
                for (i in ordered) if (!i.untouched && !c.voices.speak(i.translated ?: continue, to)) break
            } finally {
                updateState { it.copy(reading = false) }
            }
        }
    }

    fun stopReading() {
        if (readJob?.isActive == true) c.voices.stop()
        readJob?.cancel()
        updateState { it.copy(reading = false) }
    }

    fun delete(done: () -> Unit) {
        val e = _view.value?.entity ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { File(e.imagePath).delete() }
            c.scans.delete(e.id)
            done()
        }
    }
}

@Composable
fun ScanScreen(id: Long, onBack: () -> Unit) {
    val vm = containerViewModel(key = "scan-$id") { ScanViewModel(it, id) }
    val view by vm.view.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var confirmDelete by remember { mutableStateOf(false) }
    val v = view
    BackHandler(enabled = v != null && (v.state.document || v.state.selectedId != null)) {
        if (v?.state?.document == true) { vm.stopReading(); vm.showDocument(false) } else vm.select(null)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        if (v == null || size == IntSize.Zero) return@Box
        val fit = Fit.contain(v.entity.imageWidth, v.entity.imageHeight, size.width, size.height)
        val state = v.state.copy(items = v.items.map { it.copy(placement = fit.toView(it.placement)) })
        val image = remember(v.image) { v.image?.asImageBitmap() }
        CameraTranslateContent(
            state = state,
            still = image,
            actions = CameraActions(
                onBack = onBack,
                onSelect = vm::select,
                onSpeak = vm::speak,
                onDocument = vm::showDocument,
                onReadAll = { vm.readAll(state.readingOrder) },
                onStopReading = vm::stopReading,
                onShareText = { text ->
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, "Share the translation"))
                },
            ),
            saved = SavedScanUi(
                title = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(v.entity.createdAt)),
                onDelete = { confirmDelete = true },
            ),
            camera = {},
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this picture?") },
            text = { Text("The photo and its translations are removed from this phone.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
