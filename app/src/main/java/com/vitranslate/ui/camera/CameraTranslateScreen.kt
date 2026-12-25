package com.vitranslate.ui.camera

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vitranslate.camera.CameraText
import com.vitranslate.camera.OcrScript
import com.vitranslate.core.Language
import com.vitranslate.ui.components.LanguageMenu
import com.vitranslate.ui.containerViewModel
import com.vitranslate.ui.theme.LocalSpeakers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val TAG = "CameraTranslate"

@Composable
fun CameraTranslateScreen(onBack: () -> Unit) {
    val vm = containerViewModel { CameraTranslateViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    // The still picture shown while frozen, taken from the preview so the boxes still line up.
    var still by remember { mutableStateOf<ImageBitmap?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    LaunchedEffect(state.frozen) {
        still = if (state.frozen) previewView?.bitmap?.asImageBitmap() else null
    }
    BackHandler(enabled = state.selected != null || state.frozen) {
        if (state.selected != null) vm.select(null) else vm.setFrozen(false)
    }

    CameraTranslateContent(
        state = state,
        still = still,
        onBack = onBack,
        onFrom = vm::setFrom,
        onTo = vm::setTo,
        onSwap = vm::swap,
        onFreeze = vm::toggleFreeze,
        onTorch = vm::toggleTorch,
        onSelect = vm::select,
        onSpeak = vm::speak,
        onRetry = vm::retry,
        camera = {
            if (granted) {
                CameraPreview(
                    from = state.from,
                    torch = state.torch,
                    onView = { previewView = it },
                    onFrame = vm::onFrame,
                    onReaderDownloading = vm::readerDownloading,
                )
            } else {
                PermissionNeeded(
                    deniedForGood = asked,
                    onAsk = { ask.launch(Manifest.permission.CAMERA) },
                    onSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                    },
                )
            }
        },
    )
}

private fun recognizerFor(script: OcrScript): TextRecognizer = TextRecognition.getClient(
    when (script) {
        OcrScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
        OcrScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
        OcrScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
        OcrScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
        OcrScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
    }
)

/** The live camera, with ML Kit reading every frame in the preview's own coordinates. */
@Composable
private fun CameraPreview(
    from: Language,
    torch: Boolean,
    onView: (PreviewView) -> Unit,
    onFrame: (List<SeenBlock>) -> Unit,
    onReaderDownloading: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        }
    }
    val script = CameraText.scriptFor(from)
    DisposableEffect(lifecycle) {
        controller.bindToLifecycle(lifecycle)
        onDispose { controller.unbind() }
    }
    LaunchedEffect(torch) { controller.enableTorch(torch) }
    DisposableEffect(script) {
        if (script == null) {
            controller.clearImageAnalysisAnalyzer()
            onFrame(emptyList())
            return@DisposableEffect onDispose { }
        }
        val recognizer = recognizerFor(script)
        // Play services fetches each script's reader once; ask for it now rather than on the first frame.
        ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).build())
            .addOnSuccessListener { if (!it.areModulesAlreadyInstalled()) onReaderDownloading(true) }
            .addOnFailureListener { Log.w(TAG, "reader install request failed", it) }
        val executor = ContextCompat.getMainExecutor(context)
        controller.setImageAnalysisAnalyzer(
            executor,
            MlKitAnalyzer(listOf(recognizer), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, executor) { result ->
                val error = result.getThrowable(recognizer)
                if (error != null) {
                    if ((error as? MlKitException)?.errorCode == MlKitException.UNAVAILABLE) onReaderDownloading(true)
                    return@MlKitAnalyzer
                }
                onReaderDownloading(false)
                val text = result.getValue(recognizer) ?: return@MlKitAnalyzer
                onFrame(
                    text.textBlocks.mapNotNull { block ->
                        val box = block.boundingBox ?: return@mapNotNull null
                        SeenBlock(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), block.lines.map { it.text })
                    }
                )
            },
        )
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            recognizer.close()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                // TextureView, so the frozen frame can be copied from the view.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
                onView(this)
            }
        },
    )
}

/**
 * The camera page without the camera, so screenshot tests can draw it: [camera] fills the
 * background, and the translated blocks sit over the text they came from.
 */
