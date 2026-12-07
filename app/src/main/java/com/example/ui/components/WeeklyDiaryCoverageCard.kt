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
    val rows by produceState<List<DiaryCoverageRow>?>(null, today, days, approvals) {
        value = withContext(Dispatchers.Default) { DiaryCoverageSupport.completedWeek(today, days, approvals) }
    }
    val ready = rows ?: return
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    WeeklyDiaryCoverage(ready, onReview = { pending = it.toString(); error = null })
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val selection = ready.firstOrNull { it.date.toString() == pending && it.day != null }
    selection?.let { row ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Zatwierdzić zapis dnia?") },
            text = { Text("${row.date}: potwierdź, że wszystkie zjedzone posiłki są zapisane. Nie potrzeba danych o spalaniu.") },
            confirmButton = { TextButton(onClick = {
                val key = row.date.toString()
                val latest = viewModel.habits.days.value.firstOrNull { it.date == key }
                error = if (latest != row.day) "Zapis się zmienił. Sprawdź ten dzień i spróbuj ponownie."
                else runCatching {
                    diary.confirmFood(requireNotNull(latest), LocalDate.now())
                }.exceptionOrNull()?.let { "Nie udało się zatwierdzić dnia." }
                pending = null
            }) { Text("Zatwierdź dzień") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
internal fun WeeklyDiaryCoverage(rows: List<DiaryCoverageRow>, onReview: (LocalDate) -> Unit) {
    var showDays by rememberSaveable { mutableStateOf(false) }
    if (rows.isEmpty()) return
    val format = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
    fun dateLabel(date: LocalDate) = date.format(format)
    val count = rows.count { it.status == DiaryCoverageStatus.APPROVED }
    OutlinedCard(Modifier.fillMaxWidth().testTag("live_weekly_diary")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Aktualny dziennik: $count/${rows.size} zatwierdzonych dni", style = MaterialTheme.typography.titleMedium)
            Text("${dateLabel(rows.first().date)} – ${dateLabel(rows.last().date)} • bez dzisiejszego dnia",
                style = MaterialTheme.typography.bodySmall)
            Text("Licznik odświeża się po zatwierdzeniu. Aby odświeżyć wnioski AI, przygotuj analizę ponownie.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { showDays = !showDays }) {
                Text(if (showDays) "Ukryj daty" else "Sprawdź, które dni się liczą")
            }
            if (showDays) rows.forEach { row ->
                Text(dateLabel(row.date) + " • " + when (row.status) {
                    DiaryCoverageStatus.APPROVED ->
                        if (row.day?.nutritionComplete == false) "Zatwierdzony (wartości szacunkowe)" else "Zatwierdzony"
                    DiaryCoverageStatus.CHANGED -> "Zapis zmieniony po zatwierdzeniu"
                    DiaryCoverageStatus.PENDING -> "Posiłki zapisane, dzień niezatwierdzony"
                    DiaryCoverageStatus.NO_MEALS -> "Brak zapisanych zjedzonych posiłków"
                }, style = MaterialTheme.typography.bodyMedium)
                if (row.status == DiaryCoverageStatus.CHANGED || row.status == DiaryCoverageStatus.PENDING) {
                    TextButton(onClick = { onReview(row.date) }) {
                        Text("Zatwierdź ${dateLabel(row.date)}")
                    }
                }
            }
        }
    }
}
