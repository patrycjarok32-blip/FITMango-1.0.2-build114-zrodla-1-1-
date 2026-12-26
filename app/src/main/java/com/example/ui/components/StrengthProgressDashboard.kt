package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import java.util.Locale
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.LocalDate

/** Read-only strength analytics; computed from sports_v1 without changing backup formats. */
@Composable
fun StrengthProgressDashboard(data: SportsData, today: LocalDate) {
    val eligible = remember(data.sets, today) {
        data.sets.filter { it.date <= today.toString() && it.exercise.isNotBlank() }
            .sortedWith(compareByDescending<SportSet> { it.date }.thenByDescending { it.time })
    }
    val exercises = remember(eligible) { eligible.map { it.exercise.trim() }.distinct().sorted() }
    val latestDay = eligible.firstOrNull()?.date
    val latestSets = remember(eligible, latestDay) { eligible.filter { it.date == latestDay } }
    val latest = latestSets.firstOrNull { it.kg > 0 } ?: latestSets.firstOrNull()
    val defaultExercise = (eligible.firstOrNull { it.kg > 0 } ?: eligible.firstOrNull())?.exercise?.trim()
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf("") }
    var rangeDays by remember { mutableIntStateOf(90) }
    var selectedPoint by remember { mutableIntStateOf(-1) }
    var showExerciseHistory by remember { mutableStateOf(false) }
    var historyLimit by remember { mutableIntStateOf(10) }
    val chosen = selected.takeIf { it in exercises } ?: defaultExercise
    Card(modifier = Modifier.fillMaxWidth().testTag("strength_progress_card"), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SportBadge(SportGlyph.STRENGTH, diameter = 30.dp)
                Text("Siła i rekordy", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (chosen != null) TextButton(onClick = { showDetails = !showDetails },
                    modifier = Modifier.testTag("strength_progress_details")) {
                    Text(if (showDetails) "Zwiń" else "Szczegóły")
                }
            }
            if (latest == null) {
                Text("Brak zapisanych serii.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Ostatni trening: $latestDay • ${latestSets.size} serii",
                    style = MaterialTheme.typography.bodySmall)
                Text("${latest.exercise.trim()} • ${strengthSetLabel(latest)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("strength_progress_summary"))
            }
            if (chosen != null && showDetails) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ćwiczenie: " + chosen + " ▾")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        exercises.forEach { name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = {
                                selected = name
                                selectedPoint = -1
                                menu = false
                            })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30 dni", 90 to "90 dni", 3650 to "Całość").forEach { (days, label) ->
                        FilterChip(selected = rangeDays == days, onClick = { rangeDays = days; selectedPoint = -1 },
                            label = { Text(label) })
                    }
                }
                val exerciseSets = remember(eligible, chosen, rangeDays, today) {
                    val from = if (rangeDays == 3650) "" else today.minusDays(rangeDays.toLong()).toString()
                    eligible.filter { it.exercise.trim() == chosen && it.date >= from }
                }
                val history = remember(exerciseSets) {
                    exerciseSets.groupBy { it.date }.toSortedMap()
                        .map { (date, sets) ->
                            Triple(date, sets.maxOf { it.kg }, sets.sumOf { it.kg * it.reps })
                        }
                }
                val maxKg = history.maxOfOrNull { it.second } ?: 0.0
                val maxVolume = history.maxOfOrNull { it.third } ?: 0.0
                if (history.isEmpty()) {
                    Text("Brak zapisanych serii w wybranym okresie. Wybierz dłuższy zakres dat.")
                } else if (maxKg <= 0.0) {
                    Text("Masa własna • najwięcej powtórzeń w serii: ${exerciseSets.maxOf { it.reps }}")
                } else {
                    Text("Rekord ciężaru: " + strengthKg(maxKg) + " kg")
                    Text("Największa objętość sesji: " + strengthKg(maxVolume) + " kg")
                }
                val visibleHistory = history.takeLast(12)
                val points = visibleHistory.map { it.second }
                val tint = MaterialTheme.colorScheme.primary
                if (points.any { it > 0.0 }) {
                    Text("Wykres maksymalnego ciężaru • ostatnie 12 dni treningowych",
                        style = MaterialTheme.typography.labelMedium)
                    val pointIndex = selectedPoint.takeIf { it in visibleHistory.indices }
                    if (pointIndex != null) {
                        val point = visibleHistory[pointIndex]
                        Text("📍 " + point.first + " • " + "%.1f".format(point.second) +
                            " kg • objętość " + "%.1f".format(point.third) + " kg")
                    }
                    Text("Dotknij punktu lub wybierz datę poniżej.", style = MaterialTheme.typography.bodySmall)
                    Canvas(Modifier.fillMaxWidth().height(170.dp)
                        .semantics { contentDescription = "Wykres ciężaru. Wybierz datę z przycisków poniżej." }
                        .pointerInput(visibleHistory) {
                            detectTapGestures { offset ->
                                val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                                selectedPoint = ((visibleHistory.size - 1) * fraction).roundToInt()
                            }
                        }) {
                        val top = (points.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
                        val bottom = (points.minOrNull() ?: 0.0).coerceAtLeast(0.0)
                        val spread = (top - bottom).coerceAtLeast(1.0)
                        val padding = 14.dp.toPx()
                        for (fraction in listOf(0f, 0.5f, 1f)) {
                            val y = padding + fraction * (size.height - 2 * padding)
                            drawLine(tint.copy(alpha = .15f), Offset(0f, y),
                                Offset(size.width, y), strokeWidth = 1.dp.toPx())
                        }
                        val coords = points.mapIndexed { index, value ->
                            Offset(
                                if (points.size == 1) size.width / 2 else index * size.width / (points.size - 1),
                                (size.height - padding - ((value - bottom) / spread).toFloat() * (size.height - 2 * padding))
                            )
                        }
                        if (coords.size > 1) {
                            val path = Path().apply {
                                moveTo(coords.first().x, coords.first().y)
                                coords.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            drawPath(path, tint, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                        }
                        coords.forEachIndexed { index, point ->
                            drawCircle(tint, if (selectedPoint == index) 7.dp.toPx() else 4.dp.toPx(), point)
                        }
                    }
                    Text("Wybierz datę, aby zobaczyć ciężar i objętość:", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        visibleHistory.forEachIndexed { index, entry ->
                            FilterChip(selected = selectedPoint == index,
                                onClick = { selectedPoint = index },
                                label = { Text(entry.first.takeLast(5)) })
                        }
                    }
                    Text("Od " + visibleHistory.first().first + " do " + visibleHistory.last().first,
                        style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                TextButton(onClick = { showExerciseHistory = !showExerciseHistory; historyLimit = 10 },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (showExerciseHistory) "▲ Ukryj historię ćwiczenia" else "▼ Pełna historia ćwiczenia")
                }
                AnimatedVisibility(visible = showExerciseHistory) {
                    val allSets = eligible.filter { it.exercise.trim() == chosen }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Historia: " + chosen, style = MaterialTheme.typography.titleMedium)
                        Text("Zapisane serie, również spoza zakresu wykresu.",
                            style = MaterialTheme.typography.bodySmall)
                        if (allSets.isEmpty()) Text("Nie ma jeszcze zapisanych serii.")
                        val sessions = allSets.groupBy { it.date }.entries.toList()
                        sessions.take(historyLimit).forEach { (date, sets) ->
                            Card(colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(date + " • " + sets.size + " serii",
                                        style = MaterialTheme.typography.titleSmall)
                                    sets.forEach { set ->
                                        Text("• " + strengthSetLabel(set) +
                                            if (set.kg > 0) " = " + strengthKg(set.kg * set.reps) + " kg objętości" else "")
                                    }
                                }
                            }
                        }
                        if (sessions.size > historyLimit)
                            OutlinedButton(onClick = { historyLimit += 10 },
                                modifier = Modifier.fillMaxWidth()) {
                                Text("Pokaż kolejne 10 dni (" + historyLimit.coerceAtMost(sessions.size) +
                                    " z " + sessions.size + ")")
                            }
                    }
                }
            }
        }
    }
}

