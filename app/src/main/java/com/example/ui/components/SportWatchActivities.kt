package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.PlannedActivityMatching
import com.example.viewmodel.SportPlan
import com.example.viewmodel.ActivityRecoverySupport
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportSessionPresentation
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.Duration
import java.time.Instant

/** Health Connect is a read-only source. Choosing a session updates only the local plan link. */
@Composable
internal fun SportWatchActivities(
    records: List<SportSession>,
    data: SportsData,
    workouts: List<WorkoutSession>,
    busy: Boolean,
    onUnlink: ((String) -> Unit)? = null,
    compact: Boolean = false,
    onLink: (String, String) -> Unit,
) {
    if (records.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(true) }
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var newRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    var newPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    val linked = remember(records, data, workouts) { records.associate { it.id to PlannedActivityMatching.targetForRecord(it, data, workouts) } }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("sport_recorded_today"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            val minutes = records.sumOf {
                Duration.between(Instant.parse(it.start), Instant.parse(it.end)).toMinutes().coerceAtLeast(0)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SportBadge(SportGlyph.WATCH, diameter = if (compact) 30.dp else 38.dp, modifier = Modifier.testTag("sport_watch_header_glyph"))
                Column(Modifier.weight(1f)) {
                    Text(if (records.any(ActivityRecoverySupport::manual)) "Aktywności z zegarka i dziennika" else "Aktywności z zegarka",
                        style = MaterialTheme.typography.titleSmall)
                    Text("${records.size} aktywności • $minutes min", style = MaterialTheme.typography.bodyMedium)
                }
                if (compact) TextButton(onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("sport_recorded_toggle")) {
                    Text(if (expanded) "Zwiń" else "Rozwiń")
                }
            }
            if (!compact || expanded) records.forEachIndexed { index, record -> key(record.id) {
                val plan = linked[record.id]
                if (index > 0) HorizontalDivider()
                SportRecordHeading(record, compact = compact)
                if (plan != null) {
                    SportPlanConfirmation(record.id, plan.title,
                        play = newRecordId == record.id && newPlanId == plan.key,
                        onPlayed = {
                            if (newRecordId == record.id && newPlanId == plan.key) {
                                newRecordId = null; newPlanId = null
                            }
                        })
                    if (plan.workoutId?.let { it in data.automaticWorkoutLinks } == true || (plan.workoutId == null &&
                            plan.key.isNotBlank() && data.linkedActivities[plan.key] == null))
                        Text("Dopasowano automatycznie", style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.testTag("sport_watch_auto_link_${record.id}"))
                    if (onUnlink != null && plan.key.isNotBlank()) {
                        TextButton(enabled = !busy, onClick = { onUnlink(plan.key) },
                            modifier = Modifier.testTag("sport_watch_undo_${record.id}")) { Text("Cofnij powiązanie") }
                    }
                } else {
                    Text("Niepowiązana z planem", style = MaterialTheme.typography.labelMedium)
                    TextButton(enabled = !busy, onClick = { pendingId = record.id },
                        modifier = Modifier.testTag("sport_watch_link_${record.id}")) {
                        Text("Połącz z sesją")
                    }
                }
            } }
        }
    }
    val pending = records.firstOrNull { it.id == pendingId } ?: return
    SportWatchLinkDialog(pending, data, workouts, busy, onClose = { pendingId = null }) { planId, recordId ->
        newRecordId = recordId
        newPlanId = planId
        onLink(planId, recordId)
    }
}

