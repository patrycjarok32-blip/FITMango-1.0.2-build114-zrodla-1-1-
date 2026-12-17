package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.viewmodel.MealSatietyClock
import com.example.viewmodel.MealSatietyEstimate
import com.example.viewmodel.formatSatietyDuration
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/** Runs only while this item is composed and its screen is in the foreground. */
@Composable
internal fun MealSatietyClockCard(
    mealTitle: String,
    finishedAt: Long,
    estimate: MealSatietyEstimate,
    reducedMotion: Boolean,
) {
    val now = rememberMealSatietyNow(finishedAt, estimate)
    MealSatietyClockFace(mealTitle, finishedAt, estimate, now, ZoneId.systemDefault(), reducedMotion)
}

@Composable
internal fun MealSatietyClockFace(
    mealTitle: String,
    finishedAt: Long,
    estimate: MealSatietyEstimate,
    now: Long,
    zone: ZoneId,
    reducedMotion: Boolean,
) {
    val remaining = MealSatietyClock.remaining(finishedAt, estimate, now) ?: return
    val fraction = MealSatietyClock.elapsedFraction(finishedAt, estimate, now)
    val progress by animateFloatAsState(fraction,
        animationSpec = if (reducedMotion) snap() else tween(360),
        label = "satiety_clock_progress")
    Card(Modifier.fillMaxWidth().testTag("meal_satiety_live_clock"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SatietyDial(progress, 54.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Zegar sytości po posiłku", style = MaterialTheme.typography.titleSmall)
                Text(mealTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
                Text(remaining, style = MaterialTheme.typography.bodyMedium)
                Text("Szacunek: ${MealSatietyClock.window(finishedAt, estimate, zone)}",
                    style = MaterialTheme.typography.bodySmall)
                Text("To nie odliczanie do następnego posiłku.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


@Composable
internal fun rememberMealSatietyNow(finishedAt: Long, estimate: MealSatietyEstimate): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(finishedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle, finishedAt, estimate.maximumMinutes) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // A minute is the display granularity. Stop waking once this meal's window ends.
            val end = MealSatietyClock.estimatedEnd(finishedAt, estimate)
            while (true) {
                val sample = System.currentTimeMillis()
                now = sample
                if (sample >= end) break
                delay(minOf(60_000L, end - sample))
            }
        }
    }
    return now
}

@Composable
internal fun MealSatietyClockHint(text: String, testTag: String = "meal_satiety_inline_hint") {
    Row(Modifier.testTag(testTag), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        SatietyDial(0f, 24.dp)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MealSatietyClockBadge(
    mealTitle: String, finishedAt: Long, estimate: MealSatietyEstimate, reducedMotion: Boolean,
) {
    val now = rememberMealSatietyNow(finishedAt, estimate)
    MealSatietyClockBadgeFace(mealTitle, finishedAt, estimate, now, ZoneId.systemDefault(), reducedMotion)
}

@Composable
internal fun MealSatietyClockBadgeFace(
    mealTitle: String, finishedAt: Long, estimate: MealSatietyEstimate, now: Long, zone: ZoneId,
    reducedMotion: Boolean, testTag: String = "meal_satiety_inline_clock",
    showNextMealTime: Boolean = false,
) {
    val minutes = MealSatietyClock.upperLimitMinutesLeft(finishedAt, estimate, now) ?: return
    val fraction = MealSatietyClock.elapsedFraction(finishedAt, estimate, now)
    val progress by animateFloatAsState(fraction,
        animationSpec = if (reducedMotion) snap() else tween(360), label = "satiety_badge_progress")
    val caption = if (minutes == 0) "Szacunek sytości minął" else "Sytość: ok. ${formatSatietyDuration(minutes)}"
    val finished = MealSatietyClock.timeLabel(finishedAt, zone)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.testTag(testTag).semantics(mergeDescendants = true) {
                contentDescription = "$caption. Od zakończenia posiłku $mealTitle o $finished do górnej granicy szacunku."
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            SatietyDial(progress, 24.dp)
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (showNextMealTime && minutes > 0) {
            val time = MealSatietyClock.estimatedEndLabel(finishedAt, estimate, zone)
            Text("Sugerowana pora posiłku: ok. $time",
                modifier = Modifier.testTag("meal_satiety_inline_next_time").padding(start = 29.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SatietyDial(progress: Float, diameter: androidx.compose.ui.unit.Dp) {
    val ring = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.size(diameter)) {
        val width = (if (diameter < 32.dp) 2.dp else 4.dp).toPx()
        val radius = (size.minDimension - width) / 2f
        val origin = Offset(center.x - radius, center.y - radius)
        drawCircle(track, radius = radius, style = Stroke(width))
        if (progress > 0f) drawArc(ring, -90f, progress * 360f, useCenter = false,
            topLeft = origin, size = Size(radius * 2, radius * 2),
            style = Stroke(width, cap = StrokeCap.Round))
        val angle = (progress * Math.PI * 2 - Math.PI / 2)
        val tip = Offset(center.x + cos(angle).toFloat() * radius * 0.61f,
            center.y + sin(angle).toFloat() * radius * 0.61f)
        drawLine(ring, center, tip, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(ring, radius = 2.dp.toPx())
    }
}
