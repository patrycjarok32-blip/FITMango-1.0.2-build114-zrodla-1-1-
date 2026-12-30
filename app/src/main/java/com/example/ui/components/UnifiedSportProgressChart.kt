package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.ScaleMeasurement
import com.example.viewmodel.ScaleMeasurementsSupport
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Only composed on the existing Postępy tab. No new permission, write or AI request. */
@Composable
internal fun UnifiedSportProgressChart(viewModel: DietaViewModel, data: SportsData,
    workouts: List<WorkoutSession>, today: LocalDate) {
    val context = LocalContext.current
    val weights by viewModel.weightLogs.collectAsStateWithLifecycle()
    val body by viewModel.bodyMeasurements.collectAsStateWithLifecycle()
    val revision by viewModel.usability.revision.collectAsStateWithLifecycle()
    val scale by produceState<List<ScaleMeasurement>?>(null, revision) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ScaleMeasurementsSupport.read(context) }.getOrDefault(emptyList())
        }
    }
    val small = data.sets.size <= 400 && workouts.size <= 20 && workouts.sumOf { it.entries.size } <= 400
    val strength = if (small) {
        remember(data.sets, workouts, today) { UnifiedSportProgressSupport.strengthRows(data, workouts, today, Instant.now()) }
    } else {
        val rows by produceState<List<RecordedStrengthHistory.Entry>?>(null, data.sets, workouts, today) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                UnifiedSportProgressSupport.strengthRows(data, workouts, today, Instant.now())
            }
        }
        rows
    }
    UnifiedProgressCard(weights, body, scale, strength, today)
}

@Composable
internal fun UnifiedProgressCard(weights: List<WeightLogEntity>, body: List<BodyMeasurementEntity>,
    scale: List<ScaleMeasurement>?, strength: List<RecordedStrengthHistory.Entry>?, today: LocalDate) {
    var metricName by rememberSaveable { mutableStateOf(UnifiedSportProgressSupport.Metric.WEIGHT.name) }
    val metric = UnifiedSportProgressSupport.Metric.valueOf(metricName)
    var range by rememberSaveable { mutableIntStateOf(30) }
    val names = if (metric != UnifiedSportProgressSupport.Metric.STRENGTH) emptyList() else if (strength.orEmpty().size <= 400) {
        remember(strength) { UnifiedSportProgressSupport.exercises(strength.orEmpty()) }
    } else {
        val result by produceState<List<String>?>(null, strength) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                UnifiedSportProgressSupport.exercises(strength.orEmpty())
            }
        }
        result
    }
    val availableExercises = names.orEmpty()
    var exerciseName by rememberSaveable { mutableStateOf("") }
    val exercise = exerciseName.takeIf { it in availableExercises } ?: availableExercises.firstOrNull()
    var metricMenu by remember { mutableStateOf(false) }
    var exerciseMenu by remember { mutableStateOf(false) }
    val from = if (range == 0) LocalDate.MIN else today.minusDays(range.toLong() - 1L)
    val waiting = metric in setOf(UnifiedSportProgressSupport.Metric.WEIGHT, UnifiedSportProgressSupport.Metric.FAT) && scale == null ||
        metric in setOf(UnifiedSportProgressSupport.Metric.STRENGTH, UnifiedSportProgressSupport.Metric.VOLUME) && strength == null ||
        metric == UnifiedSportProgressSupport.Metric.STRENGTH && names == null
    val small = weights.size <= 300 && body.size <= 300 && scale.orEmpty().size <= 300 && strength.orEmpty().size <= 400
    val series = if (waiting) null else if (small) {
        remember(metric, weights, body, scale, strength, exercise, from, today) {
            UnifiedSportProgressSupport.build(metric, weights, body, scale.orEmpty(), strength.orEmpty(), exercise, from, today)
        }
    } else key(metricName, range, exercise) {
        val result by produceState<UnifiedSportProgressSupport.Series?>(null,
            metric, weights, body, scale, strength, exercise, from, today) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                UnifiedSportProgressSupport.build(metric, weights, body, scale.orEmpty(), strength.orEmpty(), exercise, from, today)
            }
        }
        result
    }
    MangoCard(Modifier.fillMaxWidth().testTag("unified_sport_progress")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Postępy na jednym wykresie", style = MaterialTheme.typography.titleMedium)
            Box {
                OutlinedButton(onClick = { metricMenu = true }, modifier = Modifier.fillMaxWidth().testTag("unified_progress_metric")) {
                    Text("Wskaźnik: " + metric.label + " ▾")
                }
                DropdownMenu(expanded = metricMenu, onDismissRequest = { metricMenu = false }) {
                    UnifiedSportProgressSupport.Metric.values().forEach { item ->
                        DropdownMenuItem(text = { Text(item.label) }, modifier = Modifier.testTag("unified_metric_" + item.name),
                            onClick = { metricName = item.name; metricMenu = false })
                    }
                }
            }
            if (metric == UnifiedSportProgressSupport.Metric.STRENGTH && availableExercises.isNotEmpty()) {
                Box {
                    OutlinedButton(onClick = { exerciseMenu = true }, modifier = Modifier.fillMaxWidth().testTag("unified_progress_exercise")) {
                        Text("Ćwiczenie: " + exercise.orEmpty() + " ▾")
                    }
                    DropdownMenu(expanded = exerciseMenu, onDismissRequest = { exerciseMenu = false }) {
                        availableExercises.forEach { name -> DropdownMenuItem(text = { Text(name) }, onClick = {
                            exerciseName = name; exerciseMenu = false
                        }) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30 to "30 dni", 90 to "90 dni", 0 to "Całość").forEach { (days, title) ->
                    FilterChip(selected = range == days, onClick = { range = days },
                        label = { Text(title) }, modifier = Modifier.testTag("unified_range_$days"))
                }
            }
            if (series == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Wczytuję zapisane dane…", style = MaterialTheme.typography.bodySmall)
            } else {
                Text(series.note, style = MaterialTheme.typography.bodySmall)
                if (series.points.isEmpty()) Text("Brak zapisanych odczytów w tym zakresie.",
                    modifier = Modifier.testTag("unified_progress_empty"))
                else key(metricName, range, exercise) {
                    DatedProgressPlot(series, if (range == 0) series.points.first().date else from, today)
                }
            }
        }
    }
}

