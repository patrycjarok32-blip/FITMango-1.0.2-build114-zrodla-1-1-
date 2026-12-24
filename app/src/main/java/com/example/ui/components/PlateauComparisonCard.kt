package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private data class PlateauReadout(val trend: PlateauTrendSupport.Result,
    val periods: List<PlateauComparisonSupport.Period>,
    val audit: PlateauAuditSupport.Result, val from: LocalDate, val through: LocalDate)

@Composable
internal fun PlateauComparisonCard(
    viewModel: DietaViewModel, today: LocalDate, weights: List<WeightLogEntity>,
    measurements: List<BodyMeasurementEntity>, days: List<HabitDay>, approvals: List<EnergyConfirmation>,
    sports: SportsData, workouts: List<WorkoutSession>, analysisFloor: LocalDate? = null,
) {
    val healthEnergy by viewModel.healthConnect.weeklyEnergy.energy.collectAsStateWithLifecycle()
    val meals by viewModel.mealPlans.collectAsStateWithLifecycle()
    val ingredients by viewModel.recipeIngredients.collectAsStateWithLifecycle()
    val result by produceState<PlateauReadout?>(null, today, weights, measurements, days, approvals, sports, workouts,
        healthEnergy, meals, ingredients, analysisFloor) {
        value = withContext(Dispatchers.Default) {
            val points = EffectsSupport.weightPoints(weights, measurements)
                .map { WeightLogEntity(date = it.date, weightKg = it.kg.toFloat()) }
            val trend = PlateauTrendSupport.analyze(points, today, analysisFloor)
            val periods = listOfNotNull(trend.before, trend.after)
            val from = maxOf(periods.firstOrNull()?.from ?: today.minusDays(28), analysisFloor ?: LocalDate.MIN)
            val through = minOf(today.minusDays(1), periods.lastOrNull()?.through ?: today.minusDays(1))
            val comparison = periods.map {
                PlateauComparisonSupport.period(it.from, minOf(it.through, today.minusDays(1)), days, approvals, sports, workouts, measurements)
            }
            val audit = PlateauAuditSupport.analyze(from, through, today, days, healthEnergy, approvals,
                sports.history, meals, ingredients)
            PlateauReadout(trend, comparison, audit, from, through)
        }
    }
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var allDates by rememberSaveable { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth().testTag("plateau_comparison")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Co się zmieniło w trendzie wagi?", style = MaterialTheme.typography.titleMedium)
            val readout = result
            if (readout == null) {
                Text("Porównuję zapisane pomiary…", style = MaterialTheme.typography.bodySmall)
            } else {
                val heading = when (readout.trend.status) {
                    PlateauTrendSupport.Status.INSUFFICIENT -> "Za mało pomiarów z różnych dni, by porównać trend."
                    PlateauTrendSupport.Status.UNCLEAR -> "Nie widać wyraźnego przejścia od spadku do stabilnej wagi."
                    PlateauTrendSupport.Status.DETECTED -> "Po wcześniejszym spadku ostatnie pomiary wskazują na stabilniejszy trend."
                }
                Text(heading, modifier = Modifier.testTag("plateau_trend_status"))
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("plateau_expand")) {
                    Text(if (expanded) "Zwiń porównanie" else "Pokaż porównanie i jakość danych")
                }
                if (expanded) {
                    val lines = remember(readout, heading, allDates) { reportLines(readout, heading, allDates) }
                    lines.drop(1).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (listOf(readout.audit.uncheckedEnergyDates, readout.audit.missingEnergyDates, readout.audit.partialEnergyDates,
                            readout.audit.estimatedPortionDates, readout.audit.overlappingSessionsDates).any { it.size > 5 }) {
                        TextButton(onClick = { allDates = !allDates }) { Text(if (allDates) "Pokaż mniej dat" else "Pokaż wszystkie daty") }
                    }
                    OutlinedButton(onClick = {
                        val report = reportLines(readout, heading, allDates = true).joinToString("\n\n")
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                        context.startActivity(Intent.createChooser(send, "Wybierz, komu udostępnić dane"))
                    }, modifier = Modifier.testTag("plateau_share")) { Text("Udostępnij podsumowanie") }
                }
            }
        }
    }
}

