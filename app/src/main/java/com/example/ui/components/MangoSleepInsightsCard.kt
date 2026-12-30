package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.sleep.MangoSleepInsightsSupport
import com.example.sleep.MangoSleepSettings
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Compact, read-only summary in the existing expandable nighttime card. */
@Composable
internal fun MangoSleepInsightsCard(
    data: SportsData,
    today: LocalDate,
    workouts: List<WorkoutSession>,
    settings: MangoSleepSettings
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val report by produceState<MangoSleepInsightsSupport.Report?>(null, data, today, workouts, settings) {
        value = withContext(Dispatchers.Default) {
            MangoSleepInsightsSupport.report(data, today, workouts, settings, Instant.now())
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Mango Sen AI • wieczorna wskazówka", style = MaterialTheme.typography.titleMedium)
        Text(report?.eveningTip ?: "Sprawdzam zapisane odczyty…",
            modifier = Modifier.testTag("mango_sleep_evening_insight"))
        Text("Lokalna analiza zapisów • bez wysyłania danych", style = MaterialTheme.typography.labelSmall)
        Text("Po pobudce • dane z zegarka", style = MaterialTheme.typography.titleSmall)
        Text(report?.legacy?.durationText ?: "Sprawdzam zapisane odczyty…",
            modifier = Modifier.testTag("mango_sleep_trend"))
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("mango_relax_watch_details")) {
            Text(if (expanded) "Zwiń raport snu" else "Raport snu i regularność")
        }
        if (expanded) {
            Text(report?.legacy?.regularityText ?: "Regularność: brak odczytu.", style = MaterialTheme.typography.bodySmall)
            Text("Trening a sen • ostatnie 14 dni", style = MaterialTheme.typography.titleSmall)
            report?.let { value ->
                Text(value.coverageText(), modifier = Modifier.testTag("mango_sleep_report_coverage"),
                    style = MaterialTheme.typography.bodySmall)
                Text("Z zapisem treningu: ${value.withTraining.description()}",
                    modifier = Modifier.testTag("mango_sleep_training_group"), style = MaterialTheme.typography.bodySmall)
                Text("Bez zapisu treningu: ${value.withoutRecord.description()}",
                    modifier = Modifier.testTag("mango_sleep_no_record_group"), style = MaterialTheme.typography.bodySmall)
                if (!value.comparisonReady) {
                    Text("Do porównania potrzeba co najmniej 3 pełnych odczytów nocy w każdej grupie.",
                        modifier = Modifier.testTag("mango_sleep_insufficient_comparison"), style = MaterialTheme.typography.bodySmall)
                }
                Text("Grupy według ukończonych aktywności z Health Connect w 24 h przed początkiem sesji snu. Bez zapisu nie oznacza dnia odpoczynku. Blisko planu = ±1 h.",
                    style = MaterialTheme.typography.labelSmall)
                value.legacy.trainingText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                    Text("Późna sesja ruchu może obejmować też zapisany, ukończony trening siłowy w FITMango.",
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            Text("Początek i koniec sesji z zegarka nie wyznaczają dokładnej godziny zaśnięcia. Brak odczytu nie oznacza braku snu. Porównanie to współwystępowanie, nie przyczyna.",
                style = MaterialTheme.typography.labelSmall)
        }
    }
}
