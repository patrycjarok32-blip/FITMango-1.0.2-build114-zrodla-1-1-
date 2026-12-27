package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.AvailableStrengthLoads
import com.example.viewmodel.PlannedExercise
import com.example.viewmodel.StrengthLoadProgression
import com.example.viewmodel.SportRecoveryAssessment
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutSetSupport
import java.time.LocalDate

@Composable
internal fun StrengthLoadCoachCard(goals: List<PlannedExercise>, workouts: List<WorkoutSession>,
                                   day: LocalDate, before: Long = Long.MAX_VALUE,
                                   onAskAi: ((String) -> Unit)? = null,
                                   compact: Boolean = false,
                                   latestActual: WorkoutSetSupport.PreviousLoad? = null,
                                   currentRir: Int? = null,
                                   availableLoads: Map<String, List<Double>> = emptyMap(),
                                   recovery: SportRecoveryAssessment.Result? = null) {
    if (goals.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val goal = goals[selected.coerceIn(0, goals.lastIndex)]
    val loads = availableLoads[AvailableStrengthLoads.key(goal.name)].orEmpty()
    val hint = if (compact || expanded) remember(goal, workouts, day, before, latestActual, currentRir, loads, recovery) {
        AvailableStrengthLoads.adjustHint(
            StrengthLoadProgression.withRecovery(
                StrengthLoadProgression.evaluate(goal.name, goal.sets, goal.reps, workouts, day, before, latestActual, currentRir), recovery),
            loads,
        )
    } else null
    if (compact && hint != null) {
        Text("Mango Trener: ${hint.quickAdvice}", style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("strength_load_coach_quick"))
    }
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("strength_load_coach_open")) {
        Text(if (expanded) "Ukryj asystenta progresji" else if (compact) "Szczegóły progresji"
            else "Asystent progresji • kiedy zwiększyć ciężar?")
    }
    if (!expanded || hint == null) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (goals.size > 1) {
                var choose by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { choose = true }) { Text(goal.name + " ▾") }
                    DropdownMenu(expanded = choose, onDismissRequest = { choose = false }) {
                        goals.forEachIndexed { index, exercise ->
                            DropdownMenuItem(text = { Text(exercise.name) },
                                onClick = { selected = index; choose = false })
                        }
                    }
                }
            }
            Text(hint.action, style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.testTag("strength_load_coach_hint"))
            if (hint.ceilingKg != null && hint.currentKg != null) {
                Text("${StrengthLoadProgression.kg(hint.currentKg)} kg → ${if (loads.isEmpty()) "najwyżej" else "dostępne"} ${StrengthLoadProgression.kg(hint.ceilingKg)} kg",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("strength_load_coach_ceiling"))
                Text("Jeśli dostępny skok jest większy, zostań przy dotychczasowym ciężarze.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Text(hint.reason, style = MaterialTheme.typography.bodySmall)
            if (loads.isNotEmpty()) Text("Twoje dostępne ciężary: ${loads.joinToString("; ") { StrengthLoadProgression.kg(it) }} kg",
                style = MaterialTheme.typography.bodySmall)
            if (hint.evidence.isNotEmpty()) {
                Text("Cel: ${goal.sets} × ${goal.reps}. Wysiłek dotyczy całego treningu.",
                    style = MaterialTheme.typography.bodySmall)
                hint.evidence.forEach { row ->
                    val done = row.sets.filter { it.done }
                    val singleWeight = done.map { it.kg }.distinct().singleOrNull()
                    val reps = done.map { it.reps }
                    val load = if (singleWeight != null && reps.isNotEmpty())
                        " · ${StrengthLoadProgression.kg(singleWeight)} kg × ${reps.joinToString("/")}" else ""
                    val effort = if (row.effort in 1..10) "${row.effort}/10" else "brak oceny"
                    val reserve = done.mapNotNull { it.rir }.minOrNull()?.let { " · min. RIR ${StrengthLoadProgression.rirLabel(it)}" } ?: " · RIR nie oceniono"
                    Text("${row.day} · ${done.size}/${row.sets.size} serii$load · $effort$reserve",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (onAskAi != null) TextButton(
                onClick = {
                    val availability = if (loads.isEmpty()) "" else "\\nMoja lista dostępnych ciężarów (kg): " +
                        loads.joinToString("; ") { StrengthLoadProgression.kg(it) } + ". Nie proponuj obciążenia spoza listy."
                    onAskAi(StrengthLoadProgression.aiDraft(goal.name, goal.sets, goal.reps, hint) + availability)
                },
                modifier = Modifier.testTag("strength_load_coach_ai")
            ) { Text("Zapytaj Mango AI o to ćwiczenie") }
        }
    }
}
