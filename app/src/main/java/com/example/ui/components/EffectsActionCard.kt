package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.EffectsActionSupport
import com.example.viewmodel.EffectsCalorieAuditSupport
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Replaces the earlier weekly guidance block, not an additional dashboard. */
@Composable
internal fun EffectsActionCard(result: EffectsActionSupport.Result, modifier: Modifier = Modifier,
    calorieAudit: EffectsCalorieAuditSupport.Result? = null, actionOverride: String? = null,
    goalJourney: (@Composable () -> Unit)? = null, exportControl: (@Composable () -> Unit)? = null,
    onOpenMealDay: ((java.time.LocalDate) -> Unit)? = null) {
    val current = result.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    MangoCard(modifier.fillMaxWidth().testTag("effects_weekly_guidance")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Analiza efektów • raport tygodniowy", style = MaterialTheme.typography.titleMedium)
            Text(actionOverride ?: result.action, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("effects_action"))
            Text(result.evidence, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_evidence"))
            result.recoveryReason?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_recovery_evidence"))
            }
            current?.let { w ->
                Text("${period(w)} • ${w.preciseDays}/${w.calendarDays} pełnych, zatwierdzonych dni",
                    style = MaterialTheme.typography.labelSmall)
                Text(w.tdee?.let { "TDEE: ok. $it kcal/dzień (szacunek)" }
                    ?: "TDEE: brak wystarczających danych", modifier = Modifier.testTag("effects_adaptive_tdee"))
                if (w.weightChange != null || w.waist != null) {
                    Text(buildList {
                        w.weightChange?.let { add("Śr. waga ${diff(it, "kg")}") }
                        w.waist?.delta?.let { add("Talia ${diff(it, "cm")}") }
                    }.joinToString(" • "), style = MaterialTheme.typography.bodySmall)
                }
            }
            goalJourney?.invoke()
            if (current != null || result.prior != null) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("effects_action_details")) {
                    Text(if (expanded) "Zwiń dane" else "Na czym opiera się ocena?")
                }
                if (expanded) {
                    current?.let { w ->
                        val matchingAudit = calorieAudit?.takeIf { it.from == w.from && it.through == w.through }
                        WindowEvidence(w, showUnpairedGoalDiff = matchingAudit == null)
                        matchingAudit?.let { EffectsCalorieAuditDetails(it, onOpenMealDay) }
                    }
                    result.prior?.let { previous ->
                        Text("Poprzedni etap przed Diet Break", style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.testTag("effects_previous_stage"))
                        Text("${period(previous)} • osobny okres, bez dni przerwy", style = MaterialTheme.typography.bodySmall)
                        Text("Spożycie: ${kcal(previous.meanKcal)} • TDEE: ${kcal(previous.tdee?.toDouble())} • waga: ${previous.weightChange?.let { diff(it, "kg") } ?: "brak porównania"}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Talia: ${previous.waist?.delta?.let { diff(it, "cm") } ?: "brak porównania"} • zatwierdzone pełne dni: ${previous.preciseDays}/${previous.calendarDays}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Siła: ${previous.higherLifts} ćw. z wyższym i ${previous.lowerLifts} z niższym ciężarem • sesje siłowe: ${previous.strengthSessions} • ostatni tydzień: sen ${previous.recentSleepHours?.let { number(it, "h", 1) } ?: "brak"}, kroki ${previous.lastSteps?.roundToInt()?.toString() ?: "brak"}.",
                            style = MaterialTheme.typography.bodySmall)
                        if (current != null && current.tdee != null && previous.tdee != null &&
                            current.sufficientDiary && previous.sufficientDiary) {
                            Text("Różnica szacunków TDEE między etapami: ${diff((current.tdee - previous.tdee).toDouble(), "kcal/dzień", 0)}. Nie jest to pomiar zmiany metabolizmu.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Szacunek TDEE z 21–28 zakończonych dni wymaga min. 85% pełnych, zatwierdzonych zapisów oraz min. 4 pełne zapisy i 2 ważenia w każdym z tygodni granicznych (łącznie ≥6 ważeń). Uwzględnia trend wagi, nie dodaje kalorii zegarka. Woda, cykl i niedokładność porcji ograniczają wiarygodność.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Wskazówka nie zmienia kalorii ani treningu. Uporczywy brak postępu lub pogorszenie regeneracji omów z dietetykiem.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            exportControl?.invoke()
        }
    }
}

@Composable
private fun WindowEvidence(w: EffectsActionSupport.Window, showUnpairedGoalDiff: Boolean) {
    Text("Zapis jedzenia: ${kcal(w.meanKcal)} (średnia z dodatnich zatwierdzonych dni). Cel z ostatniego zapisu: ${kcal(w.savedGoal?.toDouble())}.",
        style = MaterialTheme.typography.bodySmall)
    Text("Pełne zatwierdzone zapisy: ${kcal(w.preciseMeanKcal)} • białko: ${w.meanProtein?.roundToInt()?.let { "$it g/dzień" } ?: "brak danych"}.", style = MaterialTheme.typography.bodySmall)
    if (showUnpairedGoalDiff) w.meanGoalDifference?.let { Text("Średnia różnica od zapisanego celu: ${diff(it, "kcal/dzień", 0)}. To nie wyliczony deficyt.", style = MaterialTheme.typography.bodySmall) }
    Text("Zatwierdzone: ${w.approvedDays}/${w.calendarDays}; brak posiłków: ${w.missingFoodDays}; bez aktualnego zatwierdzenia: ${w.unapprovedDays}; szacunki lub niepełne wartości: ${w.estimatedDays}. Brak danych nie oznacza zera.",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_food_audit"))
    if (w.estimatedPortions.isNotEmpty()) Text("Oznaczone szacunki porcji: ${dates(w.estimatedPortions)}.",
        style = MaterialTheme.typography.bodySmall)
    if (w.possibleOverlaps.isNotEmpty()) Text("Możliwe nakładające się zapisy: ${dates(w.possibleOverlaps)}. To nie dowód podwójnego naliczenia.",
        style = MaterialTheme.typography.bodySmall)
    Text("Ważenia: ${w.weightDays} dni • średnia pierwszego i ostatniego tygodnia: ${w.firstMean?.let { number(it, "kg") } ?: "brak"} → ${w.lastMean?.let { number(it, "kg") } ?: "brak"}",
        style = MaterialTheme.typography.bodySmall)
    w.waist?.let { Text("Talia: ${number(it.previous.value, "cm")} → ${number(it.current.value, "cm")} (${it.previous.date}–${it.current.date}).", style = MaterialTheme.typography.bodySmall) }
    Text("Siła: ${w.higherLifts} ćw. z większym, ${w.lowerLifts} z mniejszym ciężarem przy tej samej liczbie powtórzeń; porównano ${w.lifts.size}. Zapisane sesje: ${w.totalSessions}, w tym siłowe: ${w.strengthSessions}.",
        style = MaterialTheme.typography.bodySmall)
    Text("Kroki: pierwszy tydzień ${w.firstSteps?.roundToInt()?.toString() ?: "brak"} (${w.firstStepsDays} dni), ostatni ${w.lastSteps?.roundToInt()?.toString() ?: "brak"} (${w.lastStepsDays} dni)." +
         (w.stepChange?.let { " Zmiana ${diff(it, "kroków/dzień", 0)}." } ?: " Za mało danych do porównania."),
        style = MaterialTheme.typography.bodySmall)
    Text("Sen: ${w.recentSleepHours?.let { number(it, "h", 1) } ?: "brak odczytu"} • ${w.sleepDays}/7 odczytanych nocy ostatniego tygodnia (bez szacunków).",
        style = MaterialTheme.typography.bodySmall)
    Text(w.cycle?.let { "Porównanie tych samych dni cyklu (${it.fromDay}–${it.throughDay}, ${it.count} wspólne pomiary): ${diff(it.changeKg, "kg")}. To nie potwierdza fazy hormonalnej." }
        ?: "Cykl: nie ma dość odpowiadających sobie pomiarów z dwóch cykli; nie ustalamy przyczyny wahań.",
        style = MaterialTheme.typography.bodySmall)
}

private fun period(w: EffectsActionSupport.Window) = "${w.from.format(DateTimeFormatter.ofPattern("dd.MM"))}–${w.through.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
private fun dates(values: List<java.time.LocalDate>) = values.takeLast(5).joinToString(", ") { it.format(DateTimeFormatter.ofPattern("dd.MM")) } +
    if (values.size > 5) " (+${values.size - 5})" else ""
private fun kcal(v: Double?) = v?.roundToInt()?.let { "$it kcal/dzień" } ?: "brak danych"
private fun diff(v: Double, unit: String, digits: Int = 1) = String.format(Locale.forLanguageTag("pl-PL"), "%+.${digits}f %s", v, unit)
private fun number(v: Double, unit: String, digits: Int = 1) = String.format(Locale.forLanguageTag("pl-PL"), "%.${digits}f %s", v, unit)
