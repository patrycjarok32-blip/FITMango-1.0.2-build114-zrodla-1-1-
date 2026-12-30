package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.viewmodel.BodyPhotoAngle
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class CaptureLifetime {
    var closed = false
    var raw: File? = null
    var transferred: File? = null
}

/** Private local camera. The only file returned is the explicitly approved
 * normalized (and optionally covered) draft. Caller persists it via BodyPhotoStore. */
@Composable
internal fun BodyPhotoCaptureDialog(angle: BodyPhotoAngle, onCaptured: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val lifetime = remember { CaptureLifetime() }
    var permission by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission = it }
    var lens by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var canSwitch by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var timer by remember { mutableIntStateOf(5) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<File?>(null) }
    var cover by remember { mutableStateOf(false) }
    var band by remember { mutableStateOf(BodyPhotoFaceBand()) }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { BodyPhotoCaptureDrafts.purgeExpired(context) } }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) countdown = null
            if (event == Lifecycle.Event.ON_RESUME) permission =
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            lifetime.closed = true
            lifetime.raw?.delete()
            review?.takeUnless { it == lifetime.transferred }?.delete()
            executor.shutdown()
        }
    }

    fun takePhoto() {
        val camera = capture ?: return
        if (busy || lifetime.closed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        message = null
        val raw = runCatching { BodyPhotoCaptureDrafts.create(context) }.getOrElse {
            message = "Nie można przygotować miejsca na zdjęcie."; return
        }
        lifetime.raw = raw
        busy = true
        try {
            camera.takePicture(ImageCapture.OutputFileOptions.Builder(raw).build(), main,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (lifetime.closed) { raw.delete(); return }
                        try {
                            executor.execute {
                                val result = try { runCatching { BodyPhotoCaptureDrafts.normalize(context, raw) } }
                                    finally { raw.delete() }
                                main.execute mainCallback@{
                                    lifetime.raw = null
                                    if (lifetime.closed) { result.getOrNull()?.delete(); return@mainCallback }
                                    busy = false
                                    result.onSuccess {
                                        review = it
                                        cover = false
                                        band = BodyPhotoFaceBand()
                                    }.onFailure { message = "Nie udało się przygotować zdjęcia. Spróbuj ponownie." }
                                }
                            }
                        } catch (_: Exception) {
                            raw.delete()
                            lifetime.raw = null
                            if (!lifetime.closed) { busy = false; message = "Nie udało się przygotować zdjęcia." }
                        }
                    }
                    override fun onError(exception: ImageCaptureException) {
                        raw.delete()
                        lifetime.raw = null
                        if (!lifetime.closed) { busy = false; message = "Nie zapisano zdjęcia. Spróbuj ponownie." }
                    }
                })
        } catch (_: Exception) {
            raw.delete(); lifetime.raw = null
            busy = false; message = "Aparat jest niedostępny. Spróbuj ponownie lub wybierz galerię."
        }
    }
    LaunchedEffect(countdown) {
        val second = countdown ?: return@LaunchedEffect
        if (second > 0) { delay(1000); countdown = second - 1 }
        else { countdown = null; takePhoto() }
    }

    fun usePhoto(file: File) {
        if (busy || lifetime.closed) return
        fun handOff(chosen: File) {
            lifetime.transferred = chosen
            if (chosen != file) file.delete()
            review = null
            onCaptured(BodyPhotoCaptureDrafts.uri(chosen))
        }
        if (!cover) { handOff(file); return }
        val chosenBand = band
        busy = true; message = null
        try {
            executor.execute {
                val result = runCatching { BodyPhotoCaptureDrafts.redact(context, file, chosenBand) }
                main.execute mainCallback@{
                    if (lifetime.closed) { result.getOrNull()?.delete(); return@mainCallback }
                    busy = false
                    result.onSuccess { handOff(it) }.onFailure { message = "Nie udało się zasłonić zdjęcia. Nie zapisano go." }
                }
            }
        } catch (_: Exception) { busy = false; message = "Nie udało się zasłonić zdjęcia." }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            val wasSecure = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE) != 0
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { if (!wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp).testTag("body_capture_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Aparat • ${angle.label}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("body_capture_close")) { Text("Wróć") }
            }
            val frame = review
            if (frame != null) {
                Text("Sprawdź kadr przed zapisaniem. Możesz wykonać nowe zdjęcie.")
                Box(Modifier.fillMaxWidth().aspectRatio(.75f).background(Color.Black).testTag("body_capture_review")) {
                    val image = remember(frame) {
                        ImageRequest.Builder(context).data(frame)
                            .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED)
                            .networkCachePolicy(CachePolicy.DISABLED).build()
                    }
                    AsyncImage(model = image, contentDescription = "Zdjęcie do sprawdzenia • ${angle.label}",
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    if (cover) Canvas(Modifier.fillMaxSize().testTag("body_capture_face_band")) {
                        drawRect(Color.Black, topLeft = Offset(0f, size.height * band.top),
                            size = Size(size.width, size.height * band.height))
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Zasłoń twarz czarnym pasem", Modifier.weight(1f))
                    Switch(checked = cover, enabled = !busy, onCheckedChange = { cover = it },
                        modifier = Modifier.testTag("body_capture_cover_switch"))
                }
                if (cover) {
                    Text("Nie rozpoznajemy twarzy automatycznie. Ustaw pas i sprawdź, czy ją całą zakrywa.", style = MaterialTheme.typography.bodySmall)
                    Text("Pozycja pasa")
                    Slider(value = band.top, onValueChange = { band = band.move(it) },
                        valueRange = 0f..(1f - band.height), enabled = !busy,
                        modifier = Modifier.testTag("body_capture_cover_position"))
                    Text("Wysokość pasa")
                    Slider(value = band.height, onValueChange = { band = band.resize(it) },
                        valueRange = .05f..0.60f, enabled = !busy, modifier = Modifier.testTag("body_capture_cover_height"))
                    Text("Zapis będzie zawierał czarny pas na stałe. Niezasłonięty szkic z aparatu zostanie usunięty.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        frame.delete(); review = null; cover = false; band = BodyPhotoFaceBand(); message = null; capture = null
                    }, enabled = !busy, modifier = Modifier.weight(1f).testTag("body_capture_retake")) { Text("Powtórz") }
                    Button(onClick = { usePhoto(frame) }, enabled = !busy,
                        modifier = Modifier.weight(1f).testTag("body_capture_use")) { Text("Użyj zdjęcia") }
                }
            } else if (!permission) {
                Text("Zezwolenie jest potrzebne, by użyć aparatu wewnątrz aplikacji. Możesz wrócić i wybrać zdjęcie z galerii.")
                Button(onClick = { requestPermission.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth().testTag("body_capture_permission")) { Text("Zezwól na aparat") }
            } else {
                Text("Ustaw telefon pionowo. Ta sama odległość, wysokość i światło ułatwią porównanie. Znaczniki pomagają wyrównać kadr, nie kształt ciała.", style = MaterialTheme.typography.bodySmall)
                Box(Modifier.fillMaxWidth().aspectRatio(.75f).background(Color.Black).testTag("body_capture_frame"),
                    contentAlignment = Alignment.Center) {
                    BodyCapturePreview(lens, onBound = { camera, switchable ->
                        capture = camera; canSwitch = switchable; message = null
                    }, onFailure = { capture = null; message = it })
                    BodyPhotoGuide(angle, Modifier.fillMaxSize().testTag("body_capture_guide"))
                    countdown?.takeIf { it > 0 }?.let {
                        Surface(color = Color.Black.copy(alpha = .7f), shape = MaterialTheme.shapes.large) {
                            Text(it.toString(), Modifier.padding(24.dp).testTag("body_capture_countdown"),
                                color = Color.White, style = MaterialTheme.typography.displayMedium)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Samowyzwalacz")
                    TextButton(enabled = canSwitch && !busy && countdown == null, onClick = {
                        capture = null; message = null
                        lens = if (lens == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                    }, modifier = Modifier.testTag("body_capture_switch_camera")) { Text("Zmień aparat") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 5, 10).forEach { seconds ->
                        FilterChip(selected = timer == seconds, onClick = { timer = seconds },
                            enabled = countdown == null && !busy, label = { Text("$seconds s") },
                            modifier = Modifier.weight(1f).testTag("body_capture_timer_$seconds"))
                    }
                }
                if (countdown != null) OutlinedButton(onClick = { countdown = null },
                    modifier = Modifier.fillMaxWidth().testTag("body_capture_cancel_timer")) { Text("Anuluj odliczanie") }
                else Button(enabled = capture != null && !busy, onClick = { countdown = timer },
                    modifier = Modifier.fillMaxWidth().testTag("body_capture_shutter")) { Text("Zrób zdjęcie za $timer s") }
                Text("Przy przednim aparacie podgląd może być lustrzany. Aplikacja nie wymusza odbicia zapisanego obrazu.",
                    style = MaterialTheme.typography.labelSmall)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, modifier = Modifier.testTag("body_capture_message"), color = MaterialTheme.colorScheme.error) }
            Text("Zdjęcie pozostaje lokalnie w aplikacji. To ręczne kadrowanie, bez pomiarów sylwetki.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BodyCapturePreview(lens: Int, onBound: (ImageCapture, Boolean) -> Unit, onFailure: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val bound by rememberUpdatedState(onBound)
    val failure by rememberUpdatedState(onFailure)
    val view = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    } }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().testTag("body_capture_preview"))
    DisposableEffect(lens, lifecycle, view) {
        var active = true
        var provider: ProcessCameraProvider? = null
        var p: Preview? = null
        var c: ImageCapture? = null
        try {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (active) try {
                    val cameraProvider = future.get()
                    val back = cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    val front = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    if (!back && !front) error("No camera")
                    val selection = if ((lens == CameraSelector.LENS_FACING_FRONT && front) || !back)
                        CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    val rotation = view.display?.rotation ?: Surface.ROTATION_0
                    val preview = Preview.Builder().setTargetRotation(rotation).build().also {
                        it.setSurfaceProvider(view.surfaceProvider)
                    }
                    val capture = ImageCapture.Builder().setTargetRotation(rotation)
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    val viewport = ViewPort.Builder(android.util.Rational(3, 4), rotation)
                        .setScaleType(ViewPort.FILL_CENTER).build()
                    val group = UseCaseGroup.Builder().setViewPort(viewport)
                        .addUseCase(preview).addUseCase(capture).build()
                    provider = cameraProvider; p = preview; c = capture
                    cameraProvider.bindToLifecycle(lifecycle, selection, group)
                    bound(capture, back && front)
                } catch (_: Exception) { failure("Nie można uruchomić aparatu. Wróć i wybierz zdjęcie z galerii.") }
            }, ContextCompat.getMainExecutor(context))
        } catch (_: Exception) { failure("Aparat jest niedostępny. Wróć i wybierz zdjęcie z galerii.") }
        onDispose {
            active = false
            val preview = p; val capture = c
            if (preview != null && capture != null) runCatching { provider?.unbind(preview, capture) }
        }
    }
}

