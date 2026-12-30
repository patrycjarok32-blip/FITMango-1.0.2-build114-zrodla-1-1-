package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.io.File
import java.security.MessageDigest

/** Copies user-selected real exercise photos into private storage for offline use. */
object OfflineExercisePhotos {
    private fun path(context: Context, exercise: String, step: Int): File {
        require(step in 0..10)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(exercise.trim().lowercase().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, "workout_technique").apply { mkdirs() }
        return File(dir, "$digest-$step.jpg")
    }
    fun load(context: Context, exercise: String, step: Int): Bitmap? {
        val file = path(context, exercise, step)
        return if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
    }
    fun save(context: Context, exercise: String, step: Int, uri: Uri) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Nie można odczytać zdjęcia")
        val bytes = input.use { stream ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var count: Int
            while (stream.read(chunk).also { count = it } != -1) {
                require(buffer.size() + count <= 15_000_000) { "Zdjęcie jest za duże" }
                buffer.write(chunk, 0, count)
            }
            buffer.toByteArray()
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        require(opts.outWidth in 1..12000 && opts.outHeight in 1..12000) { "Niepoprawny obraz" }
        val sample = maxOf(1, maxOf(opts.outWidth, opts.outHeight) / 1200)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Nie można odczytać obrazu")
        val target = path(context, exercise, step)
        val temp = File(target.parentFile, target.name + ".tmp")
        try {
            temp.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output))
            }
            check(temp.renameTo(target)) { "Nie udało się zapisać zdjęcia" }
        } finally {
            bitmap.recycle()
            temp.delete()
        }
    }
}

