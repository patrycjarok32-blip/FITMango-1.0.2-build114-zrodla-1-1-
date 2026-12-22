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
            Text("Rekompozycja sylwetki", style = MaterialTheme.typography.titleMedium)
            Text("Obwody • siła • jedzenie • regeneracja", style = MaterialTheme.typography.labelMedium)
            if (report == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                Text("${report.from} – ${report.through}", style = MaterialTheme.typography.labelSmall)
                Text("Talia: ${measure(report.waist, "cm")}")
                Text("Biodra: ${measure(report.hips, "cm")}")
                val a = report.weightStartMean; val b = report.weightEndMean
                Text(if (a != null && b != null) "Waga: ${n(a)} → ${n(b)} kg (${diff(b-a)} kg) · średnie 7 dni"
                    else "Waga: ${report.weightDays} dni z pomiarem · za mało do porównania średnich.")
                val higher = report.lifts.count { it.change.delta > 0 }
                val unchanged = report.lifts.count { it.change.delta == 0.0 }
                val lower = report.lifts.count { it.change.delta < 0 }
                Text(if (report.lifts.isEmpty()) "Siła: potrzebne dwa zapisy tego samego ćwiczenia i liczby powtórzeń."
                    else "Siła: $higher wyższy ciężar • $unchanged bez zmiany • $lower niższy")
                Text("Dni z zapisanymi seriami: ${report.strengthDays}")
                Text("Białko: ${report.meanProtein?.roundToInt()?.let { "$it g średnio" } ?: "brak danych"} / ${profile.targetProtein} g (aktualny cel)")
                Text("Kalorie: ${report.meanCalories?.roundToInt()?.let { "$it kcal średnio" } ?: "brak danych"} / ${profile.targetCalories} kcal (aktualny cel)")
                Text("Zatwierdzone dni: ${report.approvedDays} · szacunkowe wartości: ${report.estimatedDays}", style = MaterialTheme.typography.bodySmall)
                Text("Sen: ${report.sleepHours?.let { "${n(it)} h średnio (${report.sleepDays} dni)" } ?: "brak danych"}")
                if (report.recoveryDays > 0) Text("Energia: ${n(report.energy!!)}/5 · zmęczenie: ${n(report.fatigue!!)}/5 (${report.recoveryDays} dni)", style = MaterialTheme.typography.bodySmall)
                Text("Stała waga nie oznacza braku efektów. Te dane nie mierzą przyrostu mięśni ani utraty tłuszczu.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { details = !details }, modifier = Modifier.testTag("recomposition_details")) { Text(if (details) "Zwiń szczegóły" else "Pokaż porównania siłowe") }
                if (details) {
                    if (report.lifts.isEmpty()) Text("Brak porównywalnych wpisów.")
                    report.lifts.forEach { lift ->
                        Text("${lift.exercise} · ${lift.reps} powt.: ${n(lift.change.previous.value)} → ${n(lift.change.current.value)} kg", style = MaterialTheme.typography.bodySmall)
                    }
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