@Composable
internal fun SportWatchLinkDialog(
    pending: SportSession,
    data: SportsData,
    workouts: List<WorkoutSession>,
    busy: Boolean,
    onClose: () -> Unit,
    onLink: (String, String) -> Unit,
) {
    var chosenId by rememberSaveable(pending.id) { mutableStateOf<String?>(null) }
    val options = remember(pending, data, workouts) { PlannedActivityMatching.linkTargets(pending, data, workouts) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Połącz z sesją") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(SportSessionPresentation.label(pending))
                if (options.isEmpty()) Text("Brak pasującej sesji z tego dnia. Sprawdź zapis treningu i datę.")
                else {
                    Text("Wskaż trening z planu albo zapisany trening siłowy lub cardio wideo. Połączenie nie kopiuje aktywności ani serii.")
                    options.forEach { plan ->
                        FilterChip(selected = chosenId == plan.key, onClick = { chosenId = plan.key },
                            label = { Column {
                                Text(plan.title)
                                if (plan.saved) {
                                    val time = plan.started?.let { Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) }
                                    Text("Zapisany trening" + (time?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall)
                                }
                            } }, modifier = Modifier.testTag("sport_watch_option_${plan.key}"))
                    }
                }
            }
        },
        confirmButton = {
            if (options.isNotEmpty()) TextButton(
                enabled = !busy && options.any { it.key == chosenId },
                onClick = {
                    val selected = options.firstOrNull { it.key == chosenId } ?: return@TextButton
                    onLink(selected.key, pending.id)
                    onClose()
                }, modifier = Modifier.testTag("sport_watch_confirm")) { Text("Potwierdź") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(if (options.isEmpty()) "Zamknij" else "Anuluj") } },
    )
}

/** From the LEGS/PUSH/PULL card the user can choose the watch session directly. */
@Composable
internal fun PlanWatchLinkAction(
    plan: SportPlan, data: SportsData, workouts: List<WorkoutSession>, busy: Boolean,
    onLink: (String, String) -> Unit,
) {
    val candidates = remember(plan, data, workouts) {
        PlannedActivityMatching.watchChoices(plan, data, workouts).flatMap { record ->
            PlannedActivityMatching.linkTargets(record, data, workouts).filter { target ->
                (target.planId == plan.sessionId && plan.sessionId.isNotBlank()) ||
                    (target.workoutId != null && PlannedActivityMatching.localStrength(plan, workouts).any { it.id == target.workoutId })
            }.map { target -> record to target }
        }
    }
    var choosing by rememberSaveable(plan.date, plan.sessionId) { mutableStateOf(false) }
    var selectedRecord by rememberSaveable(plan.date, plan.sessionId) { mutableStateOf<String?>(null) }
    var selectedTarget by rememberSaveable(plan.date, plan.sessionId) { mutableStateOf<String?>(null) }
    val linked = remember(plan, data, workouts) { PlannedActivityMatching.selectedRecord(plan, data, workouts) }
    if (linked != null && !ActivityRecoverySupport.manual(linked)) {
        Text("✓ Połączono z zegarkiem", style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.testTag("sport_plan_watch_linked_${plan.sessionId}"))
    }
    if (candidates.isEmpty()) return
    TextButton(enabled = !busy, onClick = { choosing = true; selectedRecord = null; selectedTarget = null },
        modifier = Modifier.testTag("sport_plan_watch_link_${plan.sessionId}")) {
        Text("Połącz z zegarkiem")
    }
    if (choosing) {
        AlertDialog(onDismissRequest = { choosing = false },
            title = { Text("Połącz z: ${plan.title}") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Wybierz zapis z zegarka odpowiadający temu treningowi. Serii i zapisów nie kopiujemy.")
                    candidates.forEach { (record, target) ->
                        FilterChip(selected = selectedRecord == record.id && selectedTarget == target.key,
                            onClick = { selectedRecord = record.id; selectedTarget = target.key },
                            label = { Column {
                                val time = Instant.parse(record.start).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                                val mins = Duration.between(Instant.parse(record.start), Instant.parse(record.end)).toMinutes()
                                Text("${SportSessionPresentation.label(record)} · $time · $mins min")
                                target.started?.let { started ->
                                    val localTime = Instant.ofEpochMilli(started).atZone(java.time.ZoneId.systemDefault())
                                        .toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                                    Text("Zapisany trening: $localTime", style = MaterialTheme.typography.labelSmall)
                                }
                            } },
                            modifier = Modifier.testTag("sport_plan_watch_option_${record.id}_${target.key}"))
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && candidates.any { it.first.id == selectedRecord && it.second.key == selectedTarget },
                    onClick = {
                        val chosen = candidates.firstOrNull { it.first.id == selectedRecord && it.second.key == selectedTarget }
                            ?: return@TextButton
                        onLink(chosen.second.key, chosen.first.id)
                        choosing = false
                    }, modifier = Modifier.testTag("sport_plan_watch_confirm")) { Text("Potwierdź") }
            },
            dismissButton = { TextButton(onClick = { choosing = false }) { Text("Anuluj") } })
    }
}
