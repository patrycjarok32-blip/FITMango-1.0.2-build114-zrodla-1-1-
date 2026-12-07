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
    onLinkActivity: (String, String) -> Unit = { _, _ -> }) {
    val summary = remember(today, data, workouts) { SportTodaySupport.build(today, data, workouts) }
    val finishedPlans = summary.sessions.count { it.status == TodaySessionStatus.COMPLETE }
    val recordedToday = ActivityRecoverySupport.daySessions(data, today)
    val recordedMinutes = ActivityRecoverySupport.dayMinutes(data, today)
    val active = summary.activeWorkout
    val next = summary.nextSession
    val restOnly = summary.isRestDay && summary.sessions.isEmpty() && active == null
    var showRecorded by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    MangoCard(Modifier.fillMaxWidth().testTag("sport5_today_dashboard")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MangoIllustratedTitle(com.example.R.drawable.fit_icon_mass, size = 34.dp) {
                Text("Trening • Dzisiaj", style = MaterialTheme.typography.titleLarge)
            }
            Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("pl"))))
            SportWatchSyncStatus(data, workouts, busy, onLinkActivity)

            Card(
                modifier = Modifier.fillMaxWidth().testTag("sport_today_next_session"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            if (clay != null) SportClaySticker(clay, size = 52.dp)
                            else SportBadge(glyph, selected = true, diameter = 44.dp)
                            Text(active?.title ?: next?.plan?.title.orEmpty(), style = MaterialTheme.typography.titleLarge)
                        }
                        if (active != null) Text("Zapisane serie i postęp czekają na Ciebie.", style = MaterialTheme.typography.bodySmall)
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
            summary.sessions.forEach { row ->
                OutlinedCard(onClick = { onOpenSession(row.key) }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("sport_today_session_${row.key}")) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SportBadge(sportGlyph(row.kind), selected = row.status == TodaySessionStatus.ACTIVE)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
            }
            Text("Kroki: ${resolvedSteps?.toString() ?: "brak odczytu"} • Sesje: $recordedMinutes min",
                style = MaterialTheme.typography.titleMedium)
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
            Text("Ikony pokazują typy zaplanowanych sesji. Dotknij dnia, aby zobaczyć szczegóły.", style = MaterialTheme.typography.labelSmall)
            if (recordedToday.isNotEmpty()) {
                TextButton(onClick = { showRecorded = !showRecorded }, modifier = Modifier.testTag("sport_recorded_toggle")) { Text(if (showRecorded) "Ukryj aktywności" else "Aktywności z zegarka / dziennika (${recordedToday.size})") }
            }
            if (recordedToday.isNotEmpty() && showRecorded) {
                SportWatchActivities(recordedToday, data, workouts, busy, onLinkActivity)
            }
            TextButton(onClick = { showMore = !showMore }) { Text(if (showMore) "Mniej opcji" else "Więcej opcji") }
            if (showMore) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPlan, modifier = Modifier.weight(1f)) { Text("Edytuj plan") }
                OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) { Text("Historia") }
            }
            OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().testTag("sport7_add")) { Icon(Icons.Outlined.Add, contentDescription = null); Text("Dodaj jednostkę") }
            TextButton(onClick = onRecovery) { Text("🌿 Samopoczucie i regeneracja") }
            }
        }
    }
}


private fun sessionDetails(row: TodaySessionRow): String = listOfNotNull(
    row.kind.label,
    row.plan.targetMinutes?.let { "$it min" },
    row.plan.targetDistanceKm?.let { "$it km" } ?: row.plan.distanceRange.takeIf { it.isNotBlank() },
).joinToString(" • ")
