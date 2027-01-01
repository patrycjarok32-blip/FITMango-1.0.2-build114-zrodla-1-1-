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
import com.example.viewmodel.SportPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Import a real treadmill schedule, rather than another video playlist. */
@Composable
internal fun InstagramTreadmillImportCard(day: LocalDate, busy: Boolean,
    onSave: (String, Int, String, () -> Unit) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("Bieżnia – schemat z rolki") }
    var raw by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var reviewed by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            reading = true
            reviewed = false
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
            OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()
                .testTag("instagram_treadmill_expand")) {
                Text(if (expanded) "Zwiń import schematu" else "📷 Import schematu z Instagrama")
            }
            notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (expanded) {
                Text("Bieżnia • etapy z opisu rolki", style = MaterialTheme.typography.titleMedium)
                Text("Wklej opis albo wybierz 1–6 zrzutów jednej rolki. Odczyt tekstu odbywa się w telefonie. Sam link nie pozwala odczytać ukrytego opisu ani filmu.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !reading && !busy, onClick = { picker.launch("image/*") },
                    modifier = Modifier.testTag("instagram_treadmill_screenshots")) {
                    Text(if (reading) "Odczytuję…" else "Wybierz zrzuty ekranu")
                }
                OutlinedTextField(title, { title = it.take(120) }, label = { Text("Nazwa schematu") },
                    modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_title"))
                OutlinedTextField(link, { link = it.take(500) }, label = { Text("Link do rolki (opcjonalnie)") },
                    modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_link"))
                OutlinedTextField(raw, { raw = it.take(InstagramTreadmillImport.maxText); reviewed = false; notice = null },
                    label = { Text("Opis lub odczytany tekst • możesz poprawić") },
                    modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_text"),
                    minLines = 3, maxLines = 8)
                TextButton(onClick = { raw = ""; reviewed = false; duration = ""; notice = null },
                    enabled = !reading) { Text("Wyczyść tekst") }
                Button(enabled = raw.isNotBlank() && !reading && !busy, onClick = {
                    val result = InstagramTreadmillImport.parse(raw)
                    if (duration.isBlank()) duration = result.durationHint?.toString().orEmpty()
                    reviewed = true
                }, modifier = Modifier.testTag("instagram_treadmill_preview")) { Text("Sprawdź schemat") }
                if (reviewed) {
                    val result = remember(raw) { InstagramTreadmillImport.parse(raw) }
                    val minutes = duration.toIntOrNull()
                    OutlinedTextField(duration, { duration = it.take(3) }, label = { Text("Łącznie minut (potwierdź)") },
                        modifier = Modifier.fillMaxWidth().testTag("instagram_treadmill_duration"))
                    result.stages.forEach { stage ->
                        Text(stage.line(), style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("instagram_treadmill_stage_${stage.from}"))
                    }
                    val problems = result.problems(minutes)
                    problems.forEach { Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall) }
                    if (link.isNotBlank() && InstagramTreadmillImport.sourceLink(link) == null)
                        Text("Podaj prawidłowy link https://www.instagram.com/reel/… lub usuń link.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    val scheme = InstagramTreadmillImport.scheme(result, minutes, link)
                    if (problems.isEmpty() && scheme == null && (link.isBlank() || InstagramTreadmillImport.sourceLink(link) != null))
                        Text("Schemat jest za obszerny. Skróć liczbę etapów.", color = MaterialTheme.colorScheme.error)
                    Text("Sprawdź przed zapisem. Oryginał nie jest dopasowany do Twojej formy; nie obiecuje utraty wagi. W liczniku ustawisz własne niższe limity.",
                        style = MaterialTheme.typography.bodySmall)
                    Button(enabled = scheme != null && title.isNotBlank() && !reading && !busy, onClick = {
                        if (scheme != null) onSave(title.trim(), scheme.minutes, scheme.description) {
                            notice = "Dodano schemat do planu • $day. Nie zapisano wykonanej aktywności."
                            raw = ""; reviewed = false; duration = ""; link = ""; expanded = false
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
