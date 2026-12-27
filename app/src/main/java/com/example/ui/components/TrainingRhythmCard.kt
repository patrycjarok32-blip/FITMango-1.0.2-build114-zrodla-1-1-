package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Rolling six local calendar weeks. The current week counts only already-recorded activity. */
@Composable
internal fun TrainingRhythmCard(data: SportsData, workouts: List<WorkoutSession>, today: LocalDate) {
    val weeks by produceState<List<TrainingRhythmWeek>?>(null, data, workouts, today) {
        value = withContext(Dispatchers.Default) {
            TrainingRhythmSupport.weeks(today,
                CompletedSportFacts.rows(data, workouts, TrainingRhythmSupport.startOfPath(today), today))
        }
    }
    val ready = weeks ?: return
    TrainingRhythmTimeline(ready, today)
}

@Composable
internal fun TrainingRhythmTimeline(weeks: List<TrainingRhythmWeek>, today: LocalDate) {
    val reducedMotion = LocalReducedMangoMotion.current
    val pulse = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(weeks) }
    var pulsingWeek by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(weeks, reducedMotion) {
        val addedWeek = TrainingRhythmSupport.addedWeek(previous, weeks)
        previous = weeks
        pulsingWeek = null
        pulse.snapTo(1f)
        if (!reducedMotion && addedWeek != null) {
            pulsingWeek = addedWeek
            pulse.animateTo(1.24f, tween(110))
            pulse.animateTo(1f, tween(180))
            pulsingWeek = null
        }
    }
    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedWeek by rememberSaveable { mutableStateOf<String?>(null) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("dd.MM") }
    val visibleWeeks = if (historyExpanded) weeks else weeks.filter { it.current }
    MangoCard(Modifier.fillMaxWidth().testTag("training_rhythm_path")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SportBadge(SportGlyph.PROGRESS, diameter = 30.dp)
                Text("Ścieżka rytmu", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    historyExpanded = !historyExpanded
                    if (!historyExpanded && weeks.firstOrNull()?.from?.toString() != selectedWeek) selectedWeek = null
                }, modifier = Modifier.testTag("training_rhythm_toggle_history")) {
                    Text(if (historyExpanded) "Zwiń" else "Rozwiń historię")
                }
            }
            Text(if (historyExpanded) "Ostatnie 6 tygodni · od najnowszego" else "Bieżący tydzień",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column {
                visibleWeeks.forEachIndexed { index, week ->
                    val staticMarker = week.from != pulsingWeek || reducedMotion
                    val through = if (week.current) today.coerceAtMost(week.through) else week.through
                    val expanded = selectedWeek == week.from.toString()
                    RhythmWeekRow(week, "${week.from.format(dateFormat)}–${through.format(dateFormat)}",
                        linkBack = index > 0, linkForward = index < visibleWeeks.lastIndex,
                        markerScale = if (staticMarker) 1f else pulse.value,
                        expanded = expanded,
                        onToggle = { selectedWeek = if (expanded) null else week.from.toString() })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RhythmWeekRow(
    week: TrainingRhythmWeek, dates: String, linkBack: Boolean, linkForward: Boolean,
    markerScale: Float, expanded: Boolean, onToggle: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dot = if (week.sessions > 0) colors.primary else colors.onSurfaceVariant
    val line = colors.outlineVariant
    Row(
        Modifier.fillMaxWidth().testTag("training_rhythm_week_${week.from}").drawBehind {
            val inset = 9.5.dp.toPx()
            val x = if (layoutDirection == LayoutDirection.Ltr) inset else size.width - inset
            val centerY = 14.dp.toPx()
            if (linkBack) drawLine(line, Offset(x, 0f), Offset(x, centerY), 1.dp.toPx())
            if (linkForward) drawLine(line, Offset(x, centerY), Offset(x, size.height), 1.dp.toPx())
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(19.dp).padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
            Canvas(Modifier.size(12.dp).graphicsLayer { scaleX = markerScale; scaleY = markerScale }) {
                drawCircle(colors.surface)
                if (week.sessions > 0) drawCircle(dot, radius = size.minDimension * .4f)
                else drawCircle(dot, radius = size.minDimension * .36f, style = Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.weight(1f).padding(top = 5.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().clickable(enabled = week.sessions > 0, onClick = onToggle)
                    .testTag("training_rhythm_open_${week.from}"),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (week.current) "$dates · w toku" else dates, style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f).then(if (week.current) Modifier.testTag("training_rhythm_current_week") else Modifier))
                if (week.sessions > 0) Text(if (expanded) "Zwiń −" else "Szczegóły +",
                    color = colors.primary, style = MaterialTheme.typography.labelMedium)
            }
            if (week.sessions == 0) {
                Text("Brak zapisanych sesji", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            } else {
                val duration = when {
                    week.timedSessions == 0 -> "Czas: brak odczytu"
                    week.timedSessions < week.sessions -> "${week.minutes} min (${week.timedSessions}/${week.sessions} sesji)"
                    else -> "${week.minutes} min"
                }
                Text("Sesje: ${week.sessions} · $duration · Aktywne dni: ${week.activeDays}",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("training_rhythm_summary_${week.from}"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    week.counts.toSortedMap().forEach { (kind, count) ->
                        val (label, glyph) = rhythmBadge(kind)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            SportBadge(glyph, diameter = 22.dp)
                            Text("$label: $count", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (expanded) {
                    Column(Modifier.fillMaxWidth().testTag("training_rhythm_details_${week.from}"),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        HorizontalDivider(color = colors.outlineVariant)
                        week.activities.forEach { activity -> RhythmActivityRow(activity) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RhythmActivityRow(activity: CompletedSportFact) {
    val (label, glyph) = rhythmBadge(activity.kind)
    val zone = remember { ZoneId.systemDefault() }
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE dd.MM", Locale.forLanguageTag("pl-PL")) }
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val time = activity.startedAtMillis?.let { Instant.ofEpochMilli(it).atZone(zone).format(timeFormat) }
    val details = listOfNotNull(activity.date.format(dayFormat), time,
        activity.minutes?.takeIf { it > 0 }?.let { "$it min" } ?: "czas nieznany",
        activity.distanceKm?.takeIf { it.isFinite() && it > 0 }?.let { String.format(Locale.forLanguageTag("pl-PL"), "%.2f km", it) })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SportBadge(glyph, diameter = 24.dp)
        Column(Modifier.weight(1f)) {
            Text(activity.title?.takeIf { it.isNotBlank() && !it.equals(label, ignoreCase = true) }?.let { "$label · $it" } ?: label,
                style = MaterialTheme.typography.labelMedium)
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun rhythmBadge(kind: CompletedSportKind): Pair<String, SportGlyph> = when (kind.name) {
    "STRENGTH" -> "Siła" to SportGlyph.STRENGTH
    "RUN" -> "Bieg" to SportGlyph.RUN
    "MOBILITY" -> "Mobilność" to SportGlyph.MOBILITY
    "BIKE", "CYCLING" -> "Rower" to SportGlyph.BIKE
    "WALK" -> "Spacer" to SportGlyph.WALK
    "TREADMILL" -> "Bieżnia" to SportGlyph.TREADMILL
    "CARDIO" -> "Cardio" to SportGlyph.CARDIO
    else -> "Inne" to SportGlyph.OTHER
}
