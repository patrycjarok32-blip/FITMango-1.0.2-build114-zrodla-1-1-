package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutCompletionSummary
import com.example.viewmodel.WorkoutCompletionSupport
import com.example.viewmodel.WorkoutSmallSuccess
import com.example.viewmodel.WorkoutSmallSuccessSupport
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun WorkoutSmallSuccessCard(
    finished: WorkoutSession,
    workouts: List<WorkoutSession>,
    sports: SportsData,
    play: Boolean,
    onPlayed: () -> Unit,
) {
    val result by produceState<Pair<WorkoutCompletionSummary, WorkoutSmallSuccess?>?>(null, finished, workouts, sports.sets) {
        value = withContext(Dispatchers.Default) {
            WorkoutCompletionSupport.evaluate(finished, workouts, sports)?.let { report ->
                report to WorkoutSmallSuccessSupport.evaluate(finished, workouts, sports)
            }
        }
    }
    val (report, success) = result ?: return
    val reduced = LocalReducedMangoMotion.current
    val highlight = remember(finished.id) { Animatable(0f) }
    val played by rememberUpdatedState(onPlayed)
    LaunchedEffect(finished.id, reduced, success) {
        highlight.snapTo(0f)
        if (play && success != null) {
            played()
            if (!reduced) {
                // Let the existing save confirmation settle before highlighting the comparison.
                delay(270)
                highlight.animateTo(1f, tween(130))
                highlight.animateTo(0f, tween(370))
            }
        }
    }
    val dates = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
    Card(Modifier.fillMaxWidth().testTag("workout_small_success")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SportBadge(SportGlyph.PROGRESS, diameter = 28.dp)
                Text("Podsumowanie treningu", style = MaterialTheme.typography.titleMedium)
            }
            Text("Czas aktywny: ${duration(report.activeMillis)}", modifier = Modifier.testTag("workout_summary_duration"),
                style = MaterialTheme.typography.titleMedium)
            Text("Ukończone serie: ${report.completedSets}/${report.totalSets} • powtórzenia: ${report.repetitions}",
                modifier = Modifier.testTag("workout_summary_sets"), style = MaterialTheme.typography.bodyMedium)
            if (report.timedSets > 0) Text("Serie na czas: ${report.timedSets} (osobno od powtórzeń)",
                style = MaterialTheme.typography.bodySmall)
            if (report.completedSets == 0) {
                Text("Nie zapisano ukończonych serii.", style = MaterialTheme.typography.bodySmall)
            } else {
                val volume = report.recordedVolumeKg
                Text(if (volume == null) "Objętość zewnętrzna: brak zapisanego ciężaru w seriach na powtórzenia"
                    else "Objętość zewnętrzna: ${kgTotal(volume)} kg (ciężar × powt.)",
                    modifier = Modifier.testTag("workout_summary_volume"), style = MaterialTheme.typography.bodyMedium)
                if (report.setsWithoutExternalLoad > 0) Text(
                    "Serie bez zapisanego ciężaru zewnętrznego: ${report.setsWithoutExternalLoad} (masa ciała lub nieznany ciężar).",
                    style = MaterialTheme.typography.bodySmall)
                Text(when {
                    report.comparableExercises == 0 -> "Brak wcześniejszych porównywalnych serii z ciężarem."
                    report.recordExercises > 0 -> "Nowe rekordy ciężaru: ${report.recordExercises}/${report.comparableExercises} porównanych ćwiczeń, przy tej samej liczbie powtórzeń."
                    else -> "Porównane ćwiczenia: ${report.comparableExercises}. Bez nowego rekordu ciężaru przy tych samych powtórzeniach."
                }, modifier = Modifier.testTag("workout_summary_records"), style = MaterialTheme.typography.bodySmall)
            }
            if (success != null) {
                HorizontalDivider()
                Text("Mój mały sukces", style = MaterialTheme.typography.titleMedium)
            }
            when (success) {
                is WorkoutSmallSuccess.HigherLoad -> {
                    Text("${success.exercise} • tyle samo powtórzeń: ${success.reps}", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SuccessWeight("Poprzednio", success.previousHundredthsKg, Modifier.weight(1f))
                        SuccessWeight("Dziś", success.currentHundredthsKg, Modifier.weight(1f), emphasis = true,
                            highlight = if (reduced) 0f else highlight.value)
                    }
                    Text("Porównanie z zapisem z ${success.previousDate.format(dates)}.",
                        style = MaterialTheme.typography.bodySmall)
                }
                is WorkoutSmallSuccess.ReturnToStrength -> {
                    Text("Wracasz do treningu siłowego.", style = MaterialTheme.typography.bodyMedium)
                    Text("Od poprzedniego zapisu siłowego minęło ${success.daysSincePreviousRecord} dni.",
                        style = MaterialTheme.typography.bodySmall)
                }
                null -> Unit
            }
        }
    }
}

@Composable
private fun SuccessWeight(label: String, hundredths: Int, modifier: Modifier, emphasis: Boolean = false,
    highlight: Float = 0f) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier, shape = MaterialTheme.shapes.medium,
        color = if (emphasis) scheme.primaryContainer else scheme.surfaceVariant,
        border = BorderStroke(1.dp + 1.dp * highlight,
            if (emphasis) scheme.primary.copy(alpha = .45f + .55f * highlight) else scheme.outlineVariant)) {
        Column(Modifier.padding(8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text("${kg(hundredths)} kg", style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun kg(hundredths: Int): String =
    BigDecimal.valueOf(hundredths.toLong(), 2).stripTrailingZeros().toPlainString().replace('.', ',')

private fun duration(millis: Long): String {
    val seconds = millis / 1000
    return "${seconds / 60} min ${seconds % 60} s"
}

private fun kgTotal(weight: Double): String =
    BigDecimal.valueOf(weight).setScale(2, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString().replace('.', ',')
