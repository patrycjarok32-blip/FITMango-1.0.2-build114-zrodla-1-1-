package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun sportTime(millis: Long) = if (millis > 0) Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("dd.MM HH:mm")) else "brak odczytu"

@Composable
fun ActivityTodayCard(data: SportsData, today: LocalDate, current: CurrentActivity? = null) {
    val day = data.daily.find { it.date == today.toString() }
    val summary = remember(data, today) { ActivityRecoverySupport.summary(data, today, today, Instant.now()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Dziś • $today", style = MaterialTheme.typography.titleMedium)
        SportMetricRow(if (current != null) current.steps else day?.steps, summary.minutes,
            if (current != null) current.sleepMinutes else day?.sleepMinutes, sleepLabel = current?.sleepLabel ?: "Sen po pobudce dziś")
        Text("Ruch: czas zapisanych sesji, nie całego ruchu w ciągu dnia.", style = MaterialTheme.typography.bodySmall, color = com.example.ui.theme.GoldAccent)
        var details by rememberSaveable { mutableStateOf(false) }
        TextButton(onClick = { details = !details }) { Text(if (details) "Zwiń źródła i odczyty −" else "Źródła i ostatnia synchronizacja +") }
        if (details) MangoCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Kroki: ${(if (current != null) current.steps else day?.steps)?.toString() ?: "brak odczytu"}", modifier = Modifier.testTag("sport_today_steps"))
            Text("${summary.minutes} min zapisanych sesji • ${summary.sessions} treningów")
            if (day?.sleepEstimated == true) Text("Sen oszacowany z czasu sesji bez pełnych faz.", style = MaterialTheme.typography.bodySmall)
            Text("Treningi odczytano: ${sportTime(data.updated)}\nKroki i sen: ${sportTime(current?.readAt ?: day?.readAt ?: 0)}", style = MaterialTheme.typography.bodySmall)
            day?.let { Text(it.sources, style = MaterialTheme.typography.bodySmall) }
            if (data.readNote.isNotBlank()) Text(data.readNote, style = MaterialTheme.typography.bodySmall)
        } }
    }
}

@Composable
fun RecoveryCard(data: SportsData, today: LocalDate, workouts: List<WorkoutSession> = emptyList()) {
    val readiness = remember(data, today, workouts) { SportRecoveryAssessment.estimate(data, today, workouts) }
    var evidenceExpanded by rememberSaveable(today.toString()) { mutableStateOf(false) }
    MangoCard(Modifier.fillMaxWidth().testTag("sport_readiness")) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitMangoAssetIcon(com.example.R.drawable.fit_mango_3d_recovery, modifier = Modifier.size(32.dp).testTag("mango_recovery_art"))
            Text("Szacunek gotowości do treningu", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        if (RecoveryDayPlanning.isMarked(data, today)) {
            Text("🌿 Regeneracja zaplanowana • ocena nadal oparta na rzeczywistych odczytach.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("readiness_planned_recovery"))
        }
        Text(readiness.recommendation.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("readiness_recommendation"))
        Text(readiness.message)
        Text(readiness.cautionReason ?: readiness.sleepEvidence, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { evidenceExpanded = !evidenceExpanded }, modifier = Modifier.testTag("readiness_details")) {
            Text(if (evidenceExpanded) "Zwiń" else "Dane i szczegóły")
        }
        if (evidenceExpanded) {
            if (readiness.cautionReason != null) Text(readiness.sleepEvidence, style = MaterialTheme.typography.bodySmall)
            Text(readiness.activityEvidence, style = MaterialTheme.typography.bodySmall)
            Text(readiness.trainingEvidence, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("readiness_training_evidence"))
            Text(readiness.stepsEvidence, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("readiness_steps_evidence"))
            Text("Porównanie 7 pełnych dni z poprzednimi 7; sygnały orientacyjne, nie automatyczna zmiana planu.", style = MaterialTheme.typography.labelSmall)
            Text("Ostatni odczyt: ${sportTime(readiness.readAt)} • szacunek, nie ocena samopoczucia ani diagnoza.", style = MaterialTheme.typography.labelSmall)
        }
        HorizontalDivider()
        MuscleRecoveryMap(data, today, workouts)
    } }
    MangoCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SportHeading(androidx.compose.material.icons.Icons.Outlined.Bedtime, "Sen", com.example.ui.theme.WaterAccent)
        val chart by produceState<List<SportGraphicDay>>(emptyList(), data, today) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { SportsGraphicsSupport.days(data, today.minusDays(6), Instant.now()) }
        }
        if (chart.isNotEmpty()) SportSleepChart(chart)
        Text(ActivityRecoverySupport.recovery(data, today), style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        MangoSleepCard(data, today, workouts)
    } }
}
