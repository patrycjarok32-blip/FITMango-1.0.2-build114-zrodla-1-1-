package com.example.ui.components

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
import java.time.LocalDate

/** A compact expandable part of the existing regeneration card. No editable or parallel tracking. */
@Composable
internal fun MuscleRecoveryMap(data: SportsData, today: LocalDate, workouts: List<WorkoutSession>) {
    val map = remember(data, today, workouts) { MuscleRecoverySupport.build(data, workouts, today) }
    var expanded by rememberSaveable(today.toString()) { mutableStateOf(false) }
    Text("Mapa regeneracji mięśni", style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.testTag("muscle_recovery_map"))
    val latest = map.recorded.maxByOrNull { it.lastRecorded!! }
    Text(if (latest != null) "Ostatni zapis: ${latest.group.label} • ${latest.elapsed(map.now)} temu"
        else "Brak rozpoznanych partii w zapisanych seriach.", style = MaterialTheme.typography.bodySmall)
    map.nextPlan?.let { plan ->
        Text("Następny siłowy: ${plan.title} · ${plan.date}", style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("muscle_recovery_next"))
    }
    if (map.closeRepeats.isNotEmpty()) {
        val preview = map.closeRepeats.take(3).joinToString(", ") { it.group.label } +
            if (map.closeRepeats.size > 3) " i ${map.closeRepeats.size - 3} więcej" else ""
        Text("Krótki odstęp: $preview", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.testTag("muscle_recovery_overlap"))
        Text("Jeśli te partie są nadal zmęczone, rozważ odpoczynek lub lżejszą sesję.",
            style = MaterialTheme.typography.bodySmall)
    } else if (map.nextPlan != null && map.rows.any { it.inNextPlan }) {
        Text("W zapisach nie widać krótkiego odstępu dla kolejnych rozpoznanych partii.",
            style = MaterialTheme.typography.bodySmall)
    }
    if (map.hasUnmappedPlan) Text("Nie wszystkie ćwiczenia w planie mają przypisaną partię.",
        style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("muscle_recovery_expand")) {
        Text(if (expanded) "Zwiń mapę partii" else "Rozwiń mapę partii")
    }
    if (expanded) {
        if (map.nextPlan == null) Text("Brak kolejnego treningu z rozpisanymi ćwiczeniami.", style = MaterialTheme.typography.bodySmall)
        Text("Czas od zapisu w ostatnich 14 dniach. Krótki odstęp oznacza powtórzenie kategorii ćwiczeń w tym samym lub kolejnym dniu kalendarzowym.",
            style = MaterialTheme.typography.bodySmall)
        map.rows.forEach { row ->
            Surface(color = if (row.closeRepeat) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (row.closeRepeat) MaterialTheme.colorScheme.onTertiaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().testTag("muscle_recovery_row_" + row.group.name)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(row.group.label, style = MaterialTheme.typography.bodyMedium)
                        if (row.inNextPlan) Text(if (row.closeRepeat) "W kolejnym planie • krótki odstęp" else "W kolejnym planie",
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Text(row.elapsed(map.now), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (map.hasUnmappedHistory || map.hasUnmappedPlan)
            Text("Część ćwiczeń bez przypisanej partii; nie zgadujemy ich obciążenia.",
                style = MaterialTheme.typography.bodySmall)
        Text("To historia kategorii i wskazówka, nie pomiar regeneracji. Sam zapis z zegarka bez serii nie pozwala określić partii. Brak zapisu nie oznacza odpoczynku; plan pozostaje bez zmian.",
            style = MaterialTheme.typography.labelSmall)
    }
}
