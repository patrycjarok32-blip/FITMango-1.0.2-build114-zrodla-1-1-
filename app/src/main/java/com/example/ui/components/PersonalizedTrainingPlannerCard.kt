package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.PersonalizedTrainingPlanner
import com.example.viewmodel.SportsData
import com.example.viewmodel.SportPlan
import com.example.viewmodel.WorkoutSession
import java.time.LocalDate

@Composable
internal fun PersonalizedTrainingPlannerCard(
    start: LocalDate,
    data: SportsData,
    workouts: List<WorkoutSession>,
    busy: Boolean,
    onSave: (List<SportPlan>, () -> Unit) -> Unit,
) {
    var place by rememberSaveable { mutableStateOf(PersonalizedTrainingPlanner.Place.HOME.name) }
    var split by rememberSaveable { mutableStateOf(PersonalizedTrainingPlanner.Split.FULL.name) }
    var focus by rememberSaveable { mutableStateOf(PersonalizedTrainingPlanner.Focus.BALANCED.name) }
    var equipmentBits by rememberSaveable { mutableIntStateOf(0) }
    var days by rememberSaveable { mutableIntStateOf(3) }
    var minutes by rememberSaveable { mutableIntStateOf(45) }
    var draft by remember(start) { mutableStateOf<List<SportPlan>?>(null) }
    var notices by remember(start) { mutableStateOf<List<String>>(emptyList()) }
    var chooseAlternative by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val location = PersonalizedTrainingPlanner.Place.valueOf(place)
    val equipment = PersonalizedTrainingPlanner.equipmentFor(location).filter {
        (equipmentBits and (1 shl it.ordinal)) != 0
    }.toSet()
    val preferences = PersonalizedTrainingPlanner.Preferences(
        location, equipment, PersonalizedTrainingPlanner.Split.valueOf(split),
        PersonalizedTrainingPlanner.Focus.valueOf(focus), days, minutes
    )
    fun resetPreview() {
        draft = null
        notices = emptyList()
        chooseAlternative = null
    }
    fun updateExercise(dayIndex: Int, exerciseIndex: Int, name: String? = null, sets: Int? = null) {
        draft = draft?.mapIndexed { index, plan ->
            if (index != dayIndex) plan else plan.copy(exercises = plan.exercises.mapIndexed { eIndex, exercise ->
                if (eIndex != exerciseIndex) exercise else if (name != null)
                    PersonalizedTrainingPlanner.swap(preferences, exercise, name)
                else exercise.copy(sets = sets ?: exercise.sets)
            })
        }
    }
    Card(Modifier.fillMaxWidth().testTag("training4_week_planner")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Indywidualny plan Mango", style = MaterialTheme.typography.titleMedium)
            Text("Propozycja na 7 dni od $start. Ustaw sprzęt i zmień serie lub ćwiczenia przed zapisaniem. Dotychczasowy plan i aktywności pozostają bez zmian.",
                style = MaterialTheme.typography.bodySmall)
            Text("Miejsce")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PersonalizedTrainingPlanner.Place.entries.forEach { option ->
                    FilterChip(selected = location == option, onClick = {
                        place = option.name
                        // Unavailable gym-only selections are cleared when returning home.
                        equipmentBits = PersonalizedTrainingPlanner.equipmentFor(option).fold(0) { bits, item ->
                            bits or (equipmentBits and (1 shl item.ordinal))
                        }
                        resetPreview()
                    }, enabled = !busy, label = { Text(option.label) },
                        modifier = Modifier.testTag("mango_personal_place_${option.name}"))
                }
            }
            Text("Dostępny sprzęt (masa własna zawsze dostępna)")
            Column {
                PersonalizedTrainingPlanner.equipmentFor(location).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        row.forEach { option ->
                            FilterChip(selected = option in equipment, onClick = {
                                equipmentBits = equipmentBits xor (1 shl option.ordinal)
                                resetPreview()
                            }, enabled = !busy, label = { Text(option.label) },
                                modifier = Modifier.testTag("mango_personal_gear_${option.name}"))
                        }
                    }
                }
            }
            Text("Podział treningów")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PersonalizedTrainingPlanner.Split.entries.forEach { option ->
                    FilterChip(selected = split == option.name,
                        onClick = { split = option.name; resetPreview() }, enabled = !busy,
                        label = { Text(option.label) }, modifier = Modifier.testTag("mango_personal_split_${option.name}"))
                }
            }
            Text("Priorytet")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PersonalizedTrainingPlanner.Focus.entries.forEach { option ->
                    FilterChip(selected = focus == option.name,
                        onClick = { focus = option.name; resetPreview() }, enabled = !busy,
                        label = { Text(option.label) }, modifier = Modifier.testTag("mango_personal_focus_${option.name}"))
                }
            }
            Text("Dni treningowe w tygodniu")
            // Fixed, visible rows avoid nested scrolling and partly clipped numeric controls.
            listOf(listOf(2, 3, 4), listOf(5, 6)).forEach { options ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { option ->
                        FilterChip(selected = days == option, onClick = { days = option; resetPreview() },
                            enabled = !busy, label = { Text("$option") }, modifier = Modifier.testTag("mango_personal_days_$option"))
                    }
                }
            }
            Text("Czas jednej sesji")
            listOf(listOf(20, 30), listOf(45, 60)).forEach { options ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { option ->
                        FilterChip(selected = minutes == option, onClick = { minutes = option; resetPreview() },
                            enabled = !busy, label = { Text("$option min") }, modifier = Modifier.testTag("mango_personal_minutes_$option"))
                    }
                }
            }
            OutlinedButton(onClick = {
                if (draft != null) resetPreview() else {
                    val result = PersonalizedTrainingPlanner.suggest(start, preferences, data, workouts)
                    draft = result.plans
                    notices = result.notices
                }
            }, enabled = !busy, modifier = Modifier.testTag("mango_personal_preview")) {
                Text(if (draft != null) "Ukryj propozycję" else "Pokaż propozycję")
            }
            draft?.let { plans ->
                notices.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (plans.isEmpty()) Text("Brak sesji do zapisania.", style = MaterialTheme.typography.bodySmall)
                else {
                    Text("Plan do zatwierdzenia • ${plans.size} sesji. Czas orientacyjny, nie zmieniamy ciężaru.",
                        style = MaterialTheme.typography.bodySmall)
                    plans.forEachIndexed { dayIndex, plan ->
                        HorizontalDivider()
                        Text("${plan.date} • ${plan.title} • ${plan.targetMinutes} min",
                            style = MaterialTheme.typography.titleSmall)
                        plan.exercises.forEachIndexed { exerciseIndex, exercise ->
                            Text("${exercise.name} • ${exercise.reps} powt.",
                                style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PlannedSetCountControl(exercise, "personal_${dayIndex}_$exerciseIndex", !busy) { count ->
                                    updateExercise(dayIndex, exerciseIndex, sets = count)
                                }
                                val alternatives = PersonalizedTrainingPlanner.alternatives(preferences, exercise.name)
                                    .filter { candidate -> plan.exercises.none { it.name == candidate } }
                                if (alternatives.isNotEmpty()) TextButton(
                                    onClick = { chooseAlternative = dayIndex to exerciseIndex }, enabled = !busy,
                                    modifier = Modifier.testTag("mango_personal_swap_${dayIndex}_$exerciseIndex")
                                ) { Text("Zamień") }
                            }
                        }
                    }
                    val collision = plans.any { it.date in PersonalizedTrainingPlanner.occupiedDates(data, workouts) }
                    if (collision) Text("Dane dnia zmieniły się. Otwórz nową propozycję.", color = MaterialTheme.colorScheme.error)
                    Button(enabled = !busy && !collision, onClick = { onSave(plans) { resetPreview() } },
                        modifier = Modifier.testTag("mango_personal_save")) { Text("Zapisz wolne dni") }
                }
            }
        }
    }
    chooseAlternative?.let { (dayIndex, exerciseIndex) ->
        val plan = draft?.getOrNull(dayIndex)
        val exercise = plan?.exercises?.getOrNull(exerciseIndex)
        if (plan != null && exercise != null) {
            AlertDialog(onDismissRequest = { chooseAlternative = null },
                title = { Text("Wybierz zamiennik") },
                text = {
                    Column {
                        PersonalizedTrainingPlanner.alternatives(preferences, exercise.name)
                            .filter { candidate -> plan.exercises.none { it.name == candidate } }
                            .forEach { alternative ->
                                TextButton(onClick = {
                                    updateExercise(dayIndex, exerciseIndex, name = alternative)
                                    chooseAlternative = null
                                }) { Text(alternative) }
                            }
                    }
                },
                confirmButton = { TextButton(onClick = { chooseAlternative = null }) { Text("Anuluj") } })
        }
    }
}
