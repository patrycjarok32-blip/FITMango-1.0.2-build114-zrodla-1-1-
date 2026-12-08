package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.HabitDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal fun countApprovedMeals(count: Int): String {
    val noun = when {
        count == 1 -> "posiłek"
        count % 100 !in 12..14 && count % 10 in 2..4 -> "posiłki"
        else -> "posiłków"
    }
    return "Tego dnia zapisałaś $count $noun."
}

/** This is a local response to a button press, never restored from an approval or a backup. */
@Stable
internal class DayApprovalFeedback(
    private val scope: CoroutineScope,
    private val save: suspend (HabitDay) -> Boolean,
) {
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var saved by mutableStateOf<HabitDay?>(null)
        private set

    fun clearError() { error = null }

    fun dismiss() { saved = null }

    fun approve(day: HabitDay) {
        if (saving) return
        saving = true
        error = null
        saved = null
        scope.launch {
            try {
                if (save(day)) saved = day
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: DayChangedBeforeApproval) {
                error = "Zapis się zmienił. Sprawdź dzień ponownie."
            } catch (_: Exception) {
                error = "Nie udało się zatwierdzić dnia. Spróbuj ponownie."
            } finally {
                saving = false
            }
        }
    }
}

private class DayChangedBeforeApproval : IllegalStateException()

@Composable
internal fun rememberDayApprovalFeedback(viewModel: DietaViewModel): DayApprovalFeedback {
    val scope = rememberCoroutineScope()
    return remember(viewModel, scope) {
        DayApprovalFeedback(scope) { day ->
            withContext(Dispatchers.IO) {
                com.example.data.PersonalDataGate.mutex.withLock {
                    if (viewModel.habits.days.value.firstOrNull { it.date == day.date } != day) {
                        throw DayChangedBeforeApproval()
                    }
                    viewModel.healthConnect.weeklyEnergy.confirmFood(day, LocalDate.now())
                }
            }
        }
    }
}

@Composable
internal fun DayApprovalSummary(feedback: DayApprovalFeedback) {
    val day = feedback.saved ?: return
    AlertDialog(
        onDismissRequest = feedback::dismiss,
        modifier = Modifier.testTag("day_approval_summary"),
        title = { Text("Dzień zatwierdzony") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MangoMoodIllustration(MangoMood.CELEBRATE)
                Text(countApprovedMeals(day.meals.size), Modifier.weight(1f))
            }
        },
        confirmButton = { TextButton(onClick = feedback::dismiss) { Text("Gotowe") } },
    )
}
