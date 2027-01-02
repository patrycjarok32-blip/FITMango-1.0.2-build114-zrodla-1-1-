package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.viewmodel.PostStrengthTreadmill

internal data class TreadmillBand(val from: Long, val to: Long, val incline: Int)
internal fun treadmillBands(plan: PostStrengthTreadmill.Plan): List<TreadmillBand> {
    var start = 0L
    return plan.stages.map { stage ->
        val end = start + stage.minutes * 60_000L
        TreadmillBand(start, end, (stage.incline.removeSuffix("%").toIntOrNull() ?: 0).coerceIn(0, 12))
            .also { start = end }
    }
}
internal fun treadmillBandIndex(bands: List<TreadmillBand>, elapsed: Long): Int =
    bands.indexOfFirst { elapsed.coerceAtLeast(0L) < it.to }

/** Width = real interval duration; height = capped guide incline, not a measurement. */
@Composable
internal fun TreadmillStageBands(plan: PostStrengthTreadmill.Plan, elapsed: Long) {
    val bands = remember(plan) { treadmillBands(plan) }
    val total = plan.durationMillis
    if (total <= 0L || bands.isEmpty()) return
    val current = treadmillBandIndex(bands, elapsed)
    val colors = remember { listOf(
        Color(0xFF358B78), Color(0xFFF1B941), Color(0xFFE87946),
        Color(0xFF7F72C6), Color(0xFFCE5673), Color(0xFF38A7B0)
    ) }
    val marker = MaterialTheme.colorScheme.onSurface
    val background = MaterialTheme.colorScheme.surface
    val progress = PostStrengthTreadmill.progress(elapsed, total)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.fillMaxWidth().height(58.dp).testTag("post_strength_treadmill_progress")
            .semantics {
                contentDescription = "Kolorowe etapy marszu, wysokość oznacza nachylenie. " +
                    if (current >= 0) "Etap ${current + 1} z ${bands.size}." else "Marsz zakończony."
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
            }) {
            val baseline = size.height - 3.dp.toPx()
            val gap = 2.dp.toPx()
            val radius = 4.dp.toPx()
            bands.forEachIndexed { index, band ->
                val x0 = size.width * band.from.toFloat() / total
                val x1 = size.width * band.to.toFloat() / total
                val width = (x1 - x0 - gap).coerceAtLeast(1f)
                val height = (27.dp.toPx() + (baseline - 27.dp.toPx()) * band.incline / 12f)
                    .coerceAtMost(baseline)
                val top = baseline - height
                val offset = Offset(x0 + gap / 2f, top)
                val blockSize = Size(width, height)
                drawRoundRect(
                    color = colors[index % colors.size].copy(alpha = if (band.to <= elapsed) 0.52f else 1f),
                    topLeft = offset, size = blockSize, cornerRadius = CornerRadius(radius, radius)
                )
                if (index == current) {
                    drawRoundRect(color = marker, topLeft = offset, size = blockSize,
                        cornerRadius = CornerRadius(radius, radius), style = Stroke(2.dp.toPx()))
                }
            }
            val x = (progress * size.width).coerceIn(2.dp.toPx(), (size.width - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()))
            drawLine(background, Offset(x, 0f), Offset(x, size.height), strokeWidth = 5.dp.toPx())
            drawLine(marker, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0 min", style = MaterialTheme.typography.labelSmall)
            Text("${total / 60_000L} min", style = MaterialTheme.typography.labelSmall)
        }
        Text("Kolory: etapy • wysokość: nachylenie", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun TreadmillStagePanel(plan: PostStrengthTreadmill.Plan, elapsed: Long, running: Boolean) {
    val step = plan.stepAt(elapsed) ?: return
    val stage = step.stage
    val index = treadmillBandIndex(remember(plan) { treadmillBands(plan) }, elapsed)
    val stageTime = PostStrengthTreadmill.formatTime(step.endsAt - elapsed, roundUp = true, duration = plan.durationMillis)
    val totalTime = PostStrengthTreadmill.formatTime(plan.durationMillis - elapsed, roundUp = true, duration = plan.durationMillis)
    val change = running && plan.recentChange(elapsed) != null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${if (running) "Etap" else "Pauza · etap"} ${index + 1}/${plan.stages.size} · ${stage.name}",
            style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("post_strength_treadmill_timer"))
        Text(stageTime, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("treadmill_stage_countdown"))
        val imminent = running && step.next?.settings?.let { it != stage.settings } == true && step.endsAt - elapsed in 1L..5_000L
        Text(if (imminent) "Przygotuj się do zmiany ustawień" else if (step.next != null) "Do zmiany etapu" else "Do końca marszu",
            style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Minęło ${PostStrengthTreadmill.formatTime(elapsed, duration = plan.durationMillis)}",
                style = MaterialTheme.typography.bodySmall)
            Text("Całość: zostało $totalTime", style = MaterialTheme.typography.bodySmall)
        }
        TreadmillStageBands(plan, elapsed)
        Surface(Modifier.fillMaxWidth().testTag(if (change) "post_strength_treadmill_change" else "treadmill_now"),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
            Column(Modifier.padding(12.dp).testTag("post_strength_treadmill_guidance"),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (change) "TERAZ · Zmiana ustawień" else "TERAZ · ustaw ręcznie",
                    style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Prędkość (km/h)", style = MaterialTheme.typography.labelMedium)
                        Text(stage.speed, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("treadmill_now_speed"))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Nachylenie", style = MaterialTheme.typography.labelMedium)
                        Text(stage.incline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("treadmill_now_incline"))
                    }
                }
            }
        }
        step.next?.let { next ->
            OutlinedCard(Modifier.fillMaxWidth().testTag("post_strength_treadmill_next")) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("NASTĘPNIE · ${next.name}", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Prędkość (km/h)", style = MaterialTheme.typography.labelMedium)
                            Text(next.speed, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("treadmill_next_speed"))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Nachylenie", style = MaterialTheme.typography.labelMedium)
                            Text(next.incline, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("treadmill_next_incline"))
                        }
                    }
                }
            }
        }
        Text(stage.cue, style = MaterialTheme.typography.bodySmall)
    }
}