private fun strengthKg(value: Double): String =
    String.format(Locale.forLanguageTag("pl-PL"), "%.1f", value).trimEnd('0').trimEnd(',')

private fun strengthSetLabel(set: SportSet): String =
    if (set.kg > 0) "${strengthKg(set.kg)} kg × ${set.reps} powt." else "${set.reps} powt. • masa własna"

/** Weekly review and optional achievements, based on completed sets rather than calendar guesses. */
@Composable
fun StrengthWeeklyReview(data: SportsData, today: LocalDate) {
    val start = SportsSupport.week(today)
    val sets = remember(data.sets, today) { TrainingMapSupport.weeklySets(data.sets, today) }
    val groups = remember(sets) { TrainingMapSupport.weeklyGroups(sets) }
    val days = sets.map { it.date }.distinct().size
    val volume = groups.mapNotNull { it.volumeKg }.takeIf { it.isNotEmpty() }?.sum()
    val planned = data.plans.count { !it.rest && it.date >= start.toString() &&
        it.date <= start.plusDays(6).toString() }
    var expanded by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().animateContentSize(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("📅 Podsumowanie tygodnia", style = MaterialTheme.typography.titleLarge)
            Text("🏋️ " + days + " dni treningowych  •  " + sets.size + " serii",
                style = MaterialTheme.typography.titleMedium)
            Text("Plan: " + planned + " dni  •  objętość zewnętrzna: " +
                (volume?.let { strengthKg(it) + " kg" } ?: "brak zapisanego ciężaru"),
                style = MaterialTheme.typography.bodySmall)
            if (groups.isNotEmpty()) {
                Text("Serie wg partii: " + groups.take(2).joinToString(" • ") { it.group.label + " " + it.sets },
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("weekly_strength_group_summary"))
            }
            LinearProgressIndicator(progress = {
                if (planned == 0) 0f else (days.toFloat() / planned).coerceIn(0f, 1f)
            }, modifier = Modifier.fillMaxWidth())
            val achievement = when {
                days >= 4 -> "🏆 Cztery dni aktywności siłowej w tym tygodniu!"
                days >= 3 -> "🥇 Trzy dni treningowe w tym tygodniu!"
                days >= 1 -> "✨ Pierwszy trening tygodnia zapisany!"
                else -> "Zapisz trening, aby zdobyć pierwsze osiągnięcie."
            }
            if (days > 0) Text(achievement, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Ukryj szczegóły" else "Pokaż szczegóły")
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (groups.isNotEmpty()) {
                        Text("Serie i objętość wg partii", style = MaterialTheme.typography.titleMedium)
                        Text("Każdą zapisaną serię przypisujemy raz do kategorii ćwiczenia. To nie jest pomiar pracy mięśni.",
                            style = MaterialTheme.typography.bodySmall)
                        groups.forEach { group ->
                            Text("${group.group.label}: ${group.sets} " + when {
                                group.sets == 1 -> "seria"
                                group.sets % 100 !in 12..14 && group.sets % 10 in 2..4 -> "serie"
                                else -> "serii"
                            } + " • " +
                                (group.volumeKg?.let { strengthKg(it) + " kg" } ?: "brak zapisanego ciężaru"),
                                modifier = Modifier.testTag("weekly_strength_group_" + group.group.name),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                        Text("Ćwiczenia", style = MaterialTheme.typography.titleSmall)
                    }
                    sets.groupBy { it.exercise }.entries.sortedByDescending { it.value.size }
                        .take(8).forEach { (name, items) ->
                            Text("• " + name + ": " + items.size + " serii")
                        }
                    if (sets.isEmpty()) Text("Brak zapisanych serii w tym tygodniu.")
                }
            }
        }
    }
}