private val chartDate = DateTimeFormatter.ofPattern("dd.MM.uuuu")
private fun displayValue(value: Double): String = String.format(Locale.forLanguageTag("pl-PL"), "%.1f", value)
    .trimEnd('0').trimEnd(',')

@Composable
private fun DatedProgressPlot(series: UnifiedSportProgressSupport.Series, from: LocalDate, through: LocalDate) {
    val points = series.points
    val axis = UnifiedSportProgressSupport.axis(points, from, through) ?: return
    var selectedDate by rememberSaveable { mutableStateOf("") }
    val selectedIndex = points.indexOfFirst { it.date.toString() == selectedDate }.takeIf { it >= 0 } ?: points.lastIndex
    val selected = points[selectedIndex]
    val color = MaterialTheme.colorScheme.primary
    val guides = MaterialTheme.colorScheme.outlineVariant
    Text(displayValue(selected.value) + " " + series.unit + " • " + selected.date.format(chartDate),
        style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("unified_progress_selected"))
    Text(selected.source, style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("unified_progress_source"))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.widthIn(min = 46.dp).height(144.dp),
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            listOf(axis.max, (axis.min + axis.max) / 2, axis.min).forEach { v ->
                Text(displayValue(v), style = MaterialTheme.typography.labelSmall)
            }
        }
        Canvas(Modifier.weight(1f).height(144.dp)
            .testTag("unified_progress_plot")
            .semantics { contentDescription = "Zapisane punkty: ${points.size}. Braki w dniach nie są uzupełniane." }
            .pointerInput(points, axis) {
                detectTapGestures { touch ->
                    val pad = 6.dp.toPx()
                    val fraction = ((touch.x - pad) / (size.width - pad * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    selectedDate = points.minBy { abs(axis.x(it.date) - fraction) }.date.toString()
                }
            }) {
            val pad = 6.dp.toPx()
            val width = (size.width - pad * 2f).coerceAtLeast(1f)
            val height = (size.height - pad * 2f).coerceAtLeast(1f)
            for (fraction in listOf(0f, .5f, 1f)) {
                val y = pad + fraction * height
                drawLine(guides, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 1.dp.toPx())
            }
            fun position(point: UnifiedSportProgressSupport.Point) =
                Offset(pad + axis.x(point.date) * width, pad + axis.y(point.value) * height)
            // A line connects only adjacent observed calendar days. There is no invented
            // intermediate value, and dates with no readings are intentionally blank.
            points.zipWithNext().forEach { (a, b) ->
                if (a.date.plusDays(1) == b.date) drawLine(color, position(a), position(b), strokeWidth = 2.dp.toPx())
            }
            points.forEach { point ->
                drawCircle(color, radius = if (point.date == selected.date) 5.dp.toPx() else 3.dp.toPx(),
                    center = position(point))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(from.format(chartDate), style = MaterialTheme.typography.labelSmall)
        Text(through.format(chartDate), style = MaterialTheme.typography.labelSmall)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(enabled = selectedIndex > 0, onClick = { selectedDate = points[selectedIndex - 1].date.toString() },
            modifier = Modifier.testTag("unified_progress_previous")) { Text("‹ Starszy") }
        Text("${selectedIndex + 1}/${points.size}", style = MaterialTheme.typography.labelMedium)
        TextButton(enabled = selectedIndex < points.lastIndex, onClick = { selectedDate = points[selectedIndex + 1].date.toString() },
            modifier = Modifier.testTag("unified_progress_next")) { Text("Nowszy ›") }
    }
}
