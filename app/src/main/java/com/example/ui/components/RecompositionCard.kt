package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.UserProfileEntity
import com.example.viewmodel.RecompositionReport
import com.example.viewmodel.ReductionMetric
import kotlin.math.roundToInt

@Composable
internal fun RecompositionCard(report: RecompositionReport?, profile: UserProfileEntity,
                               onProfile: () -> Unit, onMeasurements: () -> Unit, onSport: () -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    fun n(value: Double) = String.format(java.util.Locale.getDefault(), "%.1f", value)
    fun diff(value: Double) = String.format(java.util.Locale.getDefault(), "%+.1f", value)
    fun measure(m: ReductionMetric, unit: String): String = when {
        m.first == null -> "Brak danych"
        m.change == null -> "${n(m.first)} $unit · potrzebny kolejny pomiar"
        else -> "${n(m.first)} → ${n(m.last!!)} $unit (${diff(m.change!!)} $unit)"
    }
    MangoCard(Modifier.fillMaxWidth().testTag("recomposition_report")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Centrum rekompozycji", style = MaterialTheme.typography.titleMedium)
            if (report == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                Text("${report.from} – ${report.through}", style = MaterialTheme.typography.labelSmall)
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().testTag("recomposition_overview")
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(report.overview, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                        report.focus(profile.targetProtein)?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("recomposition_focus")) }
                    }
                }

                // Concise comparisons first; original observations and coverage on demand.
                val waist = report.waist.change?.let { "${diff(it)} cm" } ?: measure(report.waist, "cm")
                val hips = report.hips.change?.let { "${diff(it)} cm" } ?: measure(report.hips, "cm")
                Column(Modifier.fillMaxWidth().testTag("recomposition_circumferences"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Talia: $waist", style = MaterialTheme.typography.titleSmall)
                    Text("Biodra: $hips", style = MaterialTheme.typography.bodyMedium)
                }
                Text(report.weightChange?.let { "Waga: ${diff(it)} kg · porównanie średnich 7 dni" }
                    ?: "Waga: ${report.weightDays} dni z pomiarem · brak porównania średnich",
                    modifier = Modifier.testTag("recomposition_weight"), style = MaterialTheme.typography.bodyMedium)
                Text(if (report.lifts.isEmpty()) "Siła: brak porównywalnych ciężarów"
                    else "Siła: ${report.higherLifts} wyższy • ${report.stableLifts} taki sam • ${report.lowerLifts} niższy ciężar",
                    modifier = Modifier.testTag("recomposition_strength"), style = MaterialTheme.typography.bodyMedium)
                Text("Białko: ${report.meanProtein?.roundToInt()?.let { "$it g średnio" } ?: "brak danych"} / ${profile.targetProtein} g (aktualny cel)",
                    modifier = Modifier.testTag("recomposition_protein"), style = MaterialTheme.typography.bodyMedium)
                Text("Sen: ${report.sleepHours?.let { "${n(it)} h średnio (${report.sleepDays} dni)" } ?: "brak danych"}",
                    modifier = Modifier.testTag("recomposition_recovery"), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { details = !details }, modifier = Modifier.testTag("recomposition_details")) {
                    Text(if (details) "Zwiń szczegóły" else "Szczegóły i porównania siłowe")
                }
                if (details) {
                    Text("To obserwacje z zapisów, nie pomiar mięśni ani tłuszczu.", style = MaterialTheme.typography.labelSmall)
                    if (report.approvedDays > 0) Text("Zatwierdzone dni: ${report.approvedDays}" +
                        if (report.estimatedDays > 0) " · w tym niepełne/szacunkowe: ${report.estimatedDays}" else "",
                        style = MaterialTheme.typography.labelSmall)
                    if (report.recoveryDays > 0) Text("Historyczne samopoczucie: energia ${n(report.energy!!)}/5 · zmęczenie ${n(report.fatigue!!)}/5 (${report.recoveryDays} dni)",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Talia: ${measure(report.waist, "cm")} · pomiary: ${report.waist.count}", style = MaterialTheme.typography.bodySmall)
                    Text("Biodra: ${measure(report.hips, "cm")} · pomiary: ${report.hips.count}", style = MaterialTheme.typography.bodySmall)
                    val a = report.weightStartMean; val b = report.weightEndMean
                    Text(if (a != null && b != null) "Średnie wagi: ${n(a)} → ${n(b)} kg · pomiary: ${report.weightDays}"
                        else "Do porównania potrzebne są co najmniej dwa pomiary z początku i końca okresu.", style = MaterialTheme.typography.bodySmall)
                    Text("Dni z zapisanymi seriami: ${report.strengthDays}", style = MaterialTheme.typography.bodySmall)
                    if (report.lifts.isEmpty()) Text("Brak porównywalnych wpisów. Potrzebne są ciężary z dwóch dat, dla tego samego ćwiczenia i tej samej liczby powtórzeń.", style = MaterialTheme.typography.bodySmall)
                    report.lifts.forEach { lift ->
                        Text("${lift.exercise} · ${lift.reps} powt.: ${n(lift.change.previous.value)} → ${n(lift.change.current.value)} kg", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Kalorie: ${report.meanCalories?.roundToInt()?.let { "$it kcal średnio" } ?: "brak danych"} / ${profile.targetCalories} kcal (aktualny cel)", style = MaterialTheme.typography.bodySmall)
                    if (report.approvedDays > 0) Text("Średnia jedzenia dotyczy wyłącznie zatwierdzonych zakończonych dni, nie całego okresu.", style = MaterialTheme.typography.bodySmall)
                    if (report.estimatedSleepDays > 0) Text("Sen: w ${report.estimatedSleepDays} dniach z odczytem szacunkowym.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onMeasurements) { Text("Pomiary") }
                TextButton(onClick = onSport) { Text("Siła") }
                TextButton(onClick = onProfile) { Text("Cele i makro") }
            }
        }
    }
}
