package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Navigation-only dashboard; all existing sports and challenge stores remain untouched. */
@Composable
fun SportTodayDashboard(today: LocalDate, data: SportsData,
    workouts: List<WorkoutSession>, resolvedSteps: Long?,
    onStart: () -> Unit, onPlan: () -> Unit, onRecovery: () -> Unit, onHistory: () -> Unit,
    onAdd: () -> Unit = onPlan, onDay: (LocalDate) -> Unit = { onPlan() },
    busy: Boolean = false,
    onPrimaryPlan: (SportPlan, String) -> Unit = { _, _ -> onStart() },
    onOpenSession: (String) -> Unit = { onStart() },
    onResume: (WorkoutSession) -> Unit = { onStart() },
    onUnlinkActivity: ((String) -> Unit)? = null,
    onLinkActivity: (String, String) -> Unit = { _, _ -> }) {
    val summary = remember(today, data, workouts) { SportTodaySupport.build(today, data, workouts) }
    val finishedPlans = summary.sessions.count { it.status == TodaySessionStatus.COMPLETE }
    val recordedToday = ActivityRecoverySupport.daySessions(data, today)
    val recordedMinutes = ActivityRecoverySupport.dayMinutes(data, today)
    val active = summary.activeWorkout
    val next = summary.nextSession
    val restOnly = summary.isRestDay && summary.sessions.isEmpty() && active == null
    var showRecorded by rememberSaveable { mutableStateOf(false) }
    val latestStrength = remember(today, workouts) { SportTodaySupport.latestCompletedStrength(today, workouts) }
    var cardioWorkoutId by rememberSaveable(today.toString()) { mutableStateOf<String?>(null) }
    MangoCard(Modifier.fillMaxWidth().testTag("sport5_today_dashboard")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("pl"))),
                style = MaterialTheme.typography.titleMedium)

            Card(
                modifier = Modifier.fillMaxWidth().testTag("sport_today_next_session"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (restOnly) SportRestDayArt()
                    else Text(when {
                        active != null -> "Trening w toku"
                        next != null -> "Następna sesja"
                        summary.sessions.isNotEmpty() -> "Plan na dziś zaliczony"
                        summary.isRestDay -> "Dzień regeneracji"
                        else -> "Brak zaplanowanej sesji"
                    }, style = MaterialTheme.typography.labelLarge)
                    if (active != null || next != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val glyph = next?.takeIf { active == null }?.kind?.let(::sportGlyph) ?: SportGlyph.STRENGTH
                            val clay = sportClayFor(glyph)
                            if (clay != null) SportClaySticker(clay, size = 36.dp)
                            else SportBadge(glyph, selected = true, diameter = 36.dp)
                            Text(active?.title ?: next?.plan?.title.orEmpty(), style = MaterialTheme.typography.titleLarge)
                        }
                        if (active != null) Text("Zapisano ${active.entries.count { it.done }} / ${active.entries.size} serii", style = MaterialTheme.typography.bodySmall)
                        else if (next != null) Text(sessionDetails(next), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            when {
                                active != null -> onResume(active)
                                next != null -> onPrimaryPlan(next.plan, next.key)
                                summary.sessions.isNotEmpty() || summary.isRestDay -> onPlan()
                                else -> onAdd()
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag("sport5_start"),
                    ) {
                        Text(when {
                            active != null -> "Wróć do treningu"
                            next?.plan?.exercises?.isNotEmpty() == true -> "Rozpocznij trening"
                            next != null -> "Otwórz sesję"
                            summary.sessions.isNotEmpty() || summary.isRestDay -> "Zobacz plan"
                            else -> "Dodaj sesję"
                        })
                    }
                }
            }
            if (active == null && latestStrength != null) {
                OutlinedButton(onClick = { cardioWorkoutId = latestStrength.id },
                    modifier = Modifier.fillMaxWidth().testTag("sport_today_post_strength_cardio")) {
                    Text("Cardio po siłowym · 20 min")
                }
            }
            SportWatchSyncStatus(data, workouts, busy, onLinkActivity)
            if (recordedToday.isNotEmpty()) {
                TextButton(onClick = { showRecorded = !showRecorded }, modifier = Modifier.testTag("sport_recorded_toggle")) {
                    Text(if (showRecorded) "Ukryj aktywności" else "Aktywności z zegarka / dziennika (${recordedToday.size})")
                }
            }
            if (recordedToday.isNotEmpty() && showRecorded) {
                SportWatchActivities(recordedToday, data, workouts, busy, onUnlinkActivity, onLinkActivity)
            }
            if (!restOnly) Text("Sesje z planu: $finishedPlans / ${summary.sessions.size}",
                style = MaterialTheme.typography.titleSmall)
            if (summary.sessions.isNotEmpty()) {
                val completed by animateFloatAsState(
                    targetValue = finishedPlans.toFloat() / summary.sessions.size,
                    animationSpec = tween(if (LocalReducedMangoMotion.current) 0 else 280),
                    label = "sport sessions completed",
                )
                LinearProgressIndicator(progress = { completed },
                    modifier = Modifier.fillMaxWidth().testTag("sport_today_completion"))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (active != null || summary.sessions.isNotEmpty() || summary.isRestDay) {
                    OutlinedButton(onClick = onAdd, enabled = !busy,
                        modifier = Modifier.weight(1f).testTag("sport7_add"),
                        contentPadding = PaddingValues(horizontal = 6.dp)) { Text("＋ Dodaj sesję") }
                }
                OutlinedButton(onClick = onRecovery, modifier = Modifier.weight(1f).testTag("sport_today_recovery"),
                    contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Regeneracja") }
            }
            summary.sessions.forEach { row ->
                OutlinedCard(onClick = { onOpenSession(row.key) }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("sport_today_session_${row.key}")) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SportBadge(sportGlyph(row.kind), selected = row.status == TodaySessionStatus.ACTIVE, diameter = 30.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(row.plan.title, style = MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(sessionDetails(row), style = MaterialTheme.typography.bodySmall)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(when (row.status) {
                                    TodaySessionStatus.COMPLETE -> Icons.Outlined.CheckCircleOutline
                                    TodaySessionStatus.ACTIVE -> Icons.Outlined.PlayCircleOutline
                                    TodaySessionStatus.PLANNED -> Icons.Outlined.RadioButtonUnchecked
                                }, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(row.status.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null)
                    }
                }
                PlanWatchLinkAction(row.plan, data, workouts, busy, onLinkActivity)
            }
            Text("Kroki: ${resolvedSteps?.toString() ?: "brak odczytu"} • Sesje: $recordedMinutes min",
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onHistory, modifier = Modifier.testTag("sport_today_history")) { Text("Historia treningów") }
            Text("Ten tydzień", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
                (0..6).forEach { offset ->
                    val day = monday.plusDays(offset.toLong())
                    val dayPlans = data.plans.filter { it.date == day.toString() }
                    OutlinedCard(onClick = { onDay(day) }, modifier = Modifier.weight(1f).testTag("sport7_day_$day")) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(listOf("Pn","Wt","Śr","Cz","Pt","So","Nd")[offset], style = MaterialTheme.typography.labelSmall)
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall)
                            SportCalendarGlyphs(dayPlans)
                        }
                    }
                }
            }
            Text("Dotknij dnia, aby otworzyć plan.", style = MaterialTheme.typography.labelSmall)
        }
    }
    val cardioWorkout = workouts.firstOrNull { it.id == cardioWorkoutId && it.ended > 0L && it.entries.any { e -> e.done } }
    if (cardioWorkout != null) {
        AlertDialog(onDismissRequest = { cardioWorkoutId = null },
            title = { Text("Cardio po: ${cardioWorkout.title}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PostStrengthTreadmillCard(cardioWorkout, workouts, onDismiss = { cardioWorkoutId = null })
                }
            },
            confirmButton = { TextButton(onClick = { cardioWorkoutId = null }) { Text("Wróć do dnia") } })
    }
}


