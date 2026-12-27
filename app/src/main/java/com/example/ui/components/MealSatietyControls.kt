package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.viewmodel.MealSatietyEstimate
import com.example.viewmodel.MealSatietyNote
import com.example.viewmodel.MealSatietySupport
import com.example.viewmodel.formatSatietyDuration
import com.example.viewmodel.SatietyBand
import com.example.viewmodel.SatietySummary

@Composable
internal fun MealSatietyDialog(
    mealTitle: String,
    current: MealSatietyNote?,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (SatietyBand?, Int?) -> Unit,
) {
    MangoEditSheet(
        dismissEnabled = !saving,
        onDismissRequest = onDismiss,
        title = { Text("Po jakim czasie wrócił głód?") },
        text = { MealSatietyEditor(mealTitle, current, saving, error, onDismiss, onSave) },
        confirmButton = {},
    )
}

/** The same editing controls are used in the modal and in UI interaction tests. */
@Composable
internal fun MealSatietyEditor(
    mealTitle: String,
    current: MealSatietyNote?,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (SatietyBand?, Int?) -> Unit,
) {
    val oldMinutes = current?.exactMinutes
    var exact by rememberSaveable(mealTitle, current?.band, oldMinutes) {
        mutableStateOf(current == null || oldMinutes != null)
    }
    var picked by rememberSaveable(mealTitle, current?.band, oldMinutes) { mutableStateOf(current?.band) }
    var hours by rememberSaveable(mealTitle, oldMinutes) { mutableStateOf(oldMinutes?.let { (it / 60).toString() }.orEmpty()) }
    var minutes by rememberSaveable(mealTitle, oldMinutes) { mutableStateOf(oldMinutes?.let { (it % 60).toString() }.orEmpty()) }
    val elapsed = MealSatietySupport.durationMinutes(hours, minutes)
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(mealTitle, style = MaterialTheme.typography.titleSmall)
            Text("Policz od końca posiłku do pierwszego wyraźnego głodu. Jeśli po drodze coś zjadłaś, pomiń obserwację.")
            FilterChip(selected = exact, enabled = !saving, onClick = { exact = true },
                label = { Text("Znam godziny i minuty") })
            FilterChip(selected = !exact, enabled = !saving, onClick = { exact = false },
                label = { Text("Pamiętam tylko zakres") })
            if (exact) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = hours, onValueChange = { hours = it.filter(Char::isDigit).take(2) },
                        modifier = Modifier.weight(1f).testTag("satiety_hours"), label = { Text("Godziny") },
                        singleLine = true, enabled = !saving, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = minutes, onValueChange = { minutes = it.filter(Char::isDigit).take(2) },
                        modifier = Modifier.weight(1f).testTag("satiety_minutes"), label = { Text("Minuty") },
                        singleLine = true, enabled = !saving, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                if (elapsed == null && (hours.isNotEmpty() || minutes.isNotEmpty())) {
                    Text("Podaj od 1 minuty do 24 godzin. W polu „Minuty” wpisz od 0 do 59.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            } else {
                SatietyBand.entries.forEach { band ->
                    FilterChip(
                        modifier = Modifier.fillMaxWidth().testTag("satiety_band_" + band.name),
                        selected = band == picked,
                        enabled = !saving,
                        onClick = { picked = band },
                        label = { Text(band.label) },
                    )
                }
            }
            if (current != null) {
                TextButton(enabled = !saving, onClick = { onSave(null, null) }) { Text("Usuń obserwację") }
            }
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Anuluj") }
            TextButton(
                modifier = Modifier.testTag("satiety_save"),
                enabled = !saving && (if (exact) elapsed != null else picked != null),
                onClick = {
                    if (exact) elapsed?.let { onSave(null, it) }
                    else picked?.let { onSave(it, null) }
                },
            ) { Text(if (saving) "Zapisuję…" else "Zapisz") }
        }
    }
}

