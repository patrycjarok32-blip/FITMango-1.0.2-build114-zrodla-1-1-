package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.viewmodel.*
import java.time.LocalDate

/** On-open reminder: explicit confirmation only, never automatic approval. */
@Composable
fun DayClosureCard(viewModel: DietaViewModel) {
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val confirmations by viewModel.healthConnect.weeklyEnergy.confirmations.collectAsStateWithLifecycle()
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val today = LocalDate.parse(date)
    val breaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val pending = if (breaks.any { today in it || today.minusDays(1) in it }) null
        else DayClosureReminder.pendingYesterday(today, days, confirmations)
    val feedback = rememberDayApprovalFeedback(viewModel)
    val day = pending?.let { prompt -> days.firstOrNull { it.date == prompt.date } }
    DayClosurePrompt(day, feedback)
}

@Composable
internal fun DayClosurePrompt(day: HabitDay?, feedback: DayApprovalFeedback) {
    var dismissedDate by remember { mutableStateOf<String?>(null) }
    if (day != null && dismissedDate != day.date) {
        Card(Modifier.fillMaxWidth().testTag("yesterday_closure_card")) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zatwierdź wczorajszy dzień", style = MaterialTheme.typography.titleMedium)
                Text("${day.date} • ${day.calories} / ${day.targetCalories} kcal")
                Text("Potwierdź, że zapisałaś wszystkie posiłki. Szacunkowe makro nie blokuje zatwierdzenia.")
                feedback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { feedback.approve(day) }, enabled = !feedback.saving,
                        modifier = Modifier.testTag("confirm_yesterday_food")) { Text("Zatwierdź dzień") }
                    TextButton(onClick = { dismissedDate = day.date }, enabled = !feedback.saving) { Text("Później") }
                }
            }
        }
    }
    // Stays in composition after the reminder disappears on successful approval.
    DayApprovalSummary(feedback)
}
