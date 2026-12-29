package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun SportWatchSyncStatus(
    data: SportsData,
    workouts: List<WorkoutSession>,
    busy: Boolean,
    showLatestRecord: Boolean = true,
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = busy,
    onLink: (String, String) -> Unit,
) {
    // Today's card only displays the last read time. Don't sort and match its
    // entire activity history just to render a timestamp.
    val sync = if (showLatestRecord) remember(data, workouts) { SportWatchSyncSupport.build(data, workouts) }
        else remember(data.updated) { SportWatchSync(SportWatchSyncSupport.lastRead(data), null, null, false) }
    val zone = ZoneId.systemDefault()
    val fmt = remember { DateTimeFormatter.ofPattern("dd.MM HH:mm") }
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    val latest = sync.latest.takeIf { showLatestRecord }
    // A tap is only a request. Play once when the exact association is in the saved data.
    var requestedLink by remember { mutableStateOf<Pair<String, String>?>(null) }
    val match = sync.target
    val playSavedLink = latest != null && match != null &&
        requestedLink == (match.key to latest.id) &&
        (data.linkedActivities[match.key] == latest.id || match.workoutId?.let { data.linkedWorkouts[it] } == latest.id)
    LaunchedEffect(busy, data.linkedActivities, data.linkedWorkouts) {
        if (!busy && !playSavedLink) requestedLink = null
    }
    val status = when {
        latest != null -> {
            val label = SportSessionPresentation.label(latest)
            val day = Instant.parse(latest.start).atZone(zone).format(DateTimeFormatter.ofPattern("dd.MM"))
            val plan = sync.target
            "$label ($day)" + if (plan == null) " · Niepowiązana z planem" else ""
        }
        sync.lastRead != null -> "Brak treningów w ostatnim odczycie."
        else -> "Nie ma jeszcze odczytu treningów."
    }
    OutlinedCard(Modifier.fillMaxWidth().testTag("sport_watch_sync_status")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(sync.lastRead?.let { "Health Connect · odczyt ${it.atZone(zone).format(fmt)}" } ?: "Health Connect",
                    style = MaterialTheme.typography.titleSmall)
                if (showLatestRecord) Text(status, style = MaterialTheme.typography.bodySmall)
                else if (sync.lastRead == null) Text("Brak czasu ostatniego odczytu", style = MaterialTheme.typography.bodySmall)
                if (latest != null && match != null) {
                    SportPlanConfirmation(latest.id, match.title, play = playSavedLink,
                        onPlayed = { requestedLink = null })
                }
            }
            if (onRefresh != null) TextButton(enabled = !busy && !refreshing, onClick = onRefresh,
                modifier = Modifier.testTag("sport_today_watch_refresh")) {
                Text(if (refreshing) "Odczyt…" else "Odśwież")
            }
            if (sync.canLink && latest != null) {
                TextButton(onClick = { pendingId = latest.id }, enabled = !busy,
                    modifier = Modifier.testTag("sport_sync_link")) { Text("Połącz") }
            }
        }
    }
    if (latest != null && pendingId == latest.id) {
        SportWatchLinkDialog(latest, data, workouts, busy, onClose = { pendingId = null }) { planId, recordId ->
            requestedLink = planId to recordId
            onLink(planId, recordId)
        }
    }
}
