package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BodyMeasurementEntity
import com.example.data.UserProfileEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun LocalDate.phaseLabel() = format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

@Composable
internal fun ReductionPhaseCard(
    store: ReductionPhaseStore, breaks: List<DietBreak>, today: LocalDate,
    profile: UserProfileEntity?, weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>,
    onProfile: () -> Unit,
) {
    val initialPhases = remember(store) { store.read() }
    val phases by store.phases.collectAsStateWithLifecycle(initialValue = initialPhases)
    if (breaks.none { it.start <= today } && phases.isEmpty()) return
    val earliest = remember(weights, measurements) {
        (weights.mapNotNull { ReductionPhaseSupport.date(it.date) } +
            measurements.mapNotNull { ReductionPhaseSupport.date(it.date) }).minOrNull()
    }
    val periods = remember(phases, breaks, earliest, today) { ReductionPhaseSupport.periods(phases, breaks, earliest, today) }
    val eligible = ReductionPhaseSupport.eligibleBreak(phases, breaks, today)
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val all = periods.lastOrNull()?.let { DietHistoryPeriod(it.from, today, "Cała historia") }
    val period = if (selected == "all") all else periods.firstOrNull { it.from.toString() == selected } ?: periods.firstOrNull()
    var expanded by remember { mutableStateOf(false) }
    var showStart by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(eligible) { if (eligible == null) showStart = false }
    MangoCard(Modifier.fillMaxWidth().testTag("reduction_phase_card")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Okresy diety i przerw", style = MaterialTheme.typography.titleMedium)
            if (eligible != null) {
                if (showStart) {
                    ReductionPhaseStartForm(store, eligible, today, profile, weights, measurements, onProfile) {
                        showStart = false
                        selected = null
                    }
                    HorizontalDivider()
                } else {
                    Text("Przerwa zakończona. Ustal nowy punkt odniesienia i sprawdź cel kalorii.",
                        style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { showStart = true }, modifier = Modifier.fillMaxWidth().testTag("reduction_phase_start")) {
                        Text(if (profile?.goal == "Rekompozycja") "Rozpocznij nowy etap rekompozycji" else "Rozpocznij nowy etap redukcji")
                    }
                }
            }
            period?.let { current ->
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().testTag("reduction_phase_select")) {
                        Text("${current.title} · ${current.from.phaseLabel()} – ${current.through.phaseLabel()} ▾")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        periods.forEach { p ->
                            DropdownMenuItem(text = { Text("${p.title}: ${p.from.phaseLabel()} – ${p.through.phaseLabel()}") },
                                onClick = { selected = p.from.toString(); expanded = false })
                        }
                        if (all != null) DropdownMenuItem(text = { Text("Cała historia") },
                            onClick = { selected = "all"; expanded = false })
                    }
                }
                current.phase?.let { Text("Zatwierdzony cel etapu: ${it.calories} kcal", style = MaterialTheme.typography.bodySmall) }
                val summary = remember(current, weights, measurements) { ReductionPhaseSupport.summarize(current, weights, measurements) }
                PhaseMetricRow("Waga", "kg", summary.weight)
                PhaseMetricRow("Talia", "cm", summary.waist)
                PhaseMetricRow("Biodra", "cm", summary.hips)
                Text(if (current.title in listOf("Diet Break", "Cała historia")) "Tylko historia pomiarów, nie ocena efektów diety. Przerwy nie wchodzą do bieżącej analizy."
                    else if (current.phase != null) "Punkt startowy i późniejsze pomiary z tego etapu."
                    else "Zmiany z zapisanych pomiarów w tym okresie. Brak danych nie oznacza zera.",
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun PhaseMetricRow(label: String, unit: String, m: ReductionMetric) {
    fun n(value: Double): String = String.format(java.util.Locale.getDefault(), "%.1f", value)
    val line = when {
        m.first == null -> "Brak pomiaru"
        m.change == null -> "${n(m.first)} $unit · brak porównania"
        else -> "${n(m.first)} → ${n(m.last!!)} $unit (${String.format(java.util.Locale.getDefault(), "%+.1f", m.change)})"
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(line, Modifier.weight(2f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ReductionPhaseStartForm(
    store: ReductionPhaseStore, pause: DietBreak, today: LocalDate, profile: UserProfileEntity?,
    weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>, onProfile: () -> Unit, onDismiss: () -> Unit,
) {
    var startText by rememberSaveable(today) { mutableStateOf(today.toString()) }
    val start = runCatching { LocalDate.parse(startText) }.getOrNull()?.takeIf { it in pause.resumes..today }
    val points = remember(weights, measurements) { EffectsSupport.weightPoints(weights, measurements) }
    val sameDayWeight = points.firstOrNull { it.date == start?.toString() }?.kg
    val sameDay = measurements.filter { start != null && ReductionPhaseSupport.date(it.date) == start }
        .maxWithOrNull(compareBy<BodyMeasurementEntity> { it.timestamp }.thenBy { it.id })
    var weight by rememberSaveable(start, sameDayWeight) { mutableStateOf(sameDayWeight?.toString().orEmpty()) }
    var waist by rememberSaveable(start, sameDay?.waistCm) { mutableStateOf(sameDay?.waistCm?.takeIf { it > 0f }?.toString().orEmpty()) }
    var hips by rememberSaveable(start, sameDay?.hipsCm) { mutableStateOf(sameDay?.hipsCm?.takeIf { it > 0f }?.toString().orEmpty()) }
    val calories = profile?.takeIf { it.goal in listOf("Redukcja", "Rekompozycja") && it.targetCalories > 0 }?.targetCalories
    var reviewed by rememberSaveable(calories) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun number(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    val newPhase = if (start != null && calories != null && (waist.isBlank() || number(waist) != null) &&
        (hips.isBlank() || number(hips) != null)) runCatching {
        ReductionPhase(start, requireNotNull(number(weight)), number(waist), number(hips), calories, requireNotNull(profile).goal)
    }.getOrNull() else null
    // Inline in the existing scroll container: avoids a nested scrollable dialog and keeps the saved-period view accessible.
    Column(Modifier.fillMaxWidth().testTag("reduction_phase_form"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (profile?.goal == "Rekompozycja") "Nowy etap rekompozycji" else "Nowy etap redukcji",
            style = MaterialTheme.typography.titleMedium)
        Text("Data po przerwie: ${pause.resumes.phaseLabel()} – ${today.phaseLabel()}.")
        OutlinedTextField(startText, { startText = it; error = null }, label = { Text("Data rozpoczęcia (RRRR-MM-DD)") },
            singleLine = true, enabled = !saving, isError = start == null, modifier = Modifier.fillMaxWidth().testTag("reduction_phase_date"))
        OutlinedTextField(weight, { weight = it }, label = { Text("Waga początkowa (kg)") }, singleLine = true, enabled = !saving,
            modifier = Modifier.fillMaxWidth().testTag("reduction_phase_weight"))
        OutlinedTextField(waist, { waist = it }, label = { Text("Talia (cm, opcjonalnie)") }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(hips, { hips = it }, label = { Text("Biodra (cm, opcjonalnie)") }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth())
        Text("Cel kalorii: ${calories?.let { "$it kcal" } ?: "ustaw redukcję lub rekompozycję i cel w Profilu"}.")
        TextButton(enabled = !saving, onClick = { onDismiss(); onProfile() }) { Text("Przelicz lub zmień cel w Profilu") }
        Row {
            Checkbox(checked = reviewed, onCheckedChange = { reviewed = it }, enabled = calories != null && !saving,
                modifier = Modifier.testTag("reduction_phase_reviewed"))
            Text("Sprawdziłam cel i chcę go używać w nowym etapie.", modifier = Modifier.padding(top = 11.dp))
        }
        Text("Nie zmieniamy zapisanych posiłków, treningów ani pomiarów. Cel i makro pozostają takie, jak zatwierdziłaś w Profilu.", style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = !saving, onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Anuluj") }
            Button(enabled = !saving && reviewed && newPhase != null, modifier = Modifier.weight(1f).testTag("reduction_phase_confirm"), onClick = {
                val phase = newPhase ?: return@Button
                saving = true; error = null
                scope.launch {
                    try { store.start(today, phase); onDismiss() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = e.message ?: "Nie udało się zapisać etapu." }
                    finally { saving = false }
                }
            }) { Text(if (saving) "Zapisywanie…" else "Rozpocznij") }
        }
    }
}
