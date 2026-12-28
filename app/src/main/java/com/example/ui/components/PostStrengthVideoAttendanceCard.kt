package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Explicit actions only. No manual exercise creation or automatic playback tracking. */
class PostStrengthVideoActions(
    val onOpened: (String, String, String) -> Unit,
    val onConfirmed: (String) -> Unit,
    val onCancel: (String) -> Unit,
    val onLink: (String, String) -> Unit,
    val onUnlink: (String) -> Unit,
)

@Composable
internal fun PostStrengthVideoAttendanceRow(row: PostStrengthVideoAttendance,
    data: SportsData, workouts: List<WorkoutSession>, busy: Boolean,
    actions: PostStrengthVideoActions) {
    val uri = LocalUriHandler.current
    var openFailed by remember(row.id) { mutableStateOf(false) }
    var choosing by rememberSaveable(row.id) { mutableStateOf(false) }
    var selectedRecord by rememberSaveable(row.id) { mutableStateOf<String?>(null) }
    val linkedId = data.linkedActivities[row.key]
    val linked = data.history.firstOrNull { it.id == linkedId }
    val candidates = remember(row, data, workouts) {
        if (!row.completed || linkedId != null) emptyList() else
            ActivityRecoverySupport.unique(data.history).filter { record ->
                PostStrengthVideoAttendanceSupport.matches(row, record) &&
                    PlannedActivityMatching.linkTargets(record, data, workouts).any { it.key == row.key }
            }.sortedWith(compareBy<SportSession> {
                kotlin.math.abs(Instant.parse(it.start).toEpochMilli() - row.openedAt)
            }.thenBy { it.start })
    }
    Column(Modifier.fillMaxWidth().testTag("post_strength_video_row_${row.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (row.completed) "✓ Cardio z YouTube ukończone" else "Rozpoczęte cardio z YouTube",
            style = MaterialTheme.typography.titleSmall)
        Text(row.title, style = MaterialTheme.typography.bodyMedium)
        if (!row.completed) {
            Text("YouTube nie potwierdza wykonania treningu. Po zakończeniu zaznacz go jako zrobiony.",
                style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy, onClick = { actions.onConfirmed(row.id) },
                modifier = Modifier.fillMaxWidth().testTag("post_strength_video_confirm")) {
                Text("Zakończyłam trening")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { openFailed = runCatching { uri.openUri(row.url) }.isFailure },
                    enabled = !busy) { Text("Wróć do filmu") }
                TextButton(onClick = { actions.onCancel(row.id) }, enabled = !busy,
                    modifier = Modifier.testTag("post_strength_video_cancel")) { Text("Anuluj") }
            }
            if (openFailed) Text("Nie udało się otworzyć YouTube.", style = MaterialTheme.typography.bodySmall)
        } else {
            if (linkedId != null) {
                Text(if (linked != null) "✓ Połączono z zegarkiem" else "Powiązanie zapisane • oczekiwanie na dane zegarka",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("post_strength_video_linked"))
                linked?.let {
                    val minutes = Duration.between(Instant.parse(it.start), Instant.parse(it.end)).toMinutes()
                    val details = listOfNotNull("$minutes min", it.activeKcal?.let { kcal -> "${kotlin.math.round(kcal).toInt()} kcal aktyw." })
                    Text(details.joinToString(" • ") + " · zegarek", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { actions.onUnlink(row.key) }, enabled = !busy) { Text("Cofnij powiązanie") }
            } else {
                Text("Zapisano wykonanie. Czas i kalorie pojawią się z zapisu zegarka; nie dodamy ich drugi raz.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !busy, onClick = { selectedRecord = null; choosing = true },
                    modifier = Modifier.testTag("post_strength_video_link")) { Text("Połącz z zegarkiem") }
            }
        }
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("Połącz cardio z zegarkiem") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (candidates.isEmpty()) Text("Brak wolnego pasującego zapisu z tego dnia. Odśwież Health Connect, gdy zegarek zakończy synchronizację.")
                else {
                    Text("Wybierz odpowiadającą aktywność. To tylko powiązanie, nie dodatkowe kalorie.")
                    candidates.forEach { record ->
                        val start = Instant.parse(record.start)
                        val time = start.atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                        val minutes = Duration.between(start, Instant.parse(record.end)).toMinutes()
                        FilterChip(selected = selectedRecord == record.id, onClick = { selectedRecord = record.id },
                            label = { Text("${SportSessionPresentation.label(record)} · $time · $minutes min") },
                            modifier = Modifier.testTag("post_strength_video_watch_${record.id}"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && candidates.any { it.id == selectedRecord }, onClick = {
                val record = candidates.firstOrNull { it.id == selectedRecord } ?: return@TextButton
                actions.onLink(row.key, record.id); choosing = false
            }, modifier = Modifier.testTag("post_strength_video_watch_confirm")) { Text("Połącz") }
        },
        dismissButton = { TextButton(onClick = { choosing = false }) { Text("Zamknij") } },
    )
}

@Composable
internal fun PostStrengthVideoAttendanceList(data: SportsData, workouts: List<WorkoutSession>,
    today: LocalDate, busy: Boolean, actions: PostStrengthVideoActions?, history: Boolean = false) {
    if (actions == null) return
    val rows = data.postStrengthVideos.filter { row ->
        val date = LocalDate.parse(row.date)
        !row.completed || if (history) date in today.minusDays(29)..today else date == today
    }.sortedByDescending { it.openedAt }
    if (rows.isEmpty()) return
    var expanded by rememberSaveable(history) { mutableStateOf(!history) }
    val shown = if (expanded) rows else rows.filterNot { it.completed }
    MangoCard(Modifier.fillMaxWidth().testTag("post_strength_video_history")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (history) TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Zwiń cardio wideo" else "Cardio wideo (${rows.size})")
            }
            shown.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider()
                if (history || row.date != today.toString()) Text(row.date, style = MaterialTheme.typography.labelSmall)
                key(row.id) { PostStrengthVideoAttendanceRow(row, data, workouts, busy, actions) }
            }
        }
    }
}
