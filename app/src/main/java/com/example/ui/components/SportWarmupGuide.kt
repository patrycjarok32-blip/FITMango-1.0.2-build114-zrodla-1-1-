package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.SportPlan

/** A user-paced mini guide. Opening, completing or closing it never records an activity. */
@Composable
internal fun SportWarmupGuide(plan: SportPlan, busy: Boolean) {
    val guide = remember(plan) { WarmupGuideSupport.guide(plan) } ?: return
    var open by rememberSaveable(plan.date, plan.sessionId, plan.title, guide.focus.name) { mutableStateOf(false) }
    var index by rememberSaveable(plan.date, plan.sessionId, plan.title, guide.focus.name) { mutableIntStateOf(0) }
    val close = { open = false; index = 0 }
    OutlinedButton(
        onClick = { index = 0; open = true }, enabled = !busy,
        modifier = Modifier.fillMaxWidth().testTag("sport_today_warmup")
    ) { Text("Rozgrzewka i mobilność · ok. ${guide.minutes} min") }
    if (open) {
        val step = guide.steps[index.coerceIn(guide.steps.indices)]
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Rozgrzewka przed treningiem") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(guide.focus.label, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("warmup_focus"))
                    Text("Krok ${index + 1}/${guide.steps.size} • ok. ${step.minutes} min",
                        modifier = Modifier.testTag("warmup_step_number"))
                    LinearProgressIndicator(progress = { (index + 1).toFloat() / guide.steps.size },
                        modifier = Modifier.fillMaxWidth())
                    Text(step.label, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("warmup_step_title"))
                    Text(step.cue)
                    Text("Przechodź dalej w swoim tempie. W razie bólu lub złego samopoczucia przerwij. Nic nie zapisuje się w historii.",
                        style = MaterialTheme.typography.bodySmall)
                    if (index > 0) TextButton(onClick = { index-- },
                        modifier = Modifier.testTag("warmup_previous")) { Text("Poprzedni krok") }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (index >= guide.steps.lastIndex) close() else index++
                }, modifier = Modifier.testTag("warmup_next")) {
                    Text(if (index >= guide.steps.lastIndex) "Gotowe" else "Następny krok")
                }
            },
            dismissButton = {
                TextButton(onClick = close,
                    modifier = Modifier.testTag("warmup_close")) { Text("Zamknij") }
            },
        )
    }
}
