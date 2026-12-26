package com.example.ui.components

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.VideoChallenge
import com.example.viewmodel.VideoPlanImport
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.LocalDate

private val draftSaver = listSaver<List<VideoPlanImport.Row>, String>(
    save = { rows -> rows.flatMap { r -> listOf(r.day, r.title, r.minutes, r.category, r.url,
        r.rest.toString(), r.photo?.toString().orEmpty()) } },
    restore = { values -> values.chunked(7).filter { it.size == 7 }.map { v ->
        VideoPlanImport.Row(v[0], v[1], v[2], v[3], v[4], v[5].toBoolean(), v[6].toIntOrNull())
    } },
)
private suspend fun imageDigest(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(8192)
    var total = 0L
    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= 30L * 1024 * 1024) { "Zdjęcie przekracza 30 MB." }
            digest.update(buffer, 0, count)
        }
    }
    digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
}
private suspend fun recognizeScreenshot(context: Context, uri: Uri): String {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
    return suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizer.process(image).addOnCompleteListener { task ->
                recognizer.close()
                if (continuation.isActive) {
                    if (task.isSuccessful) continuation.resumeWith(Result.success(task.result.text))
                    else continuation.resumeWith(Result.failure(task.exception ?: IllegalStateException("Nie odczytano zdjęcia.")))
                }
            }
        } catch (e: Exception) {
            recognizer.close()
            if (continuation.isActive) continuation.resumeWith(Result.failure(e))
        }
    }
}
private fun openVideoSearch(context: Context, title: String) {
    val uri = Uri.parse("https://www.youtube.com/results").buildUpon().appendQueryParameter("search_query", title).build()
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        .onFailure { android.widget.Toast.makeText(context, "Nie udało się otworzyć YouTube.", android.widget.Toast.LENGTH_SHORT).show() }
}
private fun openVideoLink(context: Context, url: String) {
    val canonical = VideoPlanImport.canonicalUrl(url) ?: return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(canonical))) }
        .onFailure { android.widget.Toast.makeText(context, "Nie udało się otworzyć YouTube.", android.widget.Toast.LENGTH_SHORT).show() }
}