/** Neutral framing marks and a schematic stick figure, not a target body shape. */
@Composable
private fun BodyPhotoGuide(angle: BodyPhotoAngle, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val white = Color.White.copy(alpha = .72f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
        val w = size.width; val h = size.height
        fun guide(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(white, Offset(w*x1, h*y1), Offset(w*x2, h*y2), strokeWidth = 1.dp.toPx(), pathEffect = dash)
        listOf(.333f, .667f).forEach { ratio -> guide(ratio, 0f, ratio, 1f); guide(0f, ratio, 1f, ratio) }
        guide(.5f, 0f, .5f, 1f)
        guide(.18f, .10f, .82f, .10f)
        guide(.18f, .90f, .82f, .90f)
        val ink = Color(0xFFDBFFD9).copy(alpha = .82f)
        val stroke = 2.dp.toPx()
        fun limb(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(ink, Offset(w*x1, h*y1), Offset(w*x2, h*y2), strokeWidth = stroke)
        drawCircle(ink, radius = w*.073f, center = Offset(w*.5f, h*.17f), style = Stroke(stroke))
        limb(.5f, .23f, .5f, .59f)
        if (angle == BodyPhotoAngle.SIDE) {
            limb(.45f, .30f, .55f, .30f)
            limb(.51f, .31f, .54f, .54f)
            limb(.5f, .59f, .48f, .87f)
            limb(.50f, .59f, .54f, .87f)
        } else {
            limb(.34f, .30f, .66f, .30f)
            limb(.34f, .30f, .29f, .54f); limb(.66f, .30f, .71f, .54f)
            limb(.40f, .59f, .60f, .59f)
            limb(.45f, .60f, .43f, .87f); limb(.55f, .60f, .57f, .87f)
        }
    }
}
