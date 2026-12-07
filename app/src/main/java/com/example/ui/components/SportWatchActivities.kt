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
    onLink: (String, String) -> Unit,
) {
    if (records.isEmpty()) return
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var newRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    var newPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    val linked = remember(records, data) { records.associate { it.id to PlannedActivityMatching.planForRecord(it, data) } }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("sport_recorded_today"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val minutes = records.sumOf {
                Duration.between(Instant.parse(it.start), Instant.parse(it.end)).toMinutes().coerceAtLeast(0)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SportClaySticker(SportClayArt.WATCH)
                Column(Modifier.weight(1f)) {
                    Text("Aktywności z zegarka i dziennika", style = MaterialTheme.typography.titleSmall)
                    Text("${records.size} aktywności • $minutes min", style = MaterialTheme.typography.bodyMedium)
                }
            }
            records.forEachIndexed { index, record -> key(record.id) {
                val plan = linked[record.id]
                if (index > 0) HorizontalDivider()
                SportRecordHeading(record)
                if (plan != null) {
                    SportPlanConfirmation(record.id, plan.title,
                        play = newRecordId == record.id && newPlanId == plan.sessionId,
                        onPlayed = {
                            if (newRecordId == record.id && newPlanId == plan.sessionId) {
                                newRecordId = null; newPlanId = null
                            }
                        })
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
    val options = remember(pending, data, workouts) { PlannedActivityMatching.linkOptions(pending, data, workouts) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Połącz z sesją") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(SportSessionPresentation.label(pending))
                if (options.isEmpty()) Text("Brak pasującej, niezaliczonej sesji z tego dnia.")
                else {
                    Text("Wskaż trening, który faktycznie został wykonany. Aktywność nie zostanie skopiowana.")
                    options.forEach { plan ->
                        FilterChip(selected = chosenId == plan.sessionId, onClick = { chosenId = plan.sessionId },
                            label = { Text(plan.title) }, modifier = Modifier.testTag("sport_watch_option_${plan.sessionId}"))
                    }
                }
            }
        },
        confirmButton = {
            if (options.isNotEmpty()) TextButton(
                enabled = !busy && options.any { it.sessionId == chosenId },
                onClick = {
                    val selected = options.firstOrNull { it.sessionId == chosenId } ?: return@TextButton
                    onLink(selected.sessionId, pending.id)
                    onClose()
                }, modifier = Modifier.testTag("sport_watch_confirm")) { Text("Potwierdź") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(if (options.isEmpty()) "Zamknij" else "Anuluj") } },
    )
}
