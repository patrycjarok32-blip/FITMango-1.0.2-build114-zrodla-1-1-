package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.LocalDate

internal data class ReelLibraryActions(
    val use: (String, String, (SportPlan) -> Unit) -> Unit,
    val rename: (String, String, () -> Unit) -> Unit,
    val remove: (String, () -> Unit) -> Unit,
    val openDay: (SportPlan) -> Unit
)

/** Library is compact and independent of the dated training schedule. */
@Composable
internal fun ReelWorkoutLibraryCard(data: SportsData, day: LocalDate, busy: Boolean, actions: ReelLibraryActions,
    afterStrength: Boolean = false, recommendedIncline: Int = 3) {
    val items = data.reelLibrary
    var open by rememberSaveable(day.toString(), afterStrength) { mutableStateOf(false) }
    var picked by rememberSaveable(day.toString(), afterStrength) { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var kindFilter by rememberSaveable { mutableStateOf("Wszystkie") }
    var limit by rememberSaveable(search, kindFilter) { mutableIntStateOf(30) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var removeConfirm by rememberSaveable { mutableStateOf(false) }
    var activePlanId by rememberSaveable(day.toString(), afterStrength) { mutableStateOf<String?>(null) }
    var targetDay by rememberSaveable(day.toString()) { mutableStateOf(day.toString()) }
    val activePlan = data.plans.firstOrNull { it.sessionId == activePlanId }
    fun backToList() { picked = null; editing = false; removeConfirm = false }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { open = true; backToList() }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("reel_library_open")) {
            Text("📚 Moje treningi z rolek (${items.size})")
        }
        if (afterStrength && activePlan != null) {
            Text(activePlan.title, style = MaterialTheme.typography.titleMedium)
            key(activePlan.sessionId) { ImportedTreadmillTimer(activePlan, initiallyExpanded = true,
                initialIncline = recommendedIncline.coerceIn(1, 12)) }
            TextButton(onClick = { activePlanId = null; actions.openDay(activePlan) }) {
                Text("Otwórz w planie dnia")
            }
        }
    }
    if (!open) return
    val selected = items.firstOrNull { it.id == picked }
    val visible = items.filter { item ->
        (kindFilter == "Wszystkie" || ReelWorkoutLibrary.kind(item)?.label == kindFilter) &&
            (search.isBlank() || item.title.contains(search.trim(), ignoreCase = true))
    }
    AlertDialog(onDismissRequest = { if (!busy) open = false },
        title = { Text(if (selected == null) "Moje treningi z rolek" else selected.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selected == null) {
                    Text(if (afterStrength) "Wybierz zapisany schemat. Dodatkowy wysiłek jest opcjonalny."
                        else "Schematy pozostają w bibliotece niezależnie od kalendarza.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(search, { search = it.take(120) }, label = { Text("Szukaj treningu") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("reel_library_search"))
                    val filters = listOf("Wszystkie") + InstagramWorkoutImport.Kind.entries.map { it.label }
                    filters.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { label ->
                                FilterChip(selected = kindFilter == label, onClick = { kindFilter = label }, label = { Text(label) })
                            }
                        }
                    }
                    if (visible.isEmpty()) Text(if (items.isEmpty()) "Zaimportuj pierwszą rolkę – zapisany schemat pojawi się tutaj." else "Brak wyników.")
                    visible.take(limit).forEach { item ->
                        OutlinedCard(onClick = { picked = item.id; editing = false; removeConfirm = false },
                            modifier = Modifier.fillMaxWidth().testTag("reel_library_item_${item.id}")) {
                            Column(Modifier.padding(10.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall)
                                Text(buildString {
                                    append(ReelWorkoutLibrary.kind(item)?.label ?: item.category)
                                    item.minutes?.let { append(" • $it min") }
                                    if (item.exercises.isNotEmpty()) append(" • ${item.exercises.size} ćwiczeń")
                                }, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (visible.size > limit) TextButton(onClick = { limit += 30 }) { Text("Pokaż więcej (${visible.size - limit})") }
                } else {
                    Text(ReelWorkoutLibrary.kind(selected)?.label ?: selected.category, style = MaterialTheme.typography.labelLarge)
                    if (!afterStrength) SportCalendarDateButton(LocalDate.parse(targetDay), "Dodaj na dzień", "reel_library_calendar", enabled = !busy) {
                        targetDay = it.toString()
                    }
                    selected.description.lineSequence().drop(1).filter { it.isNotBlank() }.forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                    selected.exercises.forEach { e ->
                        Text("${e.name} · ${e.sets} × ${e.reps} · ${e.restSeconds} s", style = MaterialTheme.typography.bodySmall)
                    }
                    if (editing) {
                        OutlinedTextField(name, { name = it.take(120) }, label = { Text("Nazwa treningu") },
                            modifier = Modifier.fillMaxWidth().testTag("reel_library_name"), singleLine = true)
                        Button(enabled = !busy && name.isNotBlank(), onClick = {
                            actions.rename(selected.id, name) { editing = false }
                        }, modifier = Modifier.testTag("reel_library_save_name")) { Text("Zapisz nazwę") }
                    } else TextButton(enabled = !busy, onClick = { editing = true; name = selected.title }) { Text("Zmień nazwę") }
                    if (removeConfirm) {
                        Text("Usunąć tylko schemat z biblioteki? Wpisy w kalendarzu i historia pozostaną.")
                        TextButton(enabled = !busy, onClick = { actions.remove(selected.id) { backToList() } },
                            modifier = Modifier.testTag("reel_library_confirm_remove")) { Text("Usuń z biblioteki") }
                    } else TextButton(enabled = !busy, onClick = { removeConfirm = true }) { Text("Usuń schemat") }
                }
            }
        },
        confirmButton = {
            if (selected != null) Button(enabled = !busy && !editing && !removeConfirm,
                modifier = Modifier.testTag("reel_library_use"), onClick = {
                    actions.use(selected.id, if (afterStrength) day.toString() else targetDay) { plan ->
                        open = false
                        if (afterStrength && ReelWorkoutLibrary.kind(selected) == InstagramWorkoutImport.Kind.TREADMILL)
                            activePlanId = plan.sessionId
                        else actions.openDay(plan)
                    }
                }) { Text(if (afterStrength) "Wybierz na dziś" else "Dodaj i otwórz dzień") }
            else TextButton(onClick = { open = false }, enabled = !busy) { Text("Zamknij") }
        },
        dismissButton = {
            if (selected != null) TextButton(onClick = { backToList() }, enabled = !busy) { Text("Wróć") }
        })
}
