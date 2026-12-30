package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.Color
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
        RecoveryPartDetails(map)
        if (map.nextPlan == null) Text("Brak kolejnego treningu z rozpisanymi ćwiczeniami.", style = MaterialTheme.typography.bodySmall)
        Text("Czas od zapisu w ostatnich 14 dniach. Krótki odstęp oznacza powtórzenie kategorii ćwiczeń w tym samym lub kolejnym dniu kalendarzowym.",
            style = MaterialTheme.typography.bodySmall)
        if (map.hasUnmappedHistory || map.hasUnmappedPlan)
            Text("Część ćwiczeń bez przypisanej partii; nie zgadujemy ich obciążenia.",
                style = MaterialTheme.typography.bodySmall)
        Text("To historia kategorii i wskazówka, nie pomiar regeneracji. Sam zapis z zegarka bez serii nie pozwala określić partii. Brak zapisu nie oznacza odpoczynku; plan pozostaje bez zmian.",
            style = MaterialTheme.typography.labelSmall)
    }
}


/** Both silhouette tapping and accessible group buttons select one evidence detail.
 * Broad groups remain separate buttons; we don't assign them to individual muscles. */
@Composable
private fun RecoveryPartDetails(map: MuscleRecoverySupport.MapData) {
    val colors = MaterialTheme.colorScheme
    val latest = map.recorded.maxByOrNull { it.lastRecorded!! }
    val default = latest?.group ?: map.rows.firstOrNull { it.inNextPlan }?.group ?: TrainingMapGroup.CHEST
    var groupName by rememberSaveable { mutableStateOf(default.name) }
    val chosen = map.rows.firstOrNull { it.group.name == groupName } ?: map.rows.first { it.group == default }
    val backGroups = setOf(TrainingMapGroup.BACK, TrainingMapGroup.TRICEPS, TrainingMapGroup.GLUTES)
    val frontGroups = setOf(TrainingMapGroup.CHEST, TrainingMapGroup.BICEPS, TrainingMapGroup.CORE)
    var back by rememberSaveable { mutableStateOf(chosen.group in backGroups) }
    fun select(group: TrainingMapGroup) {
        groupName = group.name
        if (group in backGroups) back = true
        if (group in frontGroups) back = false
    }
    fun color(row: MuscleRecoverySupport.Row): Color = when {
        row.closeRepeat || row.recent(map.now) -> colors.tertiary
        row.lastRecorded != null -> colors.primary
        else -> colors.outlineVariant
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !back, onClick = { back = false }, label = { Text("Przód") },
            modifier = Modifier.testTag("muscle_recovery_front"))
        FilterChip(selected = back, onClick = { back = true }, label = { Text("Tył") },
            modifier = Modifier.testTag("muscle_recovery_back"))
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TrainingSilhouette(back, map.rows.map { it.group }.toSet(), chosen.group, ::select,
            regionColors = map.rows.associate { it.group to color(it) }, tag = "muscle_recovery_silhouette")
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RecoveryLegend(colors.tertiary, "Niedawno lub krótki odstęp w planie")
        RecoveryLegend(colors.primary, "Zapis starszy niż 24 godziny")
        RecoveryLegend(colors.outlineVariant, "Brak zapisu")
    }
    Text("Wybierz partię na sylwetce lub z listy.", style = MaterialTheme.typography.labelMedium)
    if (map.rows.any { it.group in setOf(TrainingMapGroup.ARMS, TrainingMapGroup.WHOLE_BODY) })
        Text("Szerokie kategorie są dostępne z listy; nie przypisujemy ich do pojedynczych mięśni.",
            style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        map.rows.forEach { row ->
            FilterChip(selected = row.group == chosen.group, onClick = { select(row.group) },
                modifier = Modifier.testTag("muscle_recovery_row_" + row.group.name),
                label = { Text(row.group.label + if (row.recentSets > 0) " · " + row.recentSets else "") })
        }
    }
    Surface(color = colors.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(chosen.group.label, style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.testTag("muscle_recovery_selected"))
            Text(chosen.readiness(map.now), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("muscle_recovery_status"))
            if (chosen.lastRecorded != null) {
                Text("Od ostatniego zapisu: ${chosen.elapsed(map.now)}", style = MaterialTheme.typography.bodySmall)
                chosen.latestSession?.let { Text("Ostatnia sesja: $it", style = MaterialTheme.typography.bodySmall) }
                Text("Ostatni zapis: ${setsLabel(chosen.latestSets)} • Ostatnie 14 dni: ${setsLabel(chosen.recentSets)}",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("muscle_recovery_sets"))
                if (chosen.latestExercises.isNotEmpty()) Text(chosen.latestExercises.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
            } else Text("Nie można oszacować gotowości tej partii bez zapisanych serii.",
                style = MaterialTheme.typography.bodySmall)
            if (chosen.inNextPlan) Text("Ta partia jest w kolejnym planie.",
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun RecoveryLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

private fun setsLabel(count: Int): String = "$count " + when {
    count == 1 -> "seria"
    count % 100 !in 12..14 && count % 10 in 2..4 -> "serie"
    else -> "serii"
}
