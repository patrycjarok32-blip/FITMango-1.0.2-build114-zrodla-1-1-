package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BodyMeasurementEntity
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.EffectsSupport
import com.example.viewmodel.GoalNextStep
import com.example.viewmodel.GoalReview
import com.example.viewmodel.GoalReviewSupport
import com.example.viewmodel.DietBreak
import com.example.viewmodel.ScaleMeasurementsSupport
import com.example.viewmodel.SportsData
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun DashboardGoalReview(viewModel: DietaViewModel, measurements: List<BodyMeasurementEntity>,
    sports: SportsData, today: LocalDate, goal: String?, onMeasurements: () -> Unit, onProgress: () -> Unit) {
    val weights by viewModel.weightLogs.collectAsStateWithLifecycle()
    val revision by viewModel.usability.revision.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val breaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val phases by viewModel.reductionPhases.phases.collectAsStateWithLifecycle(initialValue = emptyList())
    val floor = DietBreak.analysisFloor(breaks, today, phases)
    val report by produceState<Result<GoalReview>?>(null, weights, measurements, sports, today, goal, revision, context, floor) {
        try {
            value = Result.success(withContext(Dispatchers.Default) {
                val (scale, effects) = withContext(Dispatchers.IO) {
                    ScaleMeasurementsSupport.read(context) to EffectsSupport.read(context)
                }
                val points = EffectsSupport.weightPoints(ScaleMeasurementsSupport.withScaleWeights(weights, scale), measurements)
                GoalReviewSupport.build(today, points, measurements, sports, effects, goal, analysisFloor = floor)
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            value = Result.failure(error)
        }
    }
    GoalReviewCard(report, onMeasurements, onProgress)
}

private val reviewDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private fun shortDate(date: LocalDate) = date.format(reviewDateFormat)
private fun number(value: Double, signed: Boolean = false): String {
    val shown = if (abs(value) < .05) 0.0 else value
    return String.format(Locale.getDefault(), if (signed && shown != 0.0) "%+.1f" else "%.1f", shown)
}
private fun tempo(seconds: Double): String {
    val rounded = seconds.roundToInt()
    return String.format(Locale.getDefault(), "%d:%02d", rounded / 60, rounded % 60)
}

@Composable
internal fun GoalReviewCard(state: Result<GoalReview>?, onMeasurements: () -> Unit, onProgress: () -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    var selectedExercise by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val review = state?.getOrNull()
    Card(Modifier.fillMaxWidth().testTag("goal_review")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Mój cel", style = MaterialTheme.typography.titleMedium)
            if (state == null) {
                CircularProgressIndicator()
            } else if (review == null) {
                Text("Nie udało się odczytać danych do podsumowania.")
                TextButton(onClick = onProgress) { Text("Otwórz postępy") }
            } else {
                Text("Podsumowanie tygodnia do ${shortDate(review.until)}", style = MaterialTheme.typography.bodySmall)
                Text("Na ten tydzień", style = MaterialTheme.typography.labelLarge)
                Text(when (review.next) {
                    GoalNextStep.ADD_WEIGH_IN -> "Na razie za mało danych do oceny trendu. Zapisz kolejny planowany pomiar zamiast zmieniać cel."
                    GoalNextStep.KEEP_PLAN -> "Trend wagi jest zgodny z celem z profilu. Zostań przy planie i wróć do trendu za tydzień."
                    GoalNextStep.KEEP_BECAUSE_WAIST -> "Waga jest względnie stabilna, a ostatni obwód talii jest mniejszy. Nie zmieniaj planu na podstawie samej wagi."
                    GoalNextStep.REVIEW_LOGS -> "Sygnał nie jest jednoznaczny. Przejrzyj zapisy tygodnia, zanim zdecydujesz o jakiejkolwiek zmianie."
                    GoalNextStep.CHECK_AFTER_CHANGE -> "Cel lub kalorie niedawno się zmieniły. Zbierz więcej pomiarów, zanim ocenisz nowy plan."
                    GoalNextStep.RECOMPOSITION_REVIEW -> "Rekompozycja: porównaj talię, siłę i regenerację. Stabilna waga nie oznacza braku efektów."
                }, modifier = Modifier.testTag("goal_review_next_step"))
                Text(review.weightKgPerWeek?.let { "Trend wagi: ${number(it, signed = true)} kg/tydz." }
                    ?: "Trend wagi: jeszcze za mało pomiarów")
                if (details) {
                    Text("Ostatnie 4 tygodnie: ${review.weightCount} dni z pomiarem wagi. Do trendu potrzeba minimum 4 pomiarów z co najmniej 14 dni i jednego z ostatniego tygodnia.",
                        style = MaterialTheme.typography.bodySmall)
                    val waist = review.waist
                    Text(waist?.let {
                        "Talia: ${number(it.previous.value)} → ${number(it.current.value)} cm " +
                            "(${shortDate(it.previous.date)}–${shortDate(it.current.date)})"
                    } ?: "Talia: potrzebne dwa pomiary w odstępie co najmniej tygodnia.")
                    if (review.cycleTracked) {
                        Text(review.cycle?.let {
                            "Waga w podobnych dniach cyklu (${it.fromDay}–${it.toDay}): " +
                                "${number(it.deltaKg, signed = true)} kg względem poprzedniego cyklu."
                        } ?: "Cykl: brak wystarczających pomiarów w odpowiadających dniach obu cykli.")
                        Text("Porównanie według dat miesiączek, nie pomiar fazy cyklu.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    val lift = review.lifts.firstOrNull { it.exercise == selectedExercise } ?: review.lifts.firstOrNull()
                    Text(lift?.let {
                        "Siła • ${it.exercise}: ${number(it.change.previous.value)} → ${number(it.change.current.value)} kg przy ${it.reps} powt. " +
                            "(${shortDate(it.change.previous.date)}–${shortDate(it.change.current.date)})"
                    } ?: "Siła: potrzebne serie tego samego ćwiczenia z taką samą liczbą powtórzeń w dwóch dniach.")
                    if (review.lifts.size > 1) {
                        androidx.compose.foundation.layout.Box {
                            TextButton(onClick = { menu = true }) { Text("Wybierz ćwiczenie") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                review.lifts.forEach { option ->
                                    DropdownMenuItem(text = { Text(option.exercise) }, onClick = {
                                        selectedExercise = option.exercise
                                        menu = false
                                    })
                                }
                            }
                        }
                    }
                    Text(review.run?.let {
                        val kind = if (it.treadmill) "bieżnia" else "bieg"
                        "Tempo • $kind: ${tempo(it.pace.previous.value)} → ${tempo(it.pace.current.value)} min/km " +
                            "(${number(it.fromKm)} → ${number(it.toKm)} km)."
                    } ?: "Bieg: potrzebne dwa zapisy z dystansem, zbliżoną długością i tym samym typem biegu.")
                    if (review.run != null) Text("Porównanie według dystansu i typu, nie przebiegu trasy. Tempo z całego czasu sesji.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Karta nie zmienia kalorii ani planu.", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { details = !details }, modifier = Modifier.testTag("goal_review_details")) {
                    Text(if (details) "Zwiń szczegóły" else "Pokaż szczegóły")
                }
                if (details || review.next == GoalNextStep.ADD_WEIGH_IN || review.next == GoalNextStep.REVIEW_LOGS || review.next == GoalNextStep.RECOMPOSITION_REVIEW) {
                    if (review.next == GoalNextStep.ADD_WEIGH_IN || details)
                        TextButton(onClick = onMeasurements) { Text("Otwórz pomiary") }
                    if (review.next == GoalNextStep.REVIEW_LOGS || review.next == GoalNextStep.RECOMPOSITION_REVIEW || details)
                        TextButton(onClick = onProgress) { Text("Otwórz postępy") }
                }
            }
        }
    }
}
