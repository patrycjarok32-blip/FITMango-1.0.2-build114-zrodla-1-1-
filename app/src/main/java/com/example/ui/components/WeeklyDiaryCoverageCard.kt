package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WeeklyDiaryCoverageCard(viewModel: DietaViewModel) {
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val diary = viewModel.healthConnect.weeklyEnergy
    val approvals by diary.confirmations.collectAsStateWithLifecycle()
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val today = remember(date) { LocalDate.parse(date) }
    val breaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val paused = remember(breaks, today) { DietBreak.pausedDays(breaks, today.minusDays(7), 7) }
    val rows by produceState<List<DiaryCoverageRow>?>(null, today, days, approvals, paused) {
        value = withContext(Dispatchers.Default) { DiaryCoverageSupport.completedWeek(today, days, approvals) }
    }
    val ready = rows ?: return
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val feedback = rememberDayApprovalFeedback(viewModel)
    val pausedNow = breaks.any { today in it }
    WeeklyDiaryCoverage(ready, paused = paused, approvalPaused = pausedNow, onReview = {
        if (!feedback.saving) { pending = it.toString(); feedback.clearError() }
    })
    feedback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    DayApprovalSummary(feedback)
    val selection = ready.firstOrNull { !pausedNow && it.date !in paused && it.date.toString() == pending && it.day != null }
    selection?.let { row ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Zatwierdzić zapis dnia?") },
            text = { Text("${row.date}: potwierdź, że wszystkie zjedzone posiłki są zapisane. Nie potrzeba danych o spalaniu.") },
            confirmButton = { TextButton(onClick = {
                row.day?.let(feedback::approve)
                pending = null
            }) { Text("Zatwierdź dzień") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
internal fun WeeklyDiaryCoverage(rows: List<DiaryCoverageRow>, onReview: (LocalDate) -> Unit) =
    WeeklyDiaryCoverage(rows, emptySet(), false, onReview)

@Composable
internal fun WeeklyDiaryCoverage(rows: List<DiaryCoverageRow>, paused: Set<LocalDate>, approvalPaused: Boolean, onReview: (LocalDate) -> Unit) {
    var showDays by rememberSaveable { mutableStateOf(false) }
    if (rows.isEmpty()) return
    val format = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
    fun dateLabel(date: LocalDate) = date.format(format)
    val count = rows.count { it.date !in paused && it.status == DiaryCoverageStatus.APPROVED }
    val eligible = rows.count { it.date !in paused }
    OutlinedCard(Modifier.fillMaxWidth().testTag("live_weekly_diary")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Aktualny dziennik: $count/$eligible zatwierdzonych dni", style = MaterialTheme.typography.titleMedium)
            Text("${dateLabel(rows.first().date)} – ${dateLabel(rows.last().date)} • bez dzisiejszego dnia",
                style = MaterialTheme.typography.bodySmall)
            if (eligible < rows.size) Text("Dni przerwy nie są brakami w dzienniku.", style = MaterialTheme.typography.bodySmall)
            Text(if (approvalPaused) "Przerwa od diety • nie musisz zatwierdzać dni."
                else "Licznik odświeża się po zatwierdzeniu. Aby odświeżyć wnioski AI, przygotuj analizę ponownie.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { showDays = !showDays }) {
                Text(if (showDays) "Ukryj daty" else "Sprawdź, które dni się liczą")
            }
            if (showDays) rows.forEach { row ->
                if (row.date in paused) {
                    Text(dateLabel(row.date) + " • Przerwa od diety", style = MaterialTheme.typography.bodyMedium)
                    return@forEach
                }
                Text(dateLabel(row.date) + " • " + when (row.status) {
                    DiaryCoverageStatus.APPROVED ->
                        if (row.day?.nutritionComplete == false) "Zatwierdzony (wartości szacunkowe)" else "Zatwierdzony"
                    DiaryCoverageStatus.CHANGED -> "Zapis zmieniony po zatwierdzeniu"
                    DiaryCoverageStatus.PENDING -> "Posiłki zapisane, dzień niezatwierdzony"
                    DiaryCoverageStatus.NO_MEALS -> "Brak zapisanych zjedzonych posiłków"
                }, style = MaterialTheme.typography.bodyMedium)
                if (!approvalPaused && (row.status == DiaryCoverageStatus.CHANGED || row.status == DiaryCoverageStatus.PENDING)) {
                    TextButton(onClick = { onReview(row.date) }) {
                        Text("Zatwierdź ${dateLabel(row.date)}")
                    }
                }
            }
        }
    }
}
