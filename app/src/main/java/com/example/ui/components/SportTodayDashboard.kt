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
    onDay: (LocalDate) -> Unit = { onPlan() },
    busy: Boolean = false,
    onPrimaryPlan: (SportPlan, String) -> Unit = { _, _ -> onStart() },
    onOpenSession: (String) -> Unit = { onStart() },
    onResume: (WorkoutSession) -> Unit = { onStart() },
    onUnlinkActivity: ((String) -> Unit)? = null,
    onLinkActivity: (String, String) -> Unit = { _, _ -> },
    onRefresh: (() -> Unit)? = null,
    videoActions: PostStrengthVideoActions? = null,
    refreshing: Boolean = busy) {
    val summary = remember(today, data, workouts) { SportTodaySupport.build(today, data, workouts) }
    val finishedPlans = summary.sessions.count { it.status == TodaySessionStatus.COMPLETE }
    val recordedToday = remember(data.history, today) { ActivityRecoverySupport.daySessions(data, today) }
    val active = summary.activeWorkout
    val next = summary.nextSession
    val activeRow = active?.let { workout ->
        summary.sessions.firstOrNull { row ->
            row.status == TodaySessionStatus.ACTIVE && workout.date == row.plan.date &&
                (if (workout.plannedSessionId.isNotBlank()) workout.plannedSessionId == row.plan.sessionId
                else row.plan.sessionId.isBlank() && workout.title == row.plan.title)
        }
    }
    val restOnly = summary.isRestDay && summary.sessions.isEmpty() && active == null
    val latestStrength = remember(today, workouts) { SportTodaySupport.latestCompletedStrength(today, workouts) }
    val readiness = remember(today, data, workouts) { SportRecoveryAssessment.estimate(data, today, workouts) }
    var cardioWorkoutId by rememberSaveable(today.toString()) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().testTag("sport5_today_dashboard"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MangoCard(Modifier.fillMaxWidth().testTag("sport_today_next_session")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!restOnly) FitMangoAssetIcon(com.example.R.drawable.fit_mango_3d_strength,
                        modifier = Modifier.size(32.dp).testTag("mango_strength_art"))
                    Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("pl"))),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                }
                if (active != null && activeRow == null) {
                    // A session from another date or outside the day's plan stays resumable.
                    Text("Trening w toku · ${active.title}", style = MaterialTheme.typography.titleSmall)
                    Text("Zapisano ${active.entries.count { it.done }} / ${active.entries.size} serii",
                        style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { onResume(active) }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag("sport5_start")) {
                        Text("Wróć do treningu")
                    }
                }
                if (restOnly) SportRestDayArt()
                if (summary.isRestDay && !restOnly) {
                    Text("🌿 Zaplanowana regeneracja • pozostałe sesje zachowane",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sport_today_marked_recovery"))
                }
                if (summary.sessions.isEmpty()) {
                    if (!restOnly) Text("Brak zaplanowanej sesji",
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onPlan,
                        modifier = Modifier.fillMaxWidth().then(if (active == null) Modifier.testTag("sport5_start") else Modifier)) {
                        Text("Zobacz plan")
                    }
                } else {
                    Text("Sesje z planu: $finishedPlans / ${summary.sessions.size}",
                        style = MaterialTheme.typography.titleSmall)
                    val completed by animateFloatAsState(
                        targetValue = finishedPlans.toFloat() / summary.sessions.size,
                        animationSpec = tween(if (LocalReducedMangoMotion.current) 0 else 280),
                        label = "sport sessions completed",
                    )
                    LinearProgressIndicator(progress = { completed },
                        modifier = Modifier.fillMaxWidth().testTag("sport_today_completion"))
                    summary.sessions.forEach { row ->
                        val resume = active != null && activeRow?.key == row.key
                        val start = active == null && next?.key == row.key
                        OutlinedCard(onClick = { onOpenSession(row.key) }, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().testTag("sport_today_session_${row.key}")) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SportBadge(sportGlyph(row.kind), selected = resume || start, diameter = 32.dp)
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
                                    Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = "Szczegóły sesji")
                                }
                                if (resume || start) {
                                    if (start && row.plan.exercises.isNotEmpty())
                                        MangoStrengthPreparation(row.plan, today, today, workouts, data, readiness)
                                    if (resume && active != null) Text(
                                        "Zapisano ${active.entries.count { it.done }} / ${active.entries.size} serii",
                                        style = MaterialTheme.typography.bodySmall)
                                    Button(onClick = {
                                        if (resume && active != null) onResume(active)
                                        else onPrimaryPlan(row.plan, row.key)
                                    }, enabled = !busy,
                                        modifier = Modifier.fillMaxWidth().testTag("sport5_start")) {
                                        Text(when {
                                            resume -> "Wróć do treningu"
                                            row.plan.exercises.isNotEmpty() -> "Rozpocznij trening"
                                            else -> "Otwórz sesję"
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // One compact link to the existing recovery section, no duplicate full card.
        TextButton(onClick = onRecovery, modifier = Modifier.fillMaxWidth().testTag("sport_today_readiness")) {
            Text("Regeneracja: ${readiness.recommendation.label}")
        }
        // Optional preparation for the next pending session; never a scheduled/logged activity.
        if (active == null && next != null) SportWarmupGuide(next.plan, busy)
        val lighterWeek = remember(today, data, workouts) { SportRecoveryAssessment.lighterWeek(data, today, workouts) }
        if (lighterWeek != null) {
            MangoCard(Modifier.fillMaxWidth().testTag("sport_today_lighter_week")) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Rozważ lżejszy tydzień", style = MaterialTheme.typography.titleSmall)
                    Text(lighterWeek.evidence, style = MaterialTheme.typography.bodySmall)
                    Text(lighterWeek.advice, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onRecovery, modifier = Modifier.testTag("sport_today_lighter_week_details")) {
                        Text("Regeneracja")
                    }
                }
            }
        }
        if (active == null && latestStrength != null) {
            OutlinedButton(onClick = { cardioWorkoutId = latestStrength.id },
                modifier = Modifier.fillMaxWidth().testTag("sport_today_post_strength_cardio")) {
                SportBadge(SportGlyph.TREADMILL, diameter = 26.dp)
                Spacer(Modifier.width(8.dp))
                Text("Cardio po siłowym · 20 min")
            }
        }
        PostStrengthVideoAttendanceList(data, workouts, today, busy, videoActions)
        // The watch card is the sole measured activity list for today; no duplicate latest
        // record in the sync status and no per-plan link buttons on this overview.
        SportWatchSyncStatus(data, workouts, busy, showLatestRecord = false,
            onRefresh = onRefresh, onLink = onLinkActivity, refreshing = refreshing)
        if (recordedToday.isNotEmpty()) {
            SportWatchActivities(recordedToday, data, workouts, busy, onUnlinkActivity,
                compact = true, onLink = onLinkActivity)
        } else {
            Text("Brak zapisanych aktywności na ten dzień.", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("sport_today_no_watch_records"))
        }
        // Daily step count is useful here; weekly statistics and history live in Postępy.
        Text("Kroki: ${resolvedSteps?.toString() ?: "brak odczytu"}",
            style = MaterialTheme.typography.bodyMedium)
    }
    val cardioWorkout = workouts.firstOrNull { it.id == cardioWorkoutId && it.ended > 0L && it.entries.any { e -> e.done } }
    if (cardioWorkout != null) {
        AlertDialog(onDismissRequest = { cardioWorkoutId = null },
            title = { Text("Cardio po: ${cardioWorkout.title}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PostStrengthTreadmillCard(cardioWorkout, workouts, onDismiss = { cardioWorkoutId = null },
                        sportsData = data, videoActions = videoActions, videoBusy = busy)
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
    onSelectDay: (LocalDate) -> Unit, onOpenDay: (LocalDate) -> Unit,
    onRecoveryDay: ((LocalDate, Boolean) -> Unit)? = null, recoveryBusy: Boolean = false) {
    val weekStart = selectedDay.minusDays((selectedDay.dayOfWeek.value - 1).toLong())
    val dayPlans = remember(data.plans, selectedDay) { data.plans.filter { it.date == selectedDay.toString() } }
    val recordedActivities = remember(data.history, selectedDay) { ActivityRecoverySupport.daySessions(data, selectedDay) }
    val recoveryMarked = dayPlans.any { it.rest }
    val confirmed = remember(dayPlans, data) { dayPlans.count { PlannedActivityMatching.match(it, data) != null } }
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
            SportCalendarDateButton(selectedDay, "Wybierz datę", "sport_week_calendar", onDate = onSelectDay)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                (0..6).forEach { offset ->
                    val day = weekStart.plusDays(offset.toLong())
                    val plans = remember(data.plans, day) { data.plans.filter { it.date == day.toString() } }
                    OutlinedCard(onClick = { onSelectDay(day) },
                        colors = CardDefaults.outlinedCardColors(containerColor = if (day == selectedDay)
                            MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                        modifier = Modifier.weight(1f).testTag("sport_plan_day_$day")) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(listOf("Pn","Wt","Śr","Cz","Pt","So","Nd")[offset], style = MaterialTheme.typography.labelSmall)
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall)
                            SportCalendarGlyphs(plans.sortedByDescending { it.rest })
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(selectedDay.format(DateTimeFormatter.ofPattern("EEEE, dd.MM", Locale("pl"))),
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (selectedDay != today) TextButton(onClick = { onSelectDay(today) }) { Text("Do dziś") }
            }
            if (dayPlans.isEmpty())
                Text("Brak zaplanowanych treningów", style = MaterialTheme.typography.bodyMedium)
            dayPlans.forEachIndexed { planIndex, plan ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SportBadge(if (plan.rest) SportGlyph.REST else sportGlyph(SportTodaySupport.kind(plan)), diameter = 24.dp)
                        Column(Modifier.weight(1f)) {
                            Text(if (plan.rest) "Regeneracja" else plan.title, style = MaterialTheme.typography.titleSmall)
                            Text(listOfNotNull(plan.category.takeUnless { plan.rest }, plan.targetDistanceKm?.let { "$it km" },
                                plan.targetMinutes?.let { "$it min" }, MangoWorkoutInsights.plannedStatus(plan, data, workouts))
                                .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    key(plan.sessionId, plan.title, plan.date, planIndex) { StrengthPlanPreview(plan) }
                }
            }
            if (recordedActivities.isNotEmpty()) Text("Z dziennika / zegarka: ${recordedActivities.size} • powiązane z planem: $confirmed",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { onOpenDay(selectedDay) }, modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Otwórz dzień") }
            if (onRecoveryDay != null) {
                TextButton(onClick = { onRecoveryDay(selectedDay, !recoveryMarked) },
                    enabled = !recoveryBusy, modifier = Modifier.fillMaxWidth().testTag("sport_toggle_recovery_day")) {
                    Text(if (recoveryMarked) "🌿 Cofnij dzień regeneracji" else "🌿 Zaplanuj regenerację")
                }
                if (recoveryMarked) {
                    Text(if (dayPlans.any { !it.rest })
                        "Regeneracja zaplanowana. Sesje nadal są w planie; możesz je przenieść osobno."
                        else "Regeneracja zaplanowana. Aktywności i kroki nadal są odczytywane z zegarka.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sport_recovery_day_note"))
                }
            }
        }
    }
}
