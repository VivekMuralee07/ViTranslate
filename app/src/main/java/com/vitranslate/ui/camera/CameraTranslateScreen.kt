package com.vitranslate.ui.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ZoomState
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.asExecutor
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text as MlText
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vitranslate.camera.Cells
import com.vitranslate.camera.Fit
import com.vitranslate.camera.OcrScript
import com.vitranslate.camera.Placement
import com.vitranslate.camera.SeenBlock
import com.vitranslate.camera.SeenLine
import com.vitranslate.camera.SignColors
import com.vitranslate.ui.appContainer
import com.vitranslate.ui.containerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "CameraTranslate"

@Composable
fun CameraTranslateScreen(onBack: () -> Unit) {
    val vm = containerViewModel { CameraTranslateViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val container = appContainer()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted && container.sharedImage.value == null) ask.launch(Manifest.permission.CAMERA) }

    val controller = remember {
        LifecycleCameraController(context).apply {
            // Analysis spots text live; capture takes the full-resolution picture that is read.
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS or CameraController.IMAGE_CAPTURE)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
        }
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    // The still picture on screen (a held frame or a photo) and how it is drawn there.
    var still by remember { mutableStateOf<Bitmap?>(null) }
    var stillFit by remember { mutableStateOf(Fit.SAME) }
    var zoom by remember { mutableStateOf(ZoomUi(1f, listOf(1f))) }
    var focus by remember { mutableStateOf<Offset?>(null) }
    var lastTouch by remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(lifecycle, controller) {
        val zoomObserver = Observer<ZoomState> { z ->
            zoom = ZoomUi(z.zoomRatio, listOf(1f, 2f, 5f).filter { it <= z.maxZoomRatio + 0.01f })
        }
        val focusObserver = Observer<Int> { s ->
            focus = if (s == CameraController.TAP_TO_FOCUS_STARTED) lastTouch else null
        }
        controller.zoomState.observe(lifecycle, zoomObserver)
        controller.tapToFocusState.observe(lifecycle, focusObserver)
        onDispose {
            controller.zoomState.removeObserver(zoomObserver)
            controller.tapToFocusState.removeObserver(focusObserver)
        }
    }

    fun sendOnline() {
        val bmp = still ?: return
        val fit = stillFit
        scope.launch {
            val jpeg = withContext(Dispatchers.Default) { jpegOf(bmp, 1600) }
            vm.readOnline(jpeg) { b -> fit.toView(boxPlacement(b.box, bmp.width, bmp.height)) }
        }
    }

    /** Reads [bmp], whose pixels land on screen through [fit], and translates what it says. */
    suspend fun readStill(bmp: Bitmap, fit: Fit) {
        val s = vm.state.value
        val script = s.script
        if (script == null) {
            if (s.onlineAvailable) sendOnline() else vm.photoFailed(CameraTranslateViewModel.cantReadNote(s))
            return
        }
        runCatching { recognize(bmp, script) }
            .onSuccess { blocks -> vm.showPhoto(blocks.map { it.through(fit) }) }
            .onFailure {
                Log.w(TAG, "photo reading failed", it)
                vm.photoFailed("Couldn't read the photo. The text reader may still be downloading; try again in a moment.")
            }
    }

    suspend fun readPhoto(bmp: Bitmap) {
        val size = snapshotFlow { viewSize }.first { it != IntSize.Zero }
        val fit = Fit.contain(bmp.width, bmp.height, size.width, size.height)
        stillFit = fit
        readStill(bmp, fit)
    }

    fun openPhoto(uri: Uri) {
        vm.photoLoading()
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { runCatching { decodePhoto(context, uri) }.getOrNull() }
            if (bmp == null) {
                vm.photoFailed("Couldn't open that picture.")
                return@launch
            }
            still = bmp
            readPhoto(bmp)
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) openPhoto(uri) }

    // Pictures shared into the app from another one.
    LaunchedEffect(Unit) {
        container.sharedImage.collect { uri ->
            if (uri != null) {
                container.sharedImage.value = null
                openPhoto(uri)
            }
        }
    }

    // Turning the phone: a held picture's translations were placed for the old shape of the
    // screen, so go back to the live camera rather than show them in the wrong places.
    val orientation = androidx.compose.ui.platform.LocalConfiguration.current.orientation
    var lastOrientation by remember { mutableStateOf(orientation) }
    LaunchedEffect(orientation) {
        if (orientation != lastOrientation) {
            lastOrientation = orientation
            if (vm.state.value.frozen) vm.setFrozen(false)
        }
    }

    // Holding the live picture still: keep the frame the translations were placed on.
    LaunchedEffect(state.frozen, state.photo) {
        when {
            !state.frozen -> still = null
            !state.photo && still == null -> {
                // The picture just taken: read and translate this still, not the moving camera.
                val bmp = previewView?.bitmap
                if (bmp == null) {
                    vm.setFrozen(false)
                    return@LaunchedEffect
                }
                still = bmp
                stillFit = Fit.SAME
                if (state.needsOnline) {
                    if (state.onlineAvailable) sendOnline() else vm.photoFailed(CameraTranslateViewModel.cantReadNote(vm.state.value))
                } else {
                    // The screen's frame is shown at once; the text is read from a full-resolution
                    // picture of the same view, so small print is read properly.
                    val sharp = withTimeoutOrNull(3_000) { takeSharp(controller) }
                    if (sharp != null) {
                        readStill(sharp, Fit.cover(sharp.width, sharp.height, bmp.width, bmp.height))
                    } else {
                        readStill(bmp, Fit.SAME)
                    }
                }
            }
        }
    }

    // A photo read with the wrong script reader is read again when the language changes.
    var lastScript by remember { mutableStateOf(state.script) }
    LaunchedEffect(state.script) {
        if (state.script != lastScript) {
            lastScript = state.script
            val bmp = still
            if (state.photo && bmp != null) readPhoto(bmp)
        }
    }

    // The signs' own colours, read from the picture for each new piece of text.
    val current by rememberUpdatedState(state)
    LaunchedEffect(Unit) {
        while (true) {
            delay(350)
            val s = current
            val need = s.items.filter { it.visible && it.colors == null && !it.untouched }
            if (need.isEmpty()) continue
            val (bmp, fit) = if (s.frozen) (still ?: continue) to stillFit else (previewView?.bitmap ?: continue) to Fit.SAME
            val found = withContext(Dispatchers.Default) {
                need.associate { item ->
                    item.id to SignColors.estimate(bmp.width, bmp.height, fit.toImage(item.placement)) { x, y -> bmp[x, y] }
                }
            }
            vm.setColors(found)
        }
    }

    BackHandler(enabled = state.document || state.selectedId != null || state.frozen) {
        when {
            state.document -> { vm.stopReading(); vm.showDocument(false) }
            state.selectedId != null -> vm.select(null)
            else -> vm.setFrozen(false)
        }
    }

    val actions = CameraActions(
        onBack = onBack,
        onAuto = vm::setAuto,
        onFrom = vm::setFrom,
        onTo = vm::setTo,
        onSwap = vm::swap,
        onTorch = vm::toggleTorch,
        onFreeze = vm::toggleFreeze,
        onSelect = vm::select,
        onSpeak = vm::speak,
        onExplain = vm::explain,
        onRetry = vm::retry,
        onDismissMessage = vm::dismissMessage,
        onGallery = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onDocument = vm::showDocument,
        onReadAll = vm::readAll,
        onStopReading = vm::stopReading,
        onSave = {
            if (still == null) {
                still = previewView?.bitmap
                stillFit = Fit.SAME
                vm.setFrozen(true)
            }
            still?.let { vm.save(it, stillFit) }
        },
        onOnline = {
            if (still == null) {
                still = previewView?.bitmap
                stillFit = Fit.SAME
                vm.setFrozen(true)
            }
            sendOnline()
        },
        onZoom = { controller.setZoomRatio(it) },
        onShareText = { text ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, "Share the translation"))
        },
    )

    Box(Modifier.fillMaxSize().onSizeChanged { viewSize = it }) {
        CameraTranslateContent(
            state = state,
            still = still?.asImageBitmap(),
            actions = actions,
            zoom = zoom.takeIf { granted },
            focus = focus,
            camera = {
                if (state.photo) {
                    // A photo is on screen; the camera stays off.
                } else if (granted) {
                    CameraPreview(
                        controller = controller,
                        script = state.script,
                        torch = state.torch,
                        onView = { previewView = it },
                        onTouch = { lastTouch = it },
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

/** ML Kit's reading as blocks of lines, each line with its four corners. */
private fun blocksOf(text: MlText): List<SeenBlock> = text.textBlocks.mapNotNull { block ->
    val lines = block.lines.flatMap { line ->
        // The box is in the screen's coordinates; the corners only give the tilt (see SeenLine.tilted).
        val box = line.boundingBox ?: return@flatMap emptyList()
        val corners = line.cornerPoints?.takeIf { it.size == 4 }?.flatMap { listOf(it.x.toFloat(), it.y.toFloat()) }
        val angle = corners?.let { SeenLine.slope(it) } ?: 0f
        val words = line.elements.mapNotNull { e ->
            e.boundingBox?.let { b -> Cells.Word(e.text, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()) }
        }
        val cells = if (words.size == line.elements.size && words.isNotEmpty()) Cells.split(words) else emptyList()
        if (cells.size <= 1) {
            listOf(SeenLine.tilted(line.text, box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), angle))
        } else {
            // Each cell of a table row becomes a line of its own.
            cells.map { cell ->
                SeenLine.tilted(Cells.join(cell), cell.minOf { it.left }, cell.minOf { it.top }, cell.maxOf { it.right }, cell.maxOf { it.bottom }, angle)
            }
        }
    }
    if (lines.isEmpty()) null else SeenBlock(lines)
}

private fun SeenBlock.through(fit: Fit) = SeenBlock(
    lines.map { l -> SeenLine(l.text, l.corners.mapIndexed { i, v -> if (i % 2 == 0) v * fit.scale + fit.dx else v * fit.scale + fit.dy }) }
)

private suspend fun recognize(bitmap: Bitmap, script: OcrScript): List<SeenBlock> {
    val recognizer = recognizerFor(script)
    try {
        return suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { if (cont.isActive) cont.resume(blocksOf(it)) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }
    } finally {
        recognizer.close()
    }
}

/** Gemini's box ([ymin, xmin, ymax, xmax], 0 to 1000) in the picture's pixels. */
/**
 * A full-resolution picture of what the preview shows: the camera crops it to the preview's
 * view port, and it is turned upright. Large pictures are scaled to at most [maxSide].
 */
private suspend fun takeSharp(controller: LifecycleCameraController, maxSide: Int = 3000): Bitmap? =
    suspendCancellableCoroutine { cont ->
        controller.takePicture(
            Dispatchers.Default.asExecutor(),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bmp = runCatching {
                        val full = image.toBitmap()
                        val r = image.cropRect
                        val cropped = if (r.width() in 1 until full.width || r.height() in 1 until full.height) {
                            val left = r.left.coerceIn(0, full.width - 1)
                            val top = r.top.coerceIn(0, full.height - 1)
                            Bitmap.createBitmap(full, left, top, r.width().coerceAtMost(full.width - left), r.height().coerceAtMost(full.height - top))
                        } else {
                            full
                        }
                        val scale = (maxSide.toFloat() / maxOf(cropped.width, cropped.height)).coerceAtMost(1f)
                        val m = Matrix().apply {
                            postScale(scale, scale)
                            postRotate(image.imageInfo.rotationDegrees.toFloat())
                        }
                        Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, m, true)
                    }.onFailure { Log.w(TAG, "sharp picture failed", it) }.getOrNull()
                    image.close()
                    cont.resume(bmp)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.w(TAG, "sharp picture failed", exception)
                    cont.resume(null)
                }
            },
        )
    }

private fun boxPlacement(box: List<Int>, w: Int, h: Int): Placement {
    val y0 = box[0] / 1000f * h; val x0 = box[1] / 1000f * w
    val y1 = box[2] / 1000f * h; val x1 = box[3] / 1000f * w
    return Placement((x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0, 0f)
}

private fun jpegOf(bitmap: Bitmap, maxSide: Int): ByteArray {
    val k = minOf(1f, maxSide / maxOf(bitmap.width, bitmap.height).toFloat())
    val b = if (k < 1f) bitmap.scale((bitmap.width * k).toInt(), (bitmap.height * k).toInt()) else bitmap
    return ByteArrayOutputStream().use { out ->
        b.compress(Bitmap.CompressFormat.JPEG, 85, out)
        out.toByteArray()
    }
}

/** A photo, upright and at most 2048 pixels on its long side, in memory the colour reader can touch. */
private fun decodePhoto(context: Context, uri: Uri): Bitmap {
    val maxSide = 2048
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = minOf(1f, maxSide / maxOf(info.size.width, info.size.height).toFloat())
            if (k < 1f) decoder.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    return context.contentResolver.openInputStream(uri).use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("unreadable picture")
}

/** The live camera, with ML Kit reading every frame in the preview's own coordinates. */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraPreview(
    controller: LifecycleCameraController,
    script: OcrScript?,
    torch: Boolean,
    onView: (PreviewView) -> Unit,
    onTouch: (Offset) -> Unit,
    onFrame: (List<SeenBlock>) -> Unit,
    onReaderDownloading: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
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
                onFrame(blocksOf(text))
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
                // TextureView, so the held frame and the signs' colours can be read from the view.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
                // Pinch to zoom and tap to focus come with the controller; note where the tap was for the focus ring.
                setOnTouchListener { _, e ->
                    if (e.action == MotionEvent.ACTION_DOWN) onTouch(Offset(e.x, e.y))
                    false
                }
                onView(this)
            }
        },
    )
}

@Composable
private fun BoxScope.PermissionNeeded(deniedForGood: Boolean, onAsk: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.CameraAlt, null, tint = Color.White, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "To translate signs, menus and labels, ViTranslate needs the camera. Text is read on the phone; pictures are never saved or sent unless you ask. You can also translate a photo from the gallery.",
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
