package com.example.ui.components

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.TreadmillTimer
import com.example.viewmodel.InstagramTreadmillImport
import com.example.viewmodel.InstagramWorkoutImport
import com.example.viewmodel.InstagramWorkoutCaption
import com.example.viewmodel.SportPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One distinct reel at a time, with type-specific editable previews. */
@Composable
internal fun InstagramTreadmillImportCard(day: LocalDate, busy: Boolean,
    fetchCaption: suspend (String) -> String? = InstagramWorkoutCaption::fetch,
    onSave: (InstagramWorkoutImport.Draft, () -> Unit) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var kindName by rememberSaveable { mutableStateOf(InstagramWorkoutImport.Kind.TREADMILL.name) }
    val kind = InstagramWorkoutImport.Kind.valueOf(kindName)
    var title by rememberSaveable { mutableStateOf(InstagramWorkoutImport.Kind.TREADMILL.defaultTitle) }
    var raw by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("") }
    var fallbackRest by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var reviewed by rememberSaveable { mutableStateOf(false) }
    var oneSource by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    var readerUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var captionSource by rememberSaveable { mutableStateOf<String?>(null) }
    var captionUnavailable by rememberSaveable { mutableStateOf(false) }
    val validLink = remember(link) { InstagramWorkoutImport.source("", link).link }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun reviewCaption(caption: String, source: String) {
        raw = caption
        captionSource = source
        duration = if (kind == InstagramWorkoutImport.Kind.TREADMILL) {
            val parsed = InstagramTreadmillImport.parse(caption)
            (parsed.durationHint ?: parsed.stages.lastOrNull()?.to?.takeIf { parsed.issues.isEmpty() })?.toString().orEmpty()
        } else ""
        reviewed = true
        oneSource = false
        captionUnavailable = false
        notice = "Pobrano opis. Sprawdź, czy wszystkie etapy i wartości są zgodne z rolką."
    }
    readerUrl?.let { page ->
        InstagramCaptionReader(page, onDismiss = { readerUrl = null }, onCaption = { caption ->
            readerUrl = null
            if (validLink != null && InstagramWorkoutCaption.samePost(page, validLink))
                reviewCaption(caption, page)
        }, workout = true)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            reading = true
            reviewed = false
            oneSource = false
            notice = null
            scope.launch {
                try {
                    val text = InstagramTreadmillImport.readScreenshots(context, uris)
                    val combined = if (raw.isBlank()) text else "$raw\n---\n$text"
                    require(combined.length <= InstagramTreadmillImport.maxText) { "Wklej tylko potrzebne fragmenty tekstu." }
                    raw = combined
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notice = e.message ?: "Nie udało się odczytać zrzutów. Wklej opis ręcznie."
                } finally { reading = false }
            }
        }
    }
    Card(Modifier.fillMaxWidth().testTag("instagram_treadmill_import")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedButton(enabled = !reading && !busy, onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()
                .testTag("instagram_treadmill_expand")) {
                Text(if (expanded) "Zwiń import schematu" else "📷 Import schematu z Instagrama")
            }
            notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (expanded) {
                Text("Dowolna rolka • wybierz rodzaj treningu", style = MaterialTheme.typography.titleMedium)
                InstagramWorkoutImport.Kind.entries.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { option ->
                            FilterChip(selected = option == kind, enabled = !reading && !busy, onClick = {
                                if (title == kind.defaultTitle) title = option.defaultTitle
                                kindName = option.name; reviewed = false; oneSource = false
                            }, label = { Text(option.label) }, modifier = Modifier.weight(1f)
                                .testTag("instagram_workout_kind_${option.name}"))
                        }
                    }
                }
                Text("Wklej link, opis lub wybierz 1–6 zrzutów jednej rolki. Każdą inną rolkę dodaj osobno — możesz mieć wiele treningów tego samego dnia.",
                    style = MaterialTheme.typography.bodySmall)
                Text(when (kind) {
                    InstagramWorkoutImport.Kind.TREADMILL -> "Format: Minuty 1–5, nachylenie 0–3%, prędkość 3–4 km/h."
                    InstagramWorkoutImport.Kind.STRENGTH -> "Format: Przysiady – 3 × 12, przerwa 60 s. Każde ćwiczenie w osobnym wierszu."
                    else -> "Format: Minuty 1–5 — rozgrzewka albo Pajacyki – 30 s. Każda runda i etap w osobnym wierszu."
                }, style = MaterialTheme.typography.bodySmall)
                Text("Z linku pobieramy dostępny opis. Jeśli parametry są wyłącznie na filmie, wybierz zrzuty ekranu. Nie zgadujemy brakujących liczb.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !reading && !busy, onClick = { picker.launch("image/*") },
                    modifier = Modifier.testTag("instagram_treadmill_screenshots")) {
                    Text(if (reading) "Odczytuję…" else "Wybierz zrzuty ekranu")
                }
                OutlinedTextField(title, { title = it.take(120) }, label = { Text("Nazwa schematu") },
                    modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_title"))
                OutlinedTextField(link, { entered ->
                    link = entered.take(500)
                    val oldSource = captionSource
                    if (oldSource != null && !InstagramWorkoutCaption.samePost(oldSource, link)) {
                        raw = ""; captionSource = null; duration = ""; fallbackRest = ""
                    }
                    reviewed = false; oneSource = false; notice = null; captionUnavailable = false
                }, enabled = !reading && !busy, label = { Text("Link do jednej rolki (opcjonalnie)") },
                    modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_link"))
                if (link.isNotBlank() && validLink == null)
                    Text("Wklej prawidłowy pełny link do rolki z Instagrama.", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                if (captionUnavailable && validLink != null)
                    OutlinedButton(enabled = !reading && !busy, onClick = { readerUrl = validLink },
                        modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_reader")) { Text("Otwórz rolkę i pobierz opis") }
                OutlinedTextField(raw, { raw = it.take(InstagramTreadmillImport.maxText); reviewed = false; oneSource = false; notice = null },
                    enabled = !reading && !busy, label = { Text("Opis lub odczytany tekst • możesz poprawić") },
                    modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_text"),
                    minLines = 3, maxLines = 8)
                TextButton(onClick = { raw = ""; link = ""; reviewed = false; oneSource = false; duration = ""; fallbackRest = ""; notice = null; captionSource = null; captionUnavailable = false },
                    enabled = !reading && !busy) { Text("Wyczyść i rozpocznij nowy import") }
                Button(enabled = (raw.isNotBlank() || validLink != null) && !reading && !busy, onClick = {
                    if (raw.isNotBlank()) {
                        if (kind == InstagramWorkoutImport.Kind.TREADMILL && duration.isBlank())
                            duration = InstagramTreadmillImport.parse(raw).durationHint?.toString().orEmpty()
                        reviewed = true; oneSource = false
                    } else if (validLink != null) {
                        val requested = validLink
                        reading = true; notice = null; captionUnavailable = false
                        scope.launch {
                            try {
                                val caption = fetchCaption(requested)?.let(InstagramWorkoutCaption::clean)
                                if (caption != null) reviewCaption(caption, requested)
                                else {
                                    captionUnavailable = true
                                    notice = "Instagram nie udostępnił opisu z parametrami. Otwórz rolkę i pobierz opis lub użyj zrzutów, jeśli tekst jest tylko na filmie."
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) {
                                captionUnavailable = true
                                notice = "Nie udało się pobrać publicznego opisu. Otwórz rolkę i pobierz opis lub wybierz zrzuty."
                            } finally { reading = false }
                        }
                    }
                }, modifier = Modifier.testTag("instagram_treadmill_preview")) {
                    Text(if (reading) "Odczytuję…" else if (raw.isBlank() && validLink != null) "Pobierz z linku" else "Sprawdź schemat")
                }
                if (reviewed) {
                    val source = remember(raw, link) { InstagramWorkoutImport.source(raw, link) }
                    source.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    source.link?.let { Text("Źródło: $it", style = MaterialTheme.typography.bodySmall) }
                    var draft: InstagramWorkoutImport.Draft? = null
                    val problems: List<String>
                    when (kind) {
                        InstagramWorkoutImport.Kind.TREADMILL -> {
                            val result = remember(raw) { InstagramTreadmillImport.parse(raw) }
                            val minutes = duration.toIntOrNull()
                            OutlinedTextField(duration, { duration = it.take(3) }, label = { Text("Łącznie minut (potwierdź)") },
                                modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_duration"))
                            result.stages.forEach { stage ->
                                Text(stage.line(), style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("instagram_treadmill_stage_${stage.from}"))
                            }
                            problems = result.problems(minutes)
                            if (source.error == null) {
                                draft = InstagramTreadmillImport.scheme(result, minutes, source.link.orEmpty())
                                    ?.let { InstagramWorkoutImport.treadmill(title, it) }
                            }
                            Text("Licznik bieżni pozwoli wybrać własne niższe limity.", style = MaterialTheme.typography.bodySmall)
                        }
                        InstagramWorkoutImport.Kind.STRENGTH -> {
                            val result = remember(raw) { InstagramWorkoutImport.strength(raw) }
                            result.rows.forEachIndexed { index, row ->
                                Text(row.line(), style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("instagram_strength_row_$index"))
                            }
                            if (result.rows.any { it.restSeconds == null }) {
                                OutlinedTextField(fallbackRest, { fallbackRest = it.take(4) },
                                    label = { Text("Twoja przerwa, gdy nie podano (s)") },
                                    modifier = Modifier.fillMaxWidth().testTag("instagram_strength_rest"))
                            }
                            val pause = fallbackRest.toIntOrNull()
                            problems = result.problems(pause)
                            draft = InstagramWorkoutImport.strengthDraft(title, result, pause, source)
                            Text("Zapisze trening siłowy z seriami do śledzenia w FITMango.", style = MaterialTheme.typography.bodySmall)
                        }
                        else -> {
                            val result = remember(raw) { InstagramWorkoutImport.timed(raw) }
                            result.rows.forEachIndexed { index, row ->
                                Text(row.line(), style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("instagram_timed_row_$index"))
                            }
                            Text("Łącznie: ${result.seconds / 60} min ${result.seconds % 60} s", style = MaterialTheme.typography.bodySmall)
                            problems = result.issues
                            draft = InstagramWorkoutImport.timedDraft(title, kind, result, source)
                            Text("Zapisze kolejność i czas etapów bez wymyślania prędkości lub dystansu.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    problems.forEach { Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall) }
                    if (problems.isEmpty() && source.error == null && draft == null)
                        Text("Sprawdź nazwę lub skróć liczbę etapów.", color = MaterialTheme.colorScheme.error)
                    Text("Sprawdź wartości. Oryginał nie jest dopasowany do Twojej formy; możesz zmniejszyć wysiłek albo pominąć ćwiczenie.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = oneSource, onCheckedChange = { oneSource = it },
                            modifier = Modifier.testTag("instagram_workout_one_source"))
                        Text("Potwierdzam: opis i zrzuty dotyczą jednej rolki; sprawdziłam schemat.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    val ready = draft
                    Button(enabled = ready != null && oneSource && !reading && !busy, onClick = {
                        if (ready != null) onSave(ready) {
                            notice = "Dodano schemat do planu • $day. Możesz dodać następną rolkę. Nie zapisano wykonanej aktywności."
                            raw = ""; reviewed = false; oneSource = false; duration = ""; fallbackRest = ""; link = ""
                            title = kind.defaultTitle; expanded = false; captionSource = null; captionUnavailable = false
                        }
                    }, modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_save")) { Text("Dodaj do planu • $day") }
                }
            }
        }
    }
}

@Composable
internal fun ImportedTreadmillTimer(plan: SportPlan) {
    val scheme = remember(plan.description, plan.targetMinutes, plan.category, plan.rest) {
        InstagramTreadmillImport.fromPlan(plan)
    } ?: return
    if (plan.sessionId.isBlank()) return
    val id = "reel-scheme:${plan.sessionId}"
    val current = TreadmillTimer.session
    val own = current?.takeIf { it.workoutId == id }
    val other = current?.takeIf { it.workoutId != id && it.elapsed(SystemClock.elapsedRealtime()) < it.plan.durationMillis }
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    var incline by rememberSaveable(id) { mutableIntStateOf(3) }
    var speed by rememberSaveable(id) { mutableStateOf("4,5") }
    val speedValue = speed.replace(',', '.').toDoubleOrNull()
    val valid = speedValue != null && speedValue.isFinite() && speedValue in 0.5..12.0
    Card(Modifier.fillMaxWidth().testTag("imported_treadmill_timer")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Schemat bieżni • ${scheme.minutes} min", style = MaterialTheme.typography.titleMedium)
            if (other != null) {
                Text("Inny licznik bieżni jest aktywny. Zakończ go przed rozpoczęciem nowego.")
            } else {
                OutlinedButton(onClick = { expanded = !expanded }, enabled = own == null) {
                    Text(if (expanded || own != null) "Licznik schematu" else "Pokaż licznik i limity")
                }
                if (expanded || own != null) {
                    Text("Ustawienia są prowadzeniem orientacyjnym, nie pomiarem ani automatycznym sterowaniem. Zacznij spokojnie, zwolnij lub przerwij, jeśli czujesz dyskomfort.",
                        style = MaterialTheme.typography.bodySmall)
                    if (own == null) {
                        Text("Maksymalne nachylenie: $incline%")
                        Slider(incline.toFloat(), { incline = it.toInt() }, valueRange = 0f..12f, steps = 11,
                            modifier = Modifier.testTag("imported_treadmill_cap"))
                        OutlinedTextField(speed, { speed = it.take(5) }, label = { Text("Maksymalna prędkość (km/h)") },
                            isError = !valid, modifier = Modifier.fillMaxWidth().testTag("imported_treadmill_speed_cap"))
                        Text("Licznik używa niższego końca zakresów, ograniczonego Twoimi limitami. Początek i koniec spokojne.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (valid || own != null) TreadmillTimerControls(id, own?.plan ?: scheme.timerPlan(incline, speedValue ?: 4.5),
                        onEnd = { expanded = false })
                }
            }
        }
    }
}
