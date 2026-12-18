package com.example.ui.components

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.PostStrengthTreadmill
import com.example.viewmodel.WorkoutSession
import kotlinx.coroutines.delay

internal fun treadmillFocus(workout: WorkoutSession): PostStrengthTreadmill.Focus {
    val groups = TrainingMapSupport.entries(workout).keys
    val lower = setOf(TrainingMapGroup.THIGHS, TrainingMapGroup.GLUTES, TrainingMapGroup.CALVES, TrainingMapGroup.WHOLE_BODY)
    val upper = setOf(TrainingMapGroup.CHEST, TrainingMapGroup.BACK, TrainingMapGroup.SHOULDERS,
        TrainingMapGroup.BICEPS, TrainingMapGroup.TRICEPS, TrainingMapGroup.ARMS)
    return when {
        groups.any { it in lower } -> PostStrengthTreadmill.Focus.LOWER_OR_FULL
        groups.any { it in upper } && TrainingMapGroup.UNKNOWN !in groups -> PostStrengthTreadmill.Focus.UPPER
        else -> PostStrengthTreadmill.Focus.UNKNOWN
    }
}

@Composable
internal fun PostStrengthTreadmillCard(workout: WorkoutSession) {
    val workoutId = workout.id
    val plan = remember(workout) {
        PostStrengthTreadmill.suggest(treadmillFocus(workout), workout.effort)
    }
    var dismissed by rememberSaveable(workoutId) { mutableStateOf(false) }
    var accumulated by rememberSaveable(workoutId) { mutableLongStateOf(0L) }
    var startedAt by rememberSaveable(workoutId) { mutableLongStateOf(-1L) }
    var clock by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(startedAt, dismissed) {
        while (!dismissed && startedAt >= 0L) {
            clock = SystemClock.elapsedRealtime()
            if (PostStrengthTreadmill.elapsed(accumulated, startedAt, clock) == PostStrengthTreadmill.totalMillis) {
                accumulated = PostStrengthTreadmill.totalMillis
                startedAt = -1L
                break
            }
            delay(250L)
        }
    }
    if (dismissed) return

    val elapsed = PostStrengthTreadmill.elapsed(accumulated, startedAt, clock)
    val stage = plan.stageAt(elapsed)
    val remaining = ((PostStrengthTreadmill.totalMillis - elapsed + 999L) / 1_000L).toInt()
    val running = startedAt >= 0L
    Card(Modifier.fillMaxWidth().testTag("post_strength_treadmill")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("20 min marszu na bieżni", style = MaterialTheme.typography.titleMedium)
            Text("Opcjonalnie po treningu siłowym. Jeśli czujesz się źle lub coś Cię boli, przerwij albo pomiń.",
                style = MaterialTheme.typography.bodySmall)
            Text(plan.variant.label, modifier = Modifier.testTag("post_strength_treadmill_variant"),
                style = MaterialTheme.typography.titleSmall)
            Text(plan.variant.reason, style = MaterialTheme.typography.bodySmall)
            Text(plan.stages.joinToString(" • ") { "${it.minutes} min ${it.name.lowercase()}" },
                style = MaterialTheme.typography.bodyMedium)
            if (stage != null && !running && elapsed == 0L) {
                Text(plan.stages[1].cue, style = MaterialTheme.typography.bodyMedium)
            }
            if (stage == null) {
                Text("Czas marszu minął. Aplikacja nie zapisała dodatkowej aktywności.")
            } else if (running || elapsed > 0L) {
                Text("${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')} • ${stage.name}",
                    modifier = Modifier.testTag("post_strength_treadmill_timer"),
                    style = MaterialTheme.typography.titleMedium)
                Text(stage.cue)
            }
            if (stage != null) {
                Button(onClick = {
                    val now = SystemClock.elapsedRealtime()
                    if (running) {
                        accumulated = PostStrengthTreadmill.elapsed(accumulated, startedAt, now)
                        startedAt = -1L
                    } else {
                        clock = now
                        startedAt = now
                    }
                }, modifier = Modifier.testTag("post_strength_treadmill_control")) {
                    Text(if (running) "Wstrzymaj odliczanie" else if (accumulated > 0L) "Wznów marsz" else "Rozpocznij marsz")
                }
            }
            TextButton(onClick = { dismissed = true; startedAt = -1L },
                modifier = Modifier.testTag("post_strength_treadmill_dismiss")) {
                Text(if (stage == null) "Zamknij" else if (running || elapsed > 0L) "Zakończ marsz" else "Pomiń")
            }
            if (stage != null && !running && elapsed == 0L) {
                Text("Zegar uruchamia się po Twoim kliknięciu. Bieżnię ustawiasz ręcznie.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