@Composable
fun CameraTranslateContent(
    state: CameraState,
    still: ImageBitmap?,
    onBack: () -> Unit,
    onFrom: (Language) -> Unit,
    onTo: (Language) -> Unit,
    onSwap: () -> Unit,
    onFreeze: () -> Unit,
    onTorch: () -> Unit,
    onSelect: (OverlayBlock?) -> Unit,
    onSpeak: (OverlayBlock) -> Unit,
    onRetry: () -> Unit,
    camera: @Composable BoxScope.() -> Unit,
) {
    val speakers = LocalSpeakers.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        camera()
        if (still != null) {
            Image(still, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        }
        state.blocks.forEach { block -> TranslatedBlock(block, selected = block.key == state.selected?.key) { onSelect(block) } }

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // Top: back, the two languages, the torch.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LanguageMenu(
                        selected = state.from,
                        other = state.to,
                        accent = speakers.far.accent,
                        enabled = true,
                        onSelect = onFrom,
                        languages = CameraText.readable,
                        otherNote = "swaps",
                        container = Color.Black.copy(alpha = 0.6f),
                        contentColor = Color.White,
                    )
                    IconButton(onClick = onSwap, enabled = CameraText.scriptFor(state.to) != null) {
                        Icon(Icons.Default.SwapHoriz, "Swap languages", tint = Color.White)
                    }
                    LanguageMenu(
                        selected = state.to,
                        other = state.from,
                        accent = speakers.near.accent,
                        enabled = true,
                        onSelect = onTo,
                        otherNote = "swaps",
                        container = Color.Black.copy(alpha = 0.6f),
                        contentColor = Color.White,
                    )
                }
                Spacer(Modifier.weight(1f))
                RoundIcon(
                    if (state.torch) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    if (state.torch) "Turn the light off" else "Turn the light on",
                    onClick = onTorch,
                )
            }

            Spacer(Modifier.weight(1f))

            val selected = state.selected
            if (selected != null) {
                SelectedCard(selected, state.to, onSpeak = { onSpeak(selected) }, onClose = { onSelect(null) })
            } else {
                StatusLine(state, onRetry)
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
                    FilledIconButton(
                        onClick = onFreeze,
                        modifier = Modifier.size(72.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black),
                    ) {
                        Icon(
                            if (state.frozen) Icons.Default.PlayArrow else Icons.Default.Pause,
                            if (state.frozen) "Back to the live camera" else "Hold this picture still",
                            Modifier.size(32.dp),
                        )
                    }
                }
            }
        }
    }
}

/** One translation, drawn over the text it came from and sized to fit its box. */
@Composable
private fun TranslatedBlock(block: OverlayBlock, selected: Boolean, onClick: () -> Unit) {
    val density = LocalDensity.current
    val translated = block.translated ?: return
    val pad = with(density) { 3.dp.toPx() }
    val width = with(density) { (block.right - block.left + 2 * pad).toDp() }
    val height = with(density) { (block.bottom - block.top + 2 * pad).toDp() }
    Box(
        Modifier
            .offset { IntOffset((block.left - pad).roundToInt(), (block.top - pad).roundToInt()) }
            .size(width, height)
            .background(
                // Opaque, so the original can't show through; the open block is highlighted.
                if (selected) Color(0xFFFFE98A) else Color.White,
                RoundedCornerShape(6.dp),
            )
            .clickable(onClickLabel = "Open this translation", onClick = onClick)
            .semantics { contentDescription = translated }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            translated,
            style = TextStyle(color = Color(0xFF14161C), fontWeight = FontWeight.Medium),
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 34.sp, stepSize = 1.sp),
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SelectedCard(block: OverlayBlock, to: Language, onSpeak: () -> Unit, onClose: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(12.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(block.original, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Text(
                block.translated ?: "Translating…",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onSpeak, enabled = block.translated != null) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play in ${to.englishName}")
                }
                IconButton(
                    onClick = {
                        val text = block.translated ?: return@IconButton
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Translation", text))) }
                    },
                    enabled = block.translated != null,
                ) { Icon(Icons.Default.ContentCopy, "Copy the translation") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Close") }
            }
        }
    }
}

@Composable
private fun StatusLine(state: CameraState, onRetry: () -> Unit) {
    val text = state.message ?: when {
        state.frozen -> "Tap any translation to read it larger or play it."
        state.blocks.isEmpty() -> "Point at text in ${state.from.englishName}."
        else -> null
    } ?: return
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), contentColor = Color.White) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                if (state.message?.startsWith("Couldn't") == true) {
                    TextButton(onClick = onRetry) { Text("Try again", color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f), contentColor = Color.White),
    ) { Icon(icon, description) }
}

@Composable
private fun BoxScope.PermissionNeeded(deniedForGood: Boolean, onAsk: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.CameraAlt, null, tint = Color.White, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "To translate signs, menus and labels, ViTranslate needs the camera. Text is read on the phone; pictures are never saved or sent.",
            color = Color.White,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(20.dp))
        if (deniedForGood) {
            Button(onClick = onSettings) { Text("Open app settings") }
            TextButton(onClick = onAsk) { Text("Ask again", color = Color.White) }
        } else {
            Button(onClick = onAsk) { Text("Allow the camera") }
        }
    }
}
