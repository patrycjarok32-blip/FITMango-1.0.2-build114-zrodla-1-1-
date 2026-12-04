package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.ActivityRecoverySupport
import com.example.viewmodel.PlannedActivityMatching
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportSessionPresentation
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    var chosenId by rememberSaveable { mutableStateOf<String?>(null) }
    val linked = remember(records, data) { records.associate { it.id to PlannedActivityMatching.planForRecord(it, data) } }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("sport_recorded_today"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aktywności z zegarka i dziennika", style = MaterialTheme.typography.titleSmall)
            val minutes = records.sumOf {
                Duration.between(Instant.parse(it.start), Instant.parse(it.end)).toMinutes().coerceAtLeast(0)
            }
            Text("${records.size} aktywności • $minutes min", style = MaterialTheme.typography.bodyMedium)
            records.forEach { record ->
                val manual = ActivityRecoverySupport.manual(record)
                val plan = linked[record.id]
                val category = when {
                    manual -> "Wpis ręczny"
                    PlannedActivityMatching.isRunRecording(record) -> "Bieg z zegarka"
                    else -> "Z zegarka"
                }
                if (record != records.first()) HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (plan != null) Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                    else if (!manual) Icon(Icons.Outlined.Watch, contentDescription = null)
                    Text(category, style = MaterialTheme.typography.labelLarge)
                }
                Text(SportSessionPresentation.label(record), style = MaterialTheme.typography.bodyLarge)
                val formatter = DateTimeFormatter.ofPattern("HH:mm")
                val start = Instant.parse(record.start)
                val end = Instant.parse(record.end)
                val time = start.atZone(ZoneId.systemDefault()).format(formatter)
                val summary = listOfNotNull(time, "${Duration.between(start, end).toMinutes()} min",
                    record.distanceKm?.let { String.format(Locale.getDefault(), "%.2f km", it) },
                    record.activeKcal?.let { String.format(Locale.getDefault(), "%.0f kcal aktywnych", it) },
                    record.source.takeIf { it.isNotBlank() && !manual })
                Text(summary.joinToString(" • "), style = MaterialTheme.typography.bodySmall)
                if (plan != null) {
                    Text("Zaliczono: ${plan.title}", style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.testTag("sport_watch_linked_${record.id}"))
                } else {
                    Text("Niepowiązana z planem", style = MaterialTheme.typography.labelMedium)
                    TextButton(enabled = !busy, onClick = { pendingId = record.id; chosenId = null },
                        modifier = Modifier.testTag("sport_watch_link_${record.id}")) {
                        Text("Połącz z sesją")
                    }
                }
            }
        }
    }
    val pending = records.firstOrNull { it.id == pendingId } ?: return
    val options = remember(pending, data, workouts) { PlannedActivityMatching.linkOptions(pending, data, workouts) }
    fun close() { pendingId = null; chosenId = null }
    AlertDialog(
        onDismissRequest = ::close,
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
                    close()
                }, modifier = Modifier.testTag("sport_watch_confirm")) { Text("Potwierdź") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text(if (options.isEmpty()) "Zamknij" else "Anuluj") } },
    )
}