@Composable
internal fun MealSatietyHint(summary: SatietySummary, modifier: Modifier = Modifier) {
    if (summary.count == 0) return
    val observedRange = summary.observedRange
    val lastExact = summary.lastExactMinutes
    val line = when {
        observedRange != null -> {
            val from = formatSatietyDuration(observedRange.first)
            val to = formatSatietyDuration(observedRange.last)
            "Po tej porcji: ${if (from == to) from else "$from – $to"} (${summary.exactCount} zapisów z minutami)."
        }
        lastExact != null -> "Ostatni zapis: głód wrócił po ${formatSatietyDuration(lastExact)}."
        summary.typical != null -> "Podobna porcja: zwykle ${summary.typical.label.lowercase()} do powrotu głodu."
        summary.count < 3 && summary.last != null -> "Ostatnio: ${summary.last.label.lowercase()} do powrotu głodu."
        else -> "Czas sytości po tej porcji był różny."
    }
    Column(modifier.testTag("satiety_hint"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Twoje obserwacje", style = MaterialTheme.typography.labelLarge)
        Text(line, style = MaterialTheme.typography.bodyMedium)
        Text("Zapisów dla tej porcji: ${summary.count}. To nie prognoza.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MealSatietyEstimateLine(
    estimate: MealSatietyEstimate?,
    modifier: Modifier = Modifier,
    glycemic: com.example.viewmodel.MealGlycemicContext.Result? = null,
    plannedTimeRange: String? = null,
    showDetails: Boolean = true,
) {
    Column(modifier.testTag("automatic_meal_satiety"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            if (estimate != null) "Szacunek z porcji: ${estimate.range}"
            else if (showDetails) "Czas sytości: nie można oszacować z danych tej porcji." else "Sytość: brak danych.",
            style = MaterialTheme.typography.labelLarge,
        )
        if (showDetails && estimate != null) {
            Text(
                "Dla tej porcji: ${estimate.calories} kcal · ${estimate.proteinGrams} g białka.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Od końca posiłku. Głód może wrócić wcześniej lub później.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showDetails && estimate != null && plannedTimeRange != null) {
            com.example.viewmodel.MealSatietyClock.plannedHungerHint(plannedTimeRange, estimate)?.let {
                Text(it, modifier = Modifier.testTag("planned_hunger_window"),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        glycemic?.let {
            MealGlycemicEstimateLine(it, showDetails = showDetails, compact = !showDetails)
            if (showDetails && it.index != null) {
                Text("IG opisuje wpływ potrawy na glukozę, nie wyznacza godziny głodu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun PlannedMealSatietySummary(
    estimate: MealSatietyEstimate?,
    scheduledTime: String,
    finishedAt: Long?,
    completed: Boolean,
    modifier: Modifier = Modifier,
) {
    val clock = com.example.viewmodel.MealSatietyClock
    val actual = if (completed && estimate != null && finishedAt != null && finishedAt > 0L)
        clock.window(finishedAt, estimate, java.time.ZoneId.systemDefault()) else null
    val planned = if (!completed && estimate != null) clock.plannedWindow(scheduledTime, estimate) else null
    val label = when {
        actual != null -> "Szacowany powrót głodu: $actual"
        planned != null -> "Głód ok. ${planned.window}, jeśli skończysz o ${planned.finish}"
        estimate != null -> "Sytość ok. ${estimate.range} od końca posiłku"
        else -> "Sytość: brak danych"
    }
    Text(label, modifier = modifier.testTag("automatic_meal_satiety"), style = MaterialTheme.typography.labelLarge)
}

@Composable
internal fun MealGlycemicEstimateLine(
    result: com.example.viewmodel.MealGlycemicContext.Result,
    modifier: Modifier = Modifier,
    showDetails: Boolean = false,
    compact: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val coverage = if (showDetails && result.index != null && !result.wholeDish) {
            result.coveragePercent?.let { " · ok. $it% węglowodanów z danymi o IG" }.orEmpty()
        } else ""
        val label = when {
            compact && result.wholeDish -> "IG: ok. ${result.index}"
            compact && result.index != null -> "IG: ok. ${result.index} (częściowy)"
            result.wholeDish -> "Szacowany IG potrawy: ok. ${result.index}"
            result.index != null -> "Szacowany IG rozpoznanej części: ok. ${result.index}$coverage"
            result.noCarbs -> if (compact) "IG: nie dotyczy." else "IG nie dotyczy: zapisane składniki nie dostarczają węglowodanów."
            compact -> "IG: brak danych do oszacowania."
            result.hints.isNotEmpty() && showDetails ->
                "IG składników: ${result.hints.joinToString("; ")}. Do oszacowania potrawy potrzebne są ilości."
            result.hints.isNotEmpty() -> "IG potrawy: brakuje ilości składników."
            else -> "IG potrawy: brak rozpoznanych składników z wartością IG."
        }
        Text(label, modifier = Modifier.testTag("meal_glycemic_context"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (showDetails && !result.wholeDish && result.missing.isNotEmpty() && !result.noCarbs) {
            val names = result.missing.take(3).joinToString()
            val more = (result.missing.size - 3).takeIf { it > 0 }?.let { " i jeszcze $it" }.orEmpty()
            Text("Brak ilości lub danych o IG: $names$more.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}



/** The clock describes the portion estimate, not a schedule for when to eat. */
@Composable
internal fun MealSatietyCountdown(
    finishedAt: Long?,
    estimate: MealSatietyEstimate?,
    now: Long,
    onSaveTime: (String, String, (Boolean, String?) -> Unit) -> Unit,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    endLabel: String = "Koniec posiłku",
) {
    val clock = com.example.viewmodel.MealSatietyClock
    var editing by rememberSaveable { mutableStateOf(false) }
    val initial = finishedAt?.let { clock.timeLabel(it, zone) }.orEmpty()
    var hour by rememberSaveable(initial) { mutableStateOf(initial.substringBefore(':')) }
    var minute by rememberSaveable(initial) { mutableStateOf(initial.substringAfter(':', "")) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by androidx.compose.runtime.remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().testTag("satiety_countdown"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (finishedAt != null) {
            Text("$endLabel: ${clock.timeLabel(finishedAt, zone)}", style = MaterialTheme.typography.bodyMedium)
            if (estimate != null) {
                Text("Głód może wrócić ok. ${clock.window(finishedAt, estimate, zone)}",
                    modifier = Modifier.testTag("actual_hunger_window"), style = MaterialTheme.typography.bodyMedium)
                clock.remaining(finishedAt, estimate, now)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!editing) {
            TextButton(onClick = { editing = true; error = null },
                modifier = Modifier.testTag("satiety_finish_edit")) {
                Text(if (finishedAt == null) "Podaj godzinę zakończenia" else "Zmień godzinę zakończenia")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(hour, { hour = it.filter { c -> c in '0'..'9' }.take(2); error = null },
                    modifier = Modifier.weight(1f).testTag("satiety_finish_hour"),
                    label = { Text("Godzina") }, singleLine = true, enabled = !saving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(minute, { minute = it.filter { c -> c in '0'..'9' }.take(2); error = null },
                    modifier = Modifier.weight(1f).testTag("satiety_finish_minute"),
                    label = { Text("Minuty") }, singleLine = true, enabled = !saving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row {
                TextButton(onClick = {
                    hour = initial.substringBefore(':'); minute = initial.substringAfter(':', "")
                    error = null; editing = false
                }, enabled = !saving) { Text("Anuluj") }
                TextButton(onClick = {
                    saving = true
                    onSaveTime(hour, minute) { ok, message ->
                        saving = false
                        if (ok) editing = false else error = message ?: "Nie udało się zapisać godziny."
                    }
                }, enabled = !saving && (hour.toIntOrNull() ?: -1) in 0..23 && (minute.toIntOrNull() ?: -1) in 0..59,
                    modifier = Modifier.testTag("satiety_finish_save")) { Text("Zapisz godzinę") }
            }
        }
    }
}

/** No countdown is recorded until the user confirms an actual finish time. */
@Composable
internal fun MealFinishConfirmation(
    mealTitle: String,
    date: java.time.LocalDate,
    today: java.time.LocalDate,
    onDismiss: () -> Unit,
    onSave: (java.time.LocalTime?, (Boolean, String?) -> Unit) -> Unit,
) {
    var hour by rememberSaveable { mutableStateOf("") }
    var minute by rememberSaveable { mutableStateOf("") }
    var saving by androidx.compose.runtime.remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val h = hour.toIntOrNull()?.takeIf { it in 0..23 }
    val m = minute.toIntOrNull()?.takeIf { it in 0..59 }
    val time = if (h != null && m != null) java.time.LocalTime.of(h, m) else null
    fun submit(selected: java.time.LocalTime?) {
        if (saving) return
        saving = true
        error = null
        onSave(selected) { ok, message ->
            saving = false
            if (ok) onDismiss() else error = message ?: "Nie udało się zapisać posiłku."
        }
    }
    MangoEditSheet(
        dismissEnabled = !saving,
        onDismissRequest = onDismiss,
        title = { Text("Kiedy skończyłaś jeść?") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$mealTitle • ${date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))}")
                Text("Szacowany czas sytości liczymy od zakończenia całego posiłku.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(hour, { hour = it.filter { c -> c in '0'..'9' }.take(2); error = null },
                        modifier = Modifier.weight(1f).testTag("confirm_eaten_hour"),
                        label = { Text("Godzina") }, singleLine = true, enabled = !saving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(minute, { minute = it.filter { c -> c in '0'..'9' }.take(2); error = null },
                        modifier = Modifier.weight(1f).testTag("confirm_eaten_minute"),
                        label = { Text("Minuty") }, singleLine = true, enabled = !saving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                if (date == today) TextButton(onClick = {
                    val now = java.time.LocalTime.now()
                    hour = now.hour.toString().padStart(2, '0')
                    minute = now.minute.toString().padStart(2, '0')
                    error = null
                }, enabled = !saving, modifier = Modifier.testTag("confirm_eaten_fill_now")) { Text("Przed chwilą") }
                TextButton(onClick = { submit(null) }, enabled = !saving,
                    modifier = Modifier.testTag("confirm_eaten_no_time")) { Text("Zapisz bez godziny") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Anuluj") } },
        confirmButton = {
            TextButton(onClick = { time?.let(::submit) }, enabled = !saving && time != null,
                modifier = Modifier.testTag("confirm_eaten_save")) { Text("Zapisz godzinę") }
        }
    )
}