private fun reportLines(readout: PlateauReadout, heading: String, allDates: Boolean): List<String> = buildList {
    add("FITMango • $heading")
    val fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    fun range(from: LocalDate, to: LocalDate) = "${from.format(fmt)}–${to.format(fmt)}"
    fun trend(value: Double) = String.format(Locale.getDefault(), "%+.2f kg/tydz.", value)
    listOfNotNull(readout.trend.before, readout.trend.after).zip(readout.periods).forEachIndexed { index, (p, m) ->
        val prefix = if (index == 0) "Przed" else "Po"
        add("$prefix • ${range(p.from, p.through)}: ${trend(p.slopeKgPerWeek)} (${p.pointCount} dni z pomiarem).")
        val kcal = m.averageCompleteKcal?.let { "${it.roundToInt()} kcal/dzień" } ?: "brak kompletnych zapisów"
        val steps = m.averageDailySteps?.let { "${it.roundToInt()} kroków/dzień" } ?: "brak odczytów"
        add("Dziennik: $kcal z kompletnych dni. Zatwierdzone: ${m.completeFoodDays} z kompletnymi danymi, ${m.approvedFoodDays - m.completeFoodDays} z niepełnymi (${m.calendarDays} dni okresu). Kroki ogółem: $steps (${m.stepsDays}/${m.calendarDays} dni z odczytem).")
        add("Zapisane aktywności: ${m.recordedActivities}; zakończone treningi siłowe w FITMango: ${m.completedStrengthWorkouts}. Nie sumujemy tych liczb.")
        m.waist?.let { add("Talia: ${String.format(Locale.getDefault(), "%+.1f cm", it.changeCm)} od ${it.firstDate} do ${it.lastDate}.") }
    }
    if (readout.periods.size == 2) {
        val (before, after) = readout.periods
        val difference = PlateauComparisonSupport.intakeDifference(before, after)
        if (difference != null) {
            add("Zmiana w zapisach: " + String.format(Locale.getDefault(), "%+.0f kcal/dzień", difference) +
                " w zatwierdzonych dniach z kompletnymi danymi.")
        } else {
            add("Brakuje kompletnych zapisów w co najmniej jednym okresie. Nie wyciągaj wniosku o zmianie spożycia z samych średnich.")
        }
    }
    val audit = readout.audit
    add("Sprawdzenie zapisów • ${range(readout.from, readout.through)}")
    fun dates(title: String, values: List<LocalDate>) {
        if (values.isEmpty()) return
        val shown = if (allDates) values else values.takeLast(5)
        add("$title (${values.size}): ${shown.joinToString(", ") { it.format(fmt) }}" +
            if (shown.size < values.size) " i wcześniejsze daty." else ".")
    }
    dates("Dni bez zapisanego sprawdzenia w FITMango", audit.uncheckedEnergyDates)
    dates("Sprawdzono, ale Health Connect nie zwrócił dodatniego odczytu", audit.missingEnergyDates)
    dates("Odczyt z części dnia", audit.partialEnergyDates)
    dates("Możliwe nakładające się aktywności (to nie dowód podwójnego naliczenia)", audit.overlappingSessionsDates)
    dates("Posiłki z oznaczoną szacunkową porcją", audit.estimatedPortionDates)
    add("Zatwierdzone dni z dostępnym dziennym szacunkiem Health Connect: ${audit.healthConnectBalanceDates.size}/${audit.approvedFoodDates.size}. Dzienny szacunek nie potwierdza, że zegarek rejestrował cały dzień. Trend wagi nie korzysta z kalorii zegarka.")
    add("Kroki obejmują także trening. To porównanie zapisów, nie ustalenie przyczyny ani zalecenie zmiany kalorii.")
}
