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
import kotlinx.coroutines.delay

@Composable
internal fun PostStrengthTreadmillCard(workoutId: String) {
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
    val stage = PostStrengthTreadmill.stageAt(elapsed)
    val remaining = ((PostStrengthTreadmill.totalMillis - elapsed + 999L) / 1_000L).toInt()
    val running = startedAt >= 0L
    Card(Modifier.fillMaxWidth().testTag("post_strength_treadmill")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("20 min marszu na bieżni", style = MaterialTheme.typography.titleMedium)
            Text("Opcjonalnie po treningu siłowym. Jeśli czujesz się źle lub coś Cię boli, przerwij albo pomiń.",
                style = MaterialTheme.typography.bodySmall)
            Text(PostStrengthTreadmill.stages.joinToString(" • ") { "${it.minutes} min ${it.name.lowercase()}" },
                style = MaterialTheme.typography.bodyMedium)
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