/** Import is entirely local until the user chooses to open a public link or search on YouTube. */
@Composable
internal fun VideoPlanImportCard(
    challenges: List<VideoChallenge>, today: LocalDate, busy: Boolean,
    onSave: (VideoChallenge, () -> Unit) -> Unit,
    onStart: (String, LocalDate, () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var opened by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf("7") }
    var pasted by rememberSaveable { mutableStateOf("") }
    var rows by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(emptyList<VideoPlanImport.Row>()) }
    var hashes by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var nextPhoto by rememberSaveable { mutableIntStateOf(1) }
    var reading by remember { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableIntStateOf(-1) }
    var firstPhotoDay by rememberSaveable { mutableStateOf("1") }
    var libraryOpen by rememberSaveable { mutableStateOf(false) }
    var startId by rememberSaveable { mutableStateOf("") }
    var startDate by rememberSaveable { mutableStateOf(today.toString()) }

    fun updateRow(index: Int, value: VideoPlanImport.Row) {
        rows = rows.mapIndexed { i, r -> if (index == i) value else r }
    }
    fun addRows(additions: List<VideoPlanImport.Row>) {
        val combined = (rows + additions).distinct()
        if (combined.size > 100) notice = "Import mieści 100 pozycji. Usuń część szkicu i spróbuj ponownie."
        else if (additions.isEmpty()) notice = "Nie odczytano żadnej pozycji. Możesz wkleić tekst albo dodać ją ręcznie."
        else {
            rows = combined
            val maxDay = rows.mapNotNull { it.day.toIntOrNull() }.maxOrNull() ?: 0
            if (maxDay in 1..365 && maxDay > (days.toIntOrNull() ?: 0)) days = maxDay.toString()
            notice = "Sprawdź dni, nazwy, czas i linki. Nic jeszcze nie zapisano."
        }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        reading = true
        scope.launch {
            var successful = 0
            var skipped = 0
            var failures = 0
            try {
                for (uri in uris.take(30)) {
                    try {
                        val hash = imageDigest(context, uri)
                        if (!VideoPlanImport.newPhotoDigest(hash, hashes)) { skipped++; continue }
                        val ocr = recognizeScreenshot(context, uri)
                        val candidates = VideoPlanImport.parsePhoto(ocr, nextPhoto)
                        if (candidates.isEmpty() || rows.size + candidates.size > 100) { failures++; continue }
                        addRows(candidates)
                        hashes = ArrayList(hashes + hash)
                        nextPhoto++
                        successful++
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failures++ }
                }
                notice = "Odczytano: $successful · powtórzone: $skipped · nieodczytane: ${failures + (uris.size - 30).coerceAtLeast(0)}. " +
                    "Sprawdź numer dnia, ponieważ zrzut może pokazywać kilka dni. Maksymalnie 30 zdjęć na raz."
            } finally { reading = false }
        }
    }
    MangoCard(Modifier.fillMaxWidth().testTag("video_plan_import")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { opened = !opened }, modifier = Modifier.fillMaxWidth().testTag("video_plan_import_open")) {
                Text(if (opened) "Zwiń import planów wideo" else "🎬 Importuj plan wideo")
            }
            if (opened) {
                Text("Dodaj zdjęcia planu lub wklej tekst i linki YouTube. Nie pobieramy filmów ani danych z innej aplikacji. Wklej linki do pojedynczych filmów, nie do całej playlisty.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it.take(120) }, label = { Text("Nazwa planu") },
                    singleLine = true, enabled = !reading && !busy, modifier = Modifier.fillMaxWidth().testTag("video_plan_name"))
                OutlinedTextField(days, { days = it.filter(Char::isDigit).take(3) }, label = { Text("Liczba dni planu (1–365)") },
                    singleLine = true, enabled = !reading && !busy, modifier = Modifier.fillMaxWidth().testTag("video_plan_days"))
                OutlinedButton(onClick = { photos.launch("image/*") }, enabled = !reading && !busy,
                    modifier = Modifier.fillMaxWidth().testTag("video_plan_photos")) { Text("📷 Wybierz wiele zrzutów") }
                if (reading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (rows.isEmpty()) TextButton(onClick = {
                    name = VideoPlanImport.exampleName; days = VideoPlanImport.exampleDays.toString()
                    addRows(VideoPlanImport.parseText(VideoPlanImport.exampleText))
                }, enabled = !busy && !reading, modifier = Modifier.testTag("video_plan_example")) {
                    Text("Wczytaj plan Halloween (7 dni)")
                }
                OutlinedTextField(pasted, { pasted = it.take(30000) },
                    label = { Text("Wklej linki lub plan (jeden wiersz na sesję)") },
                    placeholder = { Text("1 | Trening | 30 | Cardio | link\n2 | Odpoczynek") },
                    minLines = 2, maxLines = 6, enabled = !reading && !busy,
                    modifier = Modifier.fillMaxWidth().testTag("video_plan_text"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { addRows(VideoPlanImport.parseText(pasted)); pasted = "" },
                        enabled = pasted.isNotBlank() && !reading && !busy,
                        modifier = Modifier.weight(1f).testTag("video_plan_parse")) { Text("Dodaj z tekstu") }
                    TextButton(onClick = {
                        if (rows.size < 100) {
                            expanded = rows.size
                            rows = rows + VideoPlanImport.Row()
                        }
                    }, enabled = !reading && !busy && rows.size < 100) { Text("+ Pozycja") }
                }
                if (rows.any { it.photo != null }) {
                    Text("Opcjonalnie przypisz kolejne dni według kolejności wybranych zdjęć; potem popraw ewentualne różnice.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(firstPhotoDay, { firstPhotoDay = it.filter(Char::isDigit).take(3) },
                            label = { Text("Pierwszy dzień") }, singleLine = true,
                            modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = {
                            rows = VideoPlanImport.assignPhotoDays(rows, firstPhotoDay.toInt())
                            val maxDay = rows.mapNotNull { it.day.toIntOrNull() }.maxOrNull() ?: 0
                            if (maxDay in 1..365 && maxDay > (days.toIntOrNull() ?: 0)) days = maxDay.toString()
                        }, enabled = !busy && !reading && firstPhotoDay.toIntOrNull() in 1..365,
                            modifier = Modifier.weight(1f).testTag("video_plan_assign_days")) { Text("Przypisz dni") }
                    }
                }
                if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall)
                if (rows.isNotEmpty()) {
                    Text("Podgląd · ${rows.size} pozycji", style = MaterialTheme.typography.titleMedium)
                    rows.forEachIndexed { index, row ->
                        key(index) {
                            HorizontalDivider()
                            Text(listOfNotNull("Dzień ${row.day.ifBlank { "do sprawdzenia" }}",
                                row.photo?.let { "zdjęcie $it" },
                                if (row.rest) "Odpoczynek" else row.title.ifBlank { "Brak nazwy" },
                                if (row.rest) null else row.minutes.takeIf(String::isNotBlank)?.let { "$it min" } ?: "czas do sprawdzenia")
                                .joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag("video_plan_preview_$index"))
                            if (!row.rest) Text(if (row.url.isBlank()) "Bez linku — wyszukaj ręcznie" else
                                if (VideoPlanImport.canonicalUrl(row.url) == null) "Link nieprawidłowy" else "Link YouTube dodany",
                                style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { expanded = if (expanded == index) -1 else index },
                                    enabled = !busy && !reading, modifier = Modifier.testTag("video_plan_edit_$index")) { Text(if (expanded == index) "Zwiń" else "Edytuj") }
                                TextButton(onClick = { rows = rows.filterIndexed { i, _ -> i != index }; expanded = -1 },
                                    enabled = !busy && !reading) { Text("Usuń pozycję") }
                            }
                            if (expanded == index) {
                                OutlinedTextField(row.day, { updateRow(index, row.copy(day = it.filter(Char::isDigit).take(3))) },
                                    singleLine = true, label = { Text("Dzień planu") },
                                    modifier = Modifier.fillMaxWidth().testTag("video_plan_row_day_$index"))
                                FilterChip(selected = row.rest, onClick = { updateRow(index, row.copy(rest = !row.rest)) },
                                    label = { Text("Dzień odpoczynku") })
                                if (!row.rest) {
                                    OutlinedTextField(row.title, { updateRow(index, row.copy(title = it.take(120))) },
                                        label = { Text("Nazwa treningu") }, modifier = Modifier.fillMaxWidth())
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(row.minutes, { updateRow(index, row.copy(minutes = it.filter(Char::isDigit).take(3))) },
                                            label = { Text("Minuty") }, modifier = Modifier.weight(1f))
                                        OutlinedTextField(row.category, { updateRow(index, row.copy(category = it.take(60))) },
                                            label = { Text("Rodzaj") }, modifier = Modifier.weight(1f))
                                    }
                                    OutlinedTextField(row.url, { updateRow(index, row.copy(url = it.take(500))) },
                                        label = { Text("Link do filmu (opcjonalny)") },
                                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    TextButton(onClick = { openVideoSearch(context, row.title) }, enabled = row.title.isNotBlank()) {
                                        Text("Szukaj filmu w YouTube")
                                    }
                                }
                            }
                        }
                    }
                    val error = VideoPlanImport.error(rows, name, days.toIntOrNull())
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = {
                        val template = VideoPlanImport.create(rows, name, days.toInt())
                        onSave(template) {
                            rows = emptyList(); hashes = arrayListOf(); nextPhoto = 1; expanded = -1
                            notice = "Zapisano szablon. Wybierz datę rozpoczęcia niżej."
                            libraryOpen = true; startId = template.id; startDate = today.toString()
                        }
                    }, enabled = error == null && !busy && !reading,
                        modifier = Modifier.fillMaxWidth().testTag("video_plan_save")) { Text("Zatwierdź i zapisz plan") }
                    TextButton(onClick = { rows = emptyList(); hashes = arrayListOf(); nextPhoto = 1; expanded = -1; notice = "" },
                        enabled = !busy && !reading) { Text("Odrzuć szkic") }
                }
            }
            if (challenges.isNotEmpty()) {
                TextButton(onClick = { libraryOpen = !libraryOpen }, modifier = Modifier.fillMaxWidth().testTag("video_plan_library")) {
                    Text(if (libraryOpen) "Zwiń moje plany wideo" else "Moje plany wideo (${challenges.size})")
                }
                if (libraryOpen) challenges.forEach { challenge ->
                    Text("${challenge.title} · ${challenge.days} dni",
                        style = MaterialTheme.typography.titleSmall)
                    val scheduled = challenge.startedOn.isNotBlank()
                    Text(if (scheduled) "Od ${challenge.startedOn} · ${challenge.workouts.count { it.completedAt > 0 }}/${challenge.workouts.size} ukończonych"
                        else "${challenge.workouts.size} treningów · szablon",
                        style = MaterialTheme.typography.bodySmall)
                    if (startId != challenge.id) TextButton(onClick = {
                        startId = challenge.id; startDate = today.toString()
                    }, enabled = !busy && challenge.workouts.isNotEmpty(),
                        modifier = Modifier.testTag("video_plan_start_${challenge.id}")) {
                        Text(if (scheduled) "Rozpocznij nową kopię" else "Wybierz datę rozpoczęcia")
                    }
                    if (startId == challenge.id) {
                        TextButton(onClick = {
                            val initial = runCatching { LocalDate.parse(startDate) }.getOrDefault(today)
                            DatePickerDialog(context, { _, y, m, d -> startDate = LocalDate.of(y, m + 1, d).toString() },
                                initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                        }, enabled = !busy, modifier = Modifier.testTag("video_plan_date")) { Text("Data: $startDate") }
                        val date = runCatching { LocalDate.parse(startDate) }.getOrNull()
                        Button(onClick = { if (date != null) onStart(challenge.id, date) { startId = "" } },
                            enabled = !busy && date != null && date >= today,
                            modifier = Modifier.fillMaxWidth().testTag("video_plan_confirm_start")) { Text("Dodaj do kalendarza od $startDate") }
                        TextButton(onClick = { startId = "" }, enabled = !busy) { Text("Anuluj") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/** The video plan is a separate checklist. No exercise record, calories or Health Connect session is created. */
@Composable
internal fun VideoPlanDayCard(challenges: List<VideoChallenge>, date: LocalDate, today: LocalDate, busy: Boolean,
    onToggle: (String, String) -> Unit, onSaveLink: (String, String, String, () -> Unit) -> Unit) {
    val day = remember(challenges, date) { VideoPlanImport.day(challenges, date) }
    if (day.workouts.isEmpty() && day.restPlans.isEmpty()) return
    val context = LocalContext.current
    var playing by rememberSaveable(date.toString()) { mutableStateOf("") }
    var edit by rememberSaveable(date.toString()) { mutableStateOf("") }
    var link by rememberSaveable(date.toString()) { mutableStateOf("") }
    MangoCard(Modifier.fillMaxWidth().testTag("video_plan_day_$date")) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("🎬 Treningi wideo · ${day.workouts.count { it.workout.completedAt > 0 }}/${day.workouts.size}",
                style = MaterialTheme.typography.titleMedium)
            day.restPlans.forEach { Text("${it.title}: odpoczynek w tym planie", style = MaterialTheme.typography.bodySmall) }
            day.workouts.forEach { item ->
                val c = item.challenge; val w = item.workout
                val key = "${c.id}:${w.id}"
                val url = VideoPlanImport.canonicalUrl(w.url)
                HorizontalDivider()
                Text(w.title, style = MaterialTheme.typography.titleSmall)
                Text("${c.title} · ${w.minutes} min · ${w.category}", style = MaterialTheme.typography.bodySmall)
                if (w.completedAt > 0) Text("✓ Ukończono w planie wideo", style = MaterialTheme.typography.labelMedium)
                if (url != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { playing = if (playing == key) "" else key }) {
                            Text(if (playing == key) "Ukryj film" else "▶ W FITMango")
                        }
                        TextButton(onClick = { openVideoLink(context, url) }) { Text("YouTube") }
                    }
                    if (playing == key) EmbeddedYoutubeWorkout(url, Modifier.heightIn(max = 440.dp))
                } else {
                    Text("Brak potwierdzonego linku", style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { openVideoSearch(context, w.title) }) { Text("Szukaj w YouTube") }
                        TextButton(onClick = { edit = key; link = "" }) { Text("Wklej link") }
                    }
                }
                if (edit == key) {
                    OutlinedTextField(link, { link = it.take(500) }, label = { Text("Potwierdzony link YouTube") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(onClick = { onSaveLink(c.id, w.id, link) { edit = ""; link = "" } },
                        enabled = !busy && VideoPlanImport.canonicalUrl(link) != null) { Text("Zapisz link") }
                    TextButton(onClick = { edit = ""; link = "" }) { Text("Anuluj") }
                }
                OutlinedButton(onClick = { onToggle(c.id, w.id) }, enabled = !busy && date <= today,
                    modifier = Modifier.fillMaxWidth().testTag("video_plan_complete_${w.id}")) {
                    Text(if (w.completedAt > 0) "Cofnij ukończenie" else "✓ Ukończ trening wideo")
                }
            }
            if (day.workouts.isNotEmpty()) Text("Odhaczenie dotyczy tylko planu wideo. Aktywność i kalorie pozostają z zegarka.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