/** Conservative suggestions only; never changes planned sessions without explicit approval. */
@Composable
fun StrengthRecoverySuggestion(data: SportsData, today: LocalDate, onShift: () -> Unit, busy: Boolean) {
    val recent = data.recovery.filter { it.date <= today.toString() }.maxByOrNull { it.date }
    val future = data.plans.any { it.date >= today.toString() && !it.rest }
    if (!future) return
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🧠 Elastyczny plan", style = MaterialTheme.typography.titleMedium)
            Text("Jeśli potrzebujesz więcej regeneracji, możesz przesunąć przyszłe sesje o jeden dzień.")
            if (recent != null) Text("Ostatnia ocena regeneracji: " + recent.date +
                " • energia " + recent.energy + "/5 • zmęczenie " + recent.fatigue + "/5")
            var confirm by remember { mutableStateOf(false) }
            OutlinedButton(onClick = { confirm = true }, enabled = !busy) {
                Text("Zaproponuj dzień odpoczynku")
            }
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Przesunąć przyszły plan?") },
                text = { Text("Przesunięcie o jeden dzień obejmie zaplanowane sesje od dziś. Wykonane serie i historia pozostaną bez zmian.") },
                confirmButton = {
                    Button(onClick = { onShift(); confirm = false }, enabled = !busy) {
                        Text("Potwierdź przesunięcie")
                    }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Anuluj") } }
            )
        }
    }
}
