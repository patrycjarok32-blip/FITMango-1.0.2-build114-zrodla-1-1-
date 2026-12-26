package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.viewmodel.PostWorkoutCoachSupport
import com.example.viewmodel.StrengthLoadProgression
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
    header: (@Composable () -> Unit)? = null,
    postActions: (@Composable () -> Unit)? = null,
) {
    val result by produceState<Triple<WorkoutCompletionSummary, WorkoutSmallSuccess?, PostWorkoutCoachSupport.Result?>?>(null,
        finished, workouts, sports.sets, sports.plans, sports.availableExerciseLoads) {
        value = withContext(Dispatchers.Default) {
            WorkoutCompletionSupport.evaluate(finished, workouts, sports)?.let { report ->
                Triple(report, WorkoutSmallSuccessSupport.evaluate(finished, workouts, sports),
                    PostWorkoutCoachSupport.evaluate(finished, workouts, sports))
            }
        }
    }
    val success = result?.second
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
    var showDetails by rememberSaveable(finished.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().testTag("workout_small_success")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (header != null) header() else Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                SportBadge(SportGlyph.PROGRESS, diameter = 28.dp)
                Text("Podsumowanie treningu", style = MaterialTheme.typography.titleMedium)
            }
            val data = result
            if (data == null) {
                Text("Odczytuję zapisane serie…", style = MaterialTheme.typography.bodySmall)
            } else {
                val report = data.first
                val comparisons = data.third?.comparisons.orEmpty()
                val advice = data.third?.advice.orEmpty()
                Text("Czas aktywny: ${duration(report.activeMillis)}", modifier = Modifier.testTag("workout_summary_duration"),
                    style = MaterialTheme.typography.titleMedium)
                Text("Ukończone serie: ${report.completedSets}/${report.totalSets} • powtórzenia: ${report.repetitions}",
                    modifier = Modifier.testTag("workout_summary_sets"), style = MaterialTheme.typography.bodyMedium)
                if (report.completedSets == 0) {
                    Text("Nie zapisano ukończonych serii.", style = MaterialTheme.typography.bodySmall)
                } else {
                    val comparison = comparisons.firstOrNull()
                    if (comparison != null) {
                        Text("Progres ciężaru", style = MaterialTheme.typography.titleSmall)
                        val scheme = MaterialTheme.colorScheme
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
                            color = if (comparison.currentKg > comparison.previousKg) scheme.primaryContainer else scheme.surfaceVariant,
                            border = BorderStroke(1.dp + (if (reduced) 0.dp else 1.dp * highlight.value),
                                scheme.outlineVariant)) {
                            Text(comparisonLine(comparison, dates), Modifier.padding(9.dp)
                                .testTag("workout_summary_comparison"), style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (success is WorkoutSmallSuccess.ReturnToStrength) {
                        Text("Wracasz do siłowego po ${success.daysSincePreviousRecord} dniach.",
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Brak wcześniejszych serii przy tych samych powtórzeniach i znanym ciężarze.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    advice.firstOrNull()?.let { next ->
                        Text("Następny trening", style = MaterialTheme.typography.titleSmall)
                        Text("${next.exercise}: ${next.hint.quickAdvice}",
                            modifier = Modifier.testTag("workout_summary_next"), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                TextButton(onClick = { showDetails = !showDetails }, modifier = Modifier.testTag("workout_summary_details")) {
                    Text(if (showDetails) "Ukryj szczegóły treningu" else "Pokaż szczegóły treningu")
                }
                if (showDetails) {
                    if (report.timedSets > 0) Text("Serie na czas: ${report.timedSets} (osobno od powtórzeń)",
                        style = MaterialTheme.typography.bodySmall)
                    if (report.completedSets > 0) {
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
                    comparisons.drop(1).forEach {
                        Text(comparisonLine(it, dates), style = MaterialTheme.typography.bodySmall)
                    }
                    if (success is WorkoutSmallSuccess.ReturnToStrength && comparisons.isNotEmpty()) {
                        Text("Wracasz do siłowego po ${success.daysSincePreviousRecord} dniach.", style = MaterialTheme.typography.bodySmall)
                    }
                    advice.forEach { next ->
                        Text(next.exercise, style = MaterialTheme.typography.titleSmall)
                        Text(next.hint.quickAdvice + " " + next.hint.reason, style = MaterialTheme.typography.bodySmall)
                    }
                    if (advice.isNotEmpty()) Text("Wskazówki nie zmieniają planu. Oceń technikę, samopoczucie i dostępne ciężary.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (postActions != null) {
                HorizontalDivider()
                postActions()
            }
        }
    }
}

private fun comparisonLine(it: PostWorkoutCoachSupport.Comparison, format: DateTimeFormatter): String =
    "${it.exercise} • ${it.reps} powt.\nPoprzednio ${StrengthLoadProgression.kg(it.previousKg)} kg (${it.previousDate.format(format)}) → dziś ${StrengthLoadProgression.kg(it.currentKg)} kg"

private fun duration(millis: Long): String {
    val seconds = millis / 1000
    return "${seconds / 60} min ${seconds % 60} s"
}

private fun kgTotal(weight: Double): String =
    BigDecimal.valueOf(weight).setScale(2, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString().replace('.', ',')