private fun sessionDetails(row: TodaySessionRow): String = listOfNotNull(
    row.kind.label,
    row.plan.exercises.takeIf { it.isNotEmpty() }?.let { "${it.size} ćw. · ${it.sumOf { exercise -> exercise.sets }} serii" },
    row.plan.targetMinutes?.let { "$it min" },
    row.plan.targetDistanceKm?.let { "$it km" } ?: row.plan.distanceRange.takeIf { it.isNotBlank() },
).joinToString(" • ")


@Composable
internal fun SportSectionNavigation(selected: String, onSelect: (String) -> Unit) {
    val options = listOf("today" to "Dzisiaj", "training" to "Plan", "session" to "Trening", "progress" to "Postępy")
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rows = if (maxWidth < 320.dp || fontScale > 1.15f) options.chunked(2) else listOf(options)
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { (key, label) ->
                        FilterChip(selected = selected == key, onClick = { onSelect(key) },
                            label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sport_${key}_tab"))
                    }
                }
            }
        }
    }
}


@Composable
internal fun SportWeekPanel(today: LocalDate, selectedDay: LocalDate, data: SportsData, workouts: List<WorkoutSession>,
    onSelectDay: (LocalDate) -> Unit, onOpenDay: (LocalDate) -> Unit, onAddDay: (LocalDate) -> Unit) {
    val weekStart = selectedDay.minusDays((selectedDay.dayOfWeek.value - 1).toLong())
    val dayPlans = data.plans.filter { it.date == selectedDay.toString() }
    val recordedActivities = ActivityRecoverySupport.daySessions(data, selectedDay)
    val confirmed = dayPlans.count { PlannedActivityMatching.match(it, data) != null }
    val fmt = DateTimeFormatter.ofPattern("dd.MM")
    MangoCard(Modifier.fillMaxWidth().testTag("sport_compact_week")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onSelectDay(selectedDay.minusWeeks(1)) }, modifier = Modifier.testTag("sport_week_previous")) {
                    Icon(Icons.Outlined.KeyboardArrowLeft, contentDescription = "Poprzedni tydzień")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Plan tygodnia", style = MaterialTheme.typography.titleMedium)
                    Text("${weekStart.format(fmt)} – ${weekStart.plusDays(6).format(fmt)}", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { onSelectDay(selectedDay.plusWeeks(1)) }, modifier = Modifier.testTag("sport_week_next")) {
                    Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = "Następny tydzień")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                (0..6).forEach { offset ->
                    val day = weekStart.plusDays(offset.toLong())
                    val plans = data.plans.filter { it.date == day.toString() }
                    OutlinedCard(onClick = { onSelectDay(day) },
                        colors = CardDefaults.outlinedCardColors(containerColor = if (day == selectedDay)
                            MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                        modifier = Modifier.weight(1f).testTag("sport_plan_day_$day")) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(listOf("Pn","Wt","Śr","Cz","Pt","So","Nd")[offset], style = MaterialTheme.typography.labelSmall)
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall)
                            SportCalendarGlyphs(plans)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(selectedDay.format(DateTimeFormatter.ofPattern("EEEE, dd.MM", Locale("pl"))),
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (selectedDay != today) TextButton(onClick = { onSelectDay(today) }) { Text("Do dziś") }
            }
            if (dayPlans.isEmpty()) Text("Brak zaplanowanych treningów", style = MaterialTheme.typography.bodyMedium)
            dayPlans.forEach { plan ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SportBadge(if (plan.rest) SportGlyph.REST else sportGlyph(SportTodaySupport.kind(plan)), diameter = 24.dp)
                    Column(Modifier.weight(1f)) {
                        Text(if (plan.rest) "Regeneracja" else plan.title, style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(plan.category.takeUnless { plan.rest }, plan.targetDistanceKm?.let { "$it km" },
                            plan.targetMinutes?.let { "$it min" }, MangoWorkoutInsights.plannedStatus(plan, data, workouts))
                            .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (recordedActivities.isNotEmpty()) Text("Z dziennika / zegarka: ${recordedActivities.size} • powiązane z planem: $confirmed",
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpenDay(selectedDay) }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Otwórz dzień") }
                Button(onClick = { onAddDay(selectedDay) }, modifier = Modifier.weight(1f).testTag("add_training_day_${selectedDay}"),
                    contentPadding = PaddingValues(horizontal = 6.dp)) { Text("＋ Dodaj sesję") }
            }
        }
    }
}