@Composable
fun OfflineExercisePhotoStep(exercise: String, step: Int, onChanged: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var revision by remember(exercise, step) { mutableIntStateOf(0) }
    var error by remember(exercise, step) { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching { OfflineExercisePhotos.save(context, exercise, step, uri) }
                .onSuccess { revision++; error = null; onChanged() }
                .onFailure { error = it.message ?: "Nie udało się zapisać zdjęcia" }
        }
    }
    val photo = remember(exercise, step, revision) {
        OfflineExercisePhotos.load(context, exercise, step)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (photo != null) {
            Image(photo.asImageBitmap(), contentDescription = "Zdjęcie etapu ruchu",
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                contentScale = ContentScale.Fit)
        }
        OutlinedButton(onClick = { launcher.launch("image/*") }) {
            Text(if (photo == null) "Dodaj zdjęcie etapu (offline)" else "Zmień zdjęcie etapu")
        }
        if (photo == null) Text("Po dodaniu zdjęcie będzie dostępne bez internetu.",
            style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun WorkoutTechniquePhotos(exercise: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("FITMangoTechniqueVariants", android.content.Context.MODE_PRIVATE) }
    val variants = ExerciseLibraryImageSource.variants(exercise)
    var selected by remember(exercise) {
        mutableStateOf(ExerciseLibraryImageSource.mediaExercise(context, exercise))
    }
    if (variants.isNotEmpty()) {
        Text("Wybierz wariant ćwiczenia, aby zobaczyć właściwą technikę.")
        variants.forEach { variant ->
            TextButton(onClick = { selected = variant; prefs.edit().putString(exercise, variant).apply() }) {
                Text(if (selected == variant) "✓ $variant" else variant)
            }
        }
    }
    WorkoutTechniquePhotoContent(exercise, selected)
}

@Composable
private fun WorkoutTechniquePhotoContent(exercise: String, mediaExercise: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val reducedMotion = LocalReducedMangoMotion.current
    var revision by remember(exercise, mediaExercise) { mutableIntStateOf(0) }
    var showDetails by remember(exercise) { mutableStateOf(false) }
    var playing by remember(exercise, mediaExercise, reducedMotion) { mutableStateOf(false) }
    var frame by remember(exercise, mediaExercise) { mutableIntStateOf(0) }
    val frames by produceState<List<Bitmap?>?>(null, context, exercise, mediaExercise, revision) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            (0..1).map { step -> ExerciseLibraryImageSource.technique(context, exercise, mediaExercise, step) }
        }
    }
    val first = frames?.getOrNull(0)
    val second = frames?.getOrNull(1)
    val hasTwo = first != null && second != null
    LaunchedEffect(playing, hasTwo, reducedMotion) {
        if (playing && hasTwo && !reducedMotion) {
            while (true) {
                kotlinx.coroutines.delay(900)
                frame = 1 - frame
            }
        }
    }
    Column(modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExerciseLibraryImageSource.mediaCaption(mediaExercise)?.let {
            Text(it, style = MaterialTheme.typography.labelMedium)
        }
        if (MangoExerciseDiagrams.equipmentOnly(mediaExercise)) {
            Text("Nazwa ćwiczenia nie określa ruchu. Pokazano wyłącznie sprzęt; wybierz własne zdjęcie w szczegółach.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (frames == null) {
            Text("Wczytywanie ilustracji…", style = MaterialTheme.typography.bodySmall)
        } else if (first != null || second != null) {
            if (hasTwo) {
                Text("Dwie pozycje ruchu • offline, bez dźwięku", style = MaterialTheme.typography.bodySmall)
                val phase = if (frame == 0) "Pozycja początkowa" else "Pozycja końcowa"
                Text(phase, style = MaterialTheme.typography.labelLarge)
                if (playing && !reducedMotion) {
                    androidx.compose.animation.Crossfade(targetState = frame,
                        animationSpec = androidx.compose.animation.core.tween(durationMillis = 200),
                        label = "offlinePoseTransition") { index ->
                        frames?.getOrNull(index)?.let { TechniqueFrame(it, mediaExercise, index) }
                    }
                } else frames?.getOrNull(frame)?.let { TechniqueFrame(it, mediaExercise, frame) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { playing = false; frame = 1 - frame }) {
                        Text(if (frame == 0) "Koniec ruchu" else "Początek ruchu")
                    }
                    if (!reducedMotion) TextButton(onClick = { playing = !playing }) {
                        Text(if (playing) "Zatrzymaj pokaz" else "Przełączaj pozycje")
                    }
                }
            } else {
                Text(if (MangoExerciseDiagrams.equipmentOnly(mediaExercise)) "Sprzęt • offline" else "Ilustracja poglądowa • offline",
                    style = MaterialTheme.typography.labelLarge)
                (first ?: second)?.let { TechniqueFrame(it, mediaExercise, if (first != null) 0 else 1, single = true) }
            }
            ExerciseLibraryImageCredit(mediaExercise)
        } else {
            val online = CuratedExercisePhotos.url(mediaExercise, 1)
            if (online != null) {
                var showOnline by remember(mediaExercise) { mutableStateOf(false) }
                var failed by remember(mediaExercise, online) { mutableStateOf(false) }
                Text("Brak ilustracji zapisanej offline.", style = MaterialTheme.typography.bodySmall)
                if (!showOnline) TextButton(onClick = { showOnline = true }) { Text("Wczytaj ujęcie online") }
                if (showOnline && !failed) {
                    coil.compose.AsyncImage(model = online, contentDescription = "Ujęcie online: $mediaExercise",
                        modifier = Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Fit,
                        onError = { failed = true })
                    Text(if (online.endsWith(".webp")) CuratedExercisePhotos.REPDB_CREDIT else CuratedExercisePhotos.CREDIT,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (failed) Text("Nie udało się wczytać ujęcia. Możesz dodać własne zdjęcie.",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Brak ilustracji tego ćwiczenia. Możesz dodać własne zdjęcie.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        TextButton(onClick = { showDetails = !showDetails }) {
            Text(if (showDetails) "Ukryj wskazówki i zdjęcia własne" else "Wskazówki i zdjęcia własne")
        }
        if (showDetails) {
            ExerciseMovementGuide.steps(exercise).forEachIndexed { index, step ->
                Text(step.title, style = MaterialTheme.typography.labelLarge)
                Text(step.instruction, style = MaterialTheme.typography.bodySmall)
                OfflineExercisePhotoStep(exercise, index, onChanged = { revision++ })
            }
        }
    }
}

@Composable
private fun TechniqueFrame(bitmap: Bitmap, exercise: String, step: Int, single: Boolean = false) {
    val label = if (single) "Ilustracja poglądowa" else if (step == 0) "Pozycja początkowa" else "Pozycja końcowa"
    Image(bitmap.asImageBitmap(), contentDescription = "$label: $exercise",
        modifier = Modifier.fillMaxWidth().height(168.dp), contentScale = ContentScale.Fit)
}
