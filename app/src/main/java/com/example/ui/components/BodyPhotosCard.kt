package com.example.ui.components

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import com.example.ai.callGemini
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.BodyPhotoEntity
import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.ScaleMeasurement
import com.example.viewmodel.BodyPhotoProgressSupport
import com.example.ui.theme.*
import com.example.viewmodel.BodyPhotoAngle
import com.example.viewmodel.photo

@Composable
fun BodyPhotosCard(photos: List<BodyPhotoEntity>,
    onSave: (String, String, String, String, (String?) -> Unit) -> Unit,
    onReplace: (Long, BodyPhotoAngle, String, (String?) -> Unit) -> Unit,
    onDelete: (Long, (String?) -> Unit) -> Unit,
    onSecureLegacy: () -> Unit, newFirst: Boolean = false,
    measurements: List<BodyMeasurementEntity> = emptyList(),
    weightLogs: List<WeightLogEntity> = emptyList(),
    scaleMeasurements: List<ScaleMeasurement> = emptyList()) {
    val context = LocalContext.current
    var front by rememberSaveable { mutableStateOf("") }
    var side by rememberSaveable { mutableStateOf("") }
    var back by rememberSaveable { mutableStateOf("") }
    var photoDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var angleName by rememberSaveable { mutableStateOf(BodyPhotoAngle.FRONT.name) }
    var targetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var visible by rememberSaveable { mutableIntStateOf(4) }
    var preview by remember { mutableStateOf<Pair<String, String>?>(null) }
    var delete by remember { mutableStateOf<BodyPhotoEntity?>(null) }
    var selected by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var aiConsent by remember { mutableStateOf(false) }
    var aiExplicitApproval by remember { mutableStateOf(false) }
    var aiResult by remember { mutableStateOf<String?>(null) }
    var aiBusy by remember { mutableStateOf(false) }
    val aiScope = rememberCoroutineScope()
    val ordered = remember(photos) { BodyPhotoProgressSupport.newestFirst(photos) }
    val pair = ordered.filter { it.id in selected }.asReversed()
    var cameraAngle by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraTarget by rememberSaveable { mutableStateOf<Long?>(null) }
    fun assignDraft(angle: BodyPhotoAngle, uri: String) {
        val previous = when (angle) { BodyPhotoAngle.FRONT -> front; BodyPhotoAngle.SIDE -> side; BodyPhotoAngle.BACK -> back }
        if (previous != uri) BodyPhotoCaptureDrafts.discard(context, previous)
        when (angle) { BodyPhotoAngle.FRONT -> front = uri; BodyPhotoAngle.SIDE -> side = uri; BodyPhotoAngle.BACK -> back = uri }
    }
    fun assign(uri: String, angle: BodyPhotoAngle, id: Long?) {
        if (id == null) assignDraft(angle, uri)
        else {
            busy = true; message = null
            onReplace(id, angle, uri) { error ->
                BodyPhotoCaptureDrafts.discard(context, uri)
                busy = false; message = error ?: "Zdjęcie zapisane w zestawie."
            }
        }
    }
    fun capture(id: Long?, angle: BodyPhotoAngle) {
        cameraTarget = id; cameraAngle = angle.name
    }
    LaunchedEffect(Unit) { onSecureLegacy() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val angle = BodyPhotoAngle.valueOf(angleName)
            val id = targetId
            assign(uri.toString(), angle, id)
        }
        targetId = null
    }
    fun choose(id: Long?, angle: BodyPhotoAngle) {
        targetId = id; angleName = angle.name
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val composer: @Composable () -> Unit = {
        Text("Nowy zestaw zdjęć sylwetki", style = MaterialTheme.typography.titleSmall)
        val selectedDate = runCatching { LocalDate.parse(photoDate) }.getOrDefault(LocalDate.now())
        OutlinedButton(enabled = !busy, onClick = {
            DatePickerDialog(context, { _, year, month, day ->
                photoDate = LocalDate.of(year, month + 1, day).toString()
            }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
            }.show()
        }, modifier = Modifier.fillMaxWidth().testTag("body_photo_date_picker")) {
            Text("Data zdjęć: " + selectedDate.format(DateTimeFormatter.ofPattern("dd.MM.uuuu")) + " • Zmień")
        }
        Text("Możesz zapisać jeden, dwa lub trzy widoki. Aparat ma siatkę, samowyzwalacz i opcję zasłonięcia twarzy przed zapisem. Własne zdjęcia z galerii zapisujemy bez zmian.", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BodyPhotoAngle.entries.forEach { angle ->
                val uri = when (angle) { BodyPhotoAngle.FRONT -> front; BodyPhotoAngle.SIDE -> side; BodyPhotoAngle.BACK -> back }
                Column(Modifier.weight(1f)) {
                    BodyPhotoTile(uri, "Nowe zdjęcie • ${angle.label}", Modifier.fillMaxWidth().aspectRatio(.8f), enabled = !busy) { choose(null, angle) }
                    Text(angle.label, style = MaterialTheme.typography.labelMedium)
                    TextButton(enabled = !busy, onClick = { capture(null, angle) }, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.testTag("body_photo_camera_new_${angle.name}")) { Text("Aparat", style = MaterialTheme.typography.labelSmall) }
                    TextButton(enabled = !busy, onClick = { choose(null, angle) }, contentPadding = PaddingValues(0.dp)) { Text("Galeria", style = MaterialTheme.typography.labelSmall) }
                    if (uri.isNotBlank()) TextButton(enabled = !busy, onClick = {
                        assignDraft(angle, "")
                    }, contentPadding = PaddingValues(0.dp)) { Text("Wyczyść", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        if (listOf(front, side, back).any { it.isNotBlank() }) {
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("body_photos_save"), onClick = {
                busy = true; message = null
                val draftUris = listOf(front, side, back)
                onSave(front, side, back, photoDate) { error ->
                    busy = false
                    if (error == null) { draftUris.forEach { BodyPhotoCaptureDrafts.discard(context, it) }; front = ""; side = ""; back = ""; photoDate = LocalDate.now().toString(); visible = maxOf(visible, 4) }
                    message = error ?: "Zestaw zapisany w historii zdjęć."
                }
            }) { Text(if (busy) "Zapisywanie…" else "Zapisz zestaw zdjęć") }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Twoje zdjęcia sylwetki", style = MaterialTheme.typography.titleMedium)
        Text("Zdjęcia są lokalne. Wybierz dwie daty, aby porównać ten sam widok bez wysyłania zdjęć.", style = MaterialTheme.typography.bodySmall)
        message?.let { Text(it, modifier = Modifier.testTag("body_photo_message")) }
        if (newFirst) composer()
        Text("Oś czasu", style = MaterialTheme.typography.titleSmall)
        Text("Zapisane zestawy: ${photos.size}", style = MaterialTheme.typography.labelMedium)
        if (ordered.size >= 2) OutlinedButton(enabled = !busy, onClick = {
            selected = ordered.take(2).map { it.id }; comparing = true
        }, modifier = Modifier.fillMaxWidth().testTag("body_photos_latest_compare")) { Text("Porównaj dwa najnowsze zestawy") }
        if (photos.isEmpty()) Text("Nie masz jeszcze zapisanych zestawów. Dodaj pierwsze zdjęcie w formularzu nowego zestawu.")
        ordered.take(visible).forEach { row ->
            Column(Modifier.fillMaxWidth().testTag("body_photo_set_${row.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(BodyPhotoProgressSupport.displayDate(row.date), style = MaterialTheme.typography.titleSmall)
                BodyPhotoSameDateDetails(row, measurements, weightLogs, scaleMeasurements)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BodyPhotoAngle.entries.forEach { angle ->
                        Column(Modifier.weight(1f)) {
                            BodyPhotoTile(row.photo(angle), "${angle.label} • ${row.date}", Modifier.fillMaxWidth().aspectRatio(.72f)) {
                                if (row.photo(angle).isBlank()) choose(row.id, angle)
                                else preview = row.photo(angle) to "${angle.label} • ${row.date}"
                            }
                            Text(angle.label, style = MaterialTheme.typography.labelMedium)
                            TextButton(enabled = !busy, onClick = { choose(row.id, angle) }, contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.testTag("body_photo_replace_${row.id}_${angle.name}")) {
                                Text(if (row.photo(angle).isBlank()) "Dodaj z galerii" else "Wybierz ponownie", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(enabled = !busy, onClick = { capture(row.id, angle) }, contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.testTag("body_photo_camera_${row.id}_${angle.name}")) {
                                Text("Aparat", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    FilterChip(selected = row.id in selected, enabled = !busy,
                        onClick = { selected = if (row.id in selected) selected - row.id else (selected + row.id).takeLast(2) },
                        label = { Text(if (row.id in selected) "Wybrano ✓" else "Do porównania") })
                    TextButton(enabled = !busy, onClick = { delete = row }) { Text("Usuń zestaw") }
                }
                HorizontalDivider()
            }
        }
        if (visible < photos.size) TextButton(onClick = { visible += 4 }, modifier = Modifier.testTag("body_photos_more")) {
            Text("Pokaż starsze (${photos.size - visible})")
        }
        if (photos.size >= 2) Button(enabled = pair.size == 2 && !busy, onClick = { comparing = true }, modifier = Modifier.testTag("body_photos_compare")) {
            Text("Porównaj wybrane daty (${pair.size}/2)")
        }
        if (pair.size == 2) {
            OutlinedButton(enabled = !aiBusy, onClick = { aiExplicitApproval = false; aiConsent = true },
                modifier = Modifier.fillMaxWidth().testTag("body_photos_ai_compare")) {
                Text("✨ Analizuj zmiany na zdjęciach przez AI")
            }
            aiResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (!newFirst) composer()
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Jeśli stare zdjęcie jest niedostępne, wskaż je ponownie przy właściwym widoku — data i pozostałe zdjęcia zestawu zostaną zachowane.", style = MaterialTheme.typography.bodySmall)
    }
    cameraAngle?.let { name ->
        val angle = BodyPhotoAngle.valueOf(name)
        val id = cameraTarget
        BodyPhotoCaptureDialog(angle, onCaptured = { uri ->
            cameraAngle = null; cameraTarget = null
            assign(uri, angle, id)
        }, onDismiss = { cameraAngle = null; cameraTarget = null })
    }
    if (comparing && pair.size == 2) {
        BodyPhotoViewer("Porównanie sylwetki", onClose = { comparing = false }) {
            BodyPhotoComparison(pair) { uri, label -> preview = uri to label }
        }
    }
    if (aiConsent && pair.size == 2) AlertDialog(
        onDismissRequest = { if (!aiBusy) { aiConsent = false; aiExplicitApproval = false } },
        title = { Text("Zgoda na analizę zdjęć przez Gemini") },
        text = { Column {
            Text("Wybrane zdjęcia przód/bok/tył zostaną przesłane do Google Gemini tylko dla tej analizy. To wrażliwe zdjęcia sylwetki. Zwykłe porównanie zdjęć pozostaje lokalne. Maska podglądu ani ręczne dopasowanie nie zmieniają zapisanych zdjęć wysyłanych do AI.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = aiExplicitApproval, onCheckedChange = { aiExplicitApproval = it })
                Text("Zgadzam się na jednorazowe wysłanie wybranych zdjęć do Gemini")
            }
        } },
        confirmButton = { TextButton(enabled = !aiBusy && aiExplicitApproval, onClick = {
            aiConsent = false; aiExplicitApproval = false; aiBusy = true; aiResult = null
            val selectedPair = pair.toList()
            aiScope.launch {
                val result = runCatching {
                    val image = withContext(Dispatchers.IO) {
                        bodyPhotoComparisonJpeg(context, selectedPair)
                    }
                    callGemini(
                        prompt = "Cel: porównaj ZMIANY W SYLWETCE pomiędzy ${selectedPair[0].date} (lewa kolumna) a ${selectedPair[1].date} (prawa kolumna). Wiersze od góry: przód, bok, tył. To zdjęcia tej samej osoby w różnych terminach. Opisz przede wszystkim dostrzegalne zmiany kształtu i obrysu sylwetki w okolicy talii, brzucha, bioder, pleców, ramion i nóg, ale tylko tam, gdzie są rzeczywiście widoczne. Podziel wynik na: 1. Co się zmieniło, 2. Co wygląda podobnie, 3. Co trudno ocenić. Nie oceniaj jakości fotografii; różnice oświetlenia, pozy lub kadru wspomnij tylko wtedy, gdy utrudniają wiarygodne porównanie. Nie wyciągaj wniosków o zdrowiu, masie, procentowej zawartości tłuszczu ani przyroście mięśni na podstawie samego wyglądu. Nie dopowiadaj zmian, jeśli ich nie widać. Pisz po polsku, rzeczowo i życzliwie.",
                        systemPrompt = "Analizuj obrazy neutralnie i ostrożnie. Nie diagnozuj i nie przypisuj cech zdrowotnych ani wagi na podstawie wyglądu.",
                        imageJpegBase64 = image
                    )
                }
                aiResult = result.fold(
                    onSuccess = { it.getOrElse { error -> "Analiza nie powiodła się: ${error.message ?: "sprawdź ustawienia Gemini"}" } },
                    onFailure = { "Analiza nie powiodła się: ${it.message ?: "sprawdź ustawienia Gemini"}" })
                aiBusy = false
            }
        }) { Text("Wyślij wybrane zdjęcia") } },
        dismissButton = { TextButton(onClick = { aiConsent = false; aiExplicitApproval = false }) { Text("Anuluj") } }
    )
    preview?.let { (uri, title) ->
        BodyPhotoViewer(title, onClose = { preview = null }) {
            BodyPhotoTile(uri, title, Modifier.fillMaxWidth().height(480.dp), fit = true) {}
        }
    }
    delete?.let { row -> AlertDialog(onDismissRequest = { if (!busy) delete = null },
        title = { Text("Usunąć zestaw z ${row.date}?") },
        text = { Text("Zestaw zniknie z historii aplikacji. Oryginalne zdjęcia w galerii telefonu pozostaną.") },
        confirmButton = { TextButton(enabled = !busy, onClick = {
            busy = true
            onDelete(row.id) { error -> busy = false; message = error ?: "Zestaw usunięty."; if (error == null) { selected = selected - row.id; comparing = false; delete = null } }
        }) { Text("Usuń") } },
        dismissButton = { TextButton(enabled = !busy, onClick = { delete = null }) { Text("Anuluj") } }) }
}

@Composable
private fun BodyPhotoViewer(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onClose) { Text("Zamknij") }
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun BodyPhotoTile(uri: String, label: String, modifier: Modifier, enabled: Boolean = true, fit: Boolean = false, onClick: () -> Unit) {
    var failed by remember(uri) { mutableStateOf(false) }
    var loading by remember(uri) { mutableStateOf(uri.isNotBlank()) }
    Box(modifier.background(MutedSurface2).clickable(enabled = enabled && (uri.isBlank() || !failed)) { onClick() }, contentAlignment = Alignment.Center) {
        if (uri.isNotBlank()) AsyncImage(model = uri, contentDescription = label, modifier = Modifier.fillMaxSize(),
            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            onSuccess = { failed = false; loading = false }, onError = { failed = true; loading = false })
        if (uri.isBlank() || failed) Text(if (failed) "Zdjęcie niedostępne" else "Brak zdjęcia", Modifier.padding(6.dp), style = MaterialTheme.typography.labelSmall)
        if (loading) CircularProgressIndicator(Modifier.size(24.dp))
    }
}

/** Builds one bounded JPEG only after explicit user consent; never saves or uploads by itself. */
private fun bodyPhotoComparisonJpeg(context: android.content.Context, pair: List<BodyPhotoEntity>): String {
    require(pair.size == 2)
    val width = 900
    val height = 1350
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    val canvas = Canvas(output)
    canvas.drawColor(AndroidColor.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    BodyPhotoAngle.entries.forEachIndexed { row, angle ->
        pair.forEachIndexed { col, set ->
            val uri = set.photo(angle)
            if (uri.isNotBlank()) {
                val bitmap = context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = 4 })
                }
                if (bitmap != null) {
                    val cell = android.graphics.Rect(col * 450, row * 450, (col + 1) * 450, (row + 1) * 450)
                    val scale = minOf(cell.width().toFloat() / bitmap.width, cell.height().toFloat() / bitmap.height)
                    val w = bitmap.width * scale; val h = bitmap.height * scale
                    val fitted = android.graphics.RectF(cell.centerX() - w / 2, cell.centerY() - h / 2,
                        cell.centerX() + w / 2, cell.centerY() + h / 2)
                    canvas.drawBitmap(bitmap, null, fitted, paint)
                    bitmap.recycle()
                }
            }
        }
    }
    val bytes = ByteArrayOutputStream()
    output.compress(Bitmap.CompressFormat.JPEG, 75, bytes)
    output.recycle()
    return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
}
