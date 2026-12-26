package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import kotlinx.coroutines.delay
import android.content.Intent
import android.net.Uri
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext

@Composable
fun WorkoutModeCard(
    date: String, plan: SportPlan?, workouts: List<WorkoutSession>, sports: SportsData, busy: Boolean,
    onStart: (SportPlan) -> Unit,
    onEntry: (String, Int, Int, Double, Boolean, () -> Unit) -> Unit,
    onFinish: (String, Int, () -> Unit) -> Unit,
    onPause: (String, Boolean) -> Unit,
    onDiscard: (String) -> Unit,
    onReplaceExercise: (String, String, String) -> Unit,
    onAskProgressionAi: ((String) -> Unit)? = null,
    onAppendSet: ((String, String, () -> Unit) -> Unit)? = null,
    onEntryWithRir: ((String, Int, Int, Double, Boolean, Int?, () -> Unit) -> Unit)? = null,
    onSaveExerciseLoads: ((String, List<Double>, () -> Unit) -> Unit)? = null,
    onAdjustSession: ((String, String, WorkoutSessionEdit, () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val progressionDay = remember(date) { runCatching { java.time.LocalDate.parse(date) }.getOrElse { java.time.LocalDate.now() } }
    val active = workouts.firstOrNull { it.ended == 0L }
    var recoveryNote by rememberSaveable { mutableStateOf(false) }
    val last = workouts.filter { it.ended > 0L }.maxByOrNull { it.ended }
    var exerciseIndex by rememberSaveable(active?.id) { mutableIntStateOf(0) }
    var showReplacement by rememberSaveable { mutableStateOf(false) }
    var equipmentFilter by rememberSaveable { mutableStateOf("Wszystko") }
    var showTechnique by rememberSaveable { mutableStateOf(false) }
    var showIllustration by rememberSaveable(active?.id) { mutableStateOf(false) }
    var showExerciseList by rememberSaveable { mutableStateOf(false) }
    var effort by rememberSaveable(active?.id) { mutableIntStateOf(0) }
    var restDeadline by rememberSaveable(active?.id) { mutableLongStateOf(0L) }
    var restPaused by rememberSaveable(active?.id) { mutableIntStateOf(0) }
    var restNow by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    var finishedHere by rememberSaveable { mutableStateOf<String?>(null) }
    var leafPlayedFor by rememberSaveable { mutableStateOf<String?>(null) }
    var successPlayedFor by rememberSaveable { mutableStateOf<String?>(null) }
    // A UI event, not persisted: reopening a session does not replay a save.
    var committedSetIndex by remember(active?.id) { mutableIntStateOf(-1) }
    fun startRest(seconds: Int) {
        restNow = android.os.SystemClock.elapsedRealtime()
        restPaused = 0
        restDeadline = if (seconds > 0) restNow + seconds * 1000L else 0L
    }
    val rest = if (restPaused > 0) restPaused else WorkoutSetSupport.remainingSeconds(restDeadline, restNow)
    var showAppendOptions by rememberSaveable(active?.id) { mutableStateOf(false) }
    var showFinishConfirmation by rememberSaveable(active?.id) { mutableStateOf(false) }
    var showExitChoice by rememberSaveable(active?.id) { mutableStateOf(false) }
    var showVideo by rememberSaveable { mutableStateOf(false) }
    var clockNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active?.id) {
        if (active != null) finishedHere = null
    }
    LaunchedEffect(active?.id, active?.pausedAt) {
        while (active != null && active.ended == 0L) {
            clockNow = System.currentTimeMillis()
            delay(1000)
        }
    }
    LaunchedEffect(active?.id, restDeadline) {
        while (active != null && restDeadline > android.os.SystemClock.elapsedRealtime()) {
            restNow = android.os.SystemClock.elapsedRealtime()
            delay(250)
        }
        restNow = android.os.SystemClock.elapsedRealtime()
    }
    val finishedSession = workouts.firstOrNull { it.id == finishedHere && it.ended > 0L }
    val savedHere = finishedSession != null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (active == null) {
            if (finishedSession != null) {
                var showMap by rememberSaveable(finishedSession.id) { mutableStateOf(false) }
                WorkoutSmallSuccessCard(finishedSession, workouts, sports, play = successPlayedFor != finishedSession.id,
                    onPlayed = { successPlayedFor = finishedSession.id },
                    header = {
                        WorkoutSavedLeaf(finishedSession.id, play = leafPlayedFor != finishedSession.id,
                            onPlayed = { leafPlayedFor = finishedSession.id })
                    }, postActions = {
                        if (PostStrengthTreadmill.shouldOffer(finishedHere, finishedSession)) {
                            key(finishedSession.id) { PostStrengthTreadmillCard(finishedSession, workouts, embedded = true) }
                        }
                        TextButton(onClick = { showMap = !showMap }, modifier = Modifier.fillMaxWidth()
                            .testTag("workout_saved_map_toggle")) {
                            Text(if (showMap) "Ukryj mapę treningu" else "Pokaż mapę treningu")
                        }
                        if (showMap) WorkoutTrainingMap(finishedSession)
                    })
            } else {
                MangoGuide(message = "Gotowa na trening?", event = 0, size = 32.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SportClaySticker(SportClayArt.DUMBBELL)
                    Text("Wybierz trening", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        var showExtras by rememberSaveable { mutableStateOf(false) }

        if (active == null) {
            var showStartAgain by rememberSaveable(finishedSession?.id) { mutableStateOf(false) }
            if (savedHere && plan != null && !plan.rest && plan.exercises.isNotEmpty()) {
                TextButton(onClick = { showStartAgain = !showStartAgain }, enabled = !busy) {
                    Text(if (showStartAgain) "Ukryj kolejny trening" else "Rozpocznij kolejny trening")
                }
            }
            if (plan != null && !plan.rest && plan.exercises.isNotEmpty() && (!savedHere || showStartAgain)) {
                Text("${plan.title} • ${plan.exercises.size} ćwiczeń • ${plan.exercises.sumOf { it.sets }} serii")
                Button(onClick = { onStart(plan) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("▶ Rozpocznij trening")
                }
                key(plan.sessionId) {
                    StrengthLoadCoachCard(plan.exercises, workouts, progressionDay, onAskAi = onAskProgressionAi,
                        availableLoads = sports.availableExerciseLoads)
                }
                val expressExercises = remember(plan) {
                    MangoDailyTools.quickWorkout(plan.exercises, 20)
                }
                if (expressExercises.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onStart(plan.copy(exercises = expressExercises)) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("⚡ Plan B • trening ekspresowy 20 min") }
                    Text("Skrócona sesja nie zmienia zapisanego planu.",
                        style = MaterialTheme.typography.bodySmall)
                }

            } else if (!savedHere) Text("Wybierz dzień z zaplanowanymi ćwiczeniami, aby rozpocząć trening.")
            var showLastWorkout by rememberSaveable { mutableStateOf(false) }
            // A just-saved session already has one summary above; avoid repeating it below.
            if (last != null && last.id != finishedSession?.id) {
                TextButton(onClick = { showLastWorkout = !showLastWorkout }) {
                    Text(if (showLastWorkout) "Ukryj ostatni trening" else "Zobacz ostatni trening: ${last.title}")
                }
            }
            if (last != null && last.id != finishedSession?.id && showLastWorkout) {
                val done = last.entries.filter { it.done }
                val volume = done.sumOf { it.kg * it.reps }
                Text("🏆 Ostatni trening: ${last.title}", style = MaterialTheme.typography.titleMedium)
                Text("Wykonano ${done.size}/${last.entries.size} serii • objętość ${"%.1f".format(volume)} kg")
                val elapsed = WorkoutSessionStore.activeDurationMillis(last)
                val effortLabel = if (last.effort in 1..10) "wysiłek ${last.effort}/10" else "wysiłek: brak oceny"
                Text("Czas aktywny: ${elapsed / 60000} min • $effortLabel")
                val report = remember(last, workouts) { MangoWorkoutInsights.summary(last, workouts) }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("🏆 Podsumowanie Premium", style = MaterialTheme.typography.titleMedium)
                        Text("Serie: ${report.completedSets}/${report.totalSets} • objętość: ${"%.1f".format(report.volumeKg)} kg")
                        Text("Rekordy ciężaru: ${report.personalRecords} • czas aktywny: ${report.activeMinutes} min")
                        report.previousVolumeKg?.let { old ->
                            Text("Poprzednia sesja: ${"%.1f".format(old)} kg • zmiana: ${"%+.1f".format(report.volumeKg - old)} kg")
                        }
                    }
                }

                if (elapsed > 4L * 60L * 60L * 1000L && last.pausedMillis == 0L)
                    Text("Starszy zapis: czas mógł obejmować przerwy i pozostawienie otwartej aplikacji.",
                        style = MaterialTheme.typography.bodySmall)
            }
        } else {
            if (active.pausedAt > 0L) Text("⏸ Trening wstrzymany — wznów licznik przed kolejną serią.",
                style = MaterialTheme.typography.bodyMedium)
            val exercises = active.entries.map { it.exercise }.distinct()
            val pendingExercises = exercises.filter { name -> active.entries.any { it.exercise == name && !it.done } }
            val allCompleted = pendingExercises.isEmpty()
            val index = exerciseIndex.coerceIn(0, (exercises.size - 1).coerceAtLeast(0))
            val selected = if (allCompleted) null else exercises.getOrNull(index)?.takeIf { it in pendingExercises } ?: pendingExercises.firstOrNull()
            val nextPending = active.entries.indexOfFirst { !it.done }
            LaunchedEffect(active.id, nextPending) {
                if (nextPending >= 0 && !showExerciseList) {
                    val pendingExercise = active.entries[nextPending].exercise
                    val pendingIndex = exercises.indexOf(pendingExercise)
                    if (pendingIndex >= 0 && exercises.getOrNull(exerciseIndex) != pendingExercise &&
                        active.entries.filter { it.exercise == exercises.getOrNull(exerciseIndex) }.all { it.done }) {
                        exerciseIndex = pendingIndex
                    }
                }
            }
            val elapsedMs = WorkoutSessionStore.activeDurationMillis(active, clockNow)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("⏱️ ${elapsedMs / 60000}:${((elapsedMs / 1000) % 60).toString().padStart(2, '0')}" +
                    if (active.pausedAt > 0L) " • PAUZA" else " • aktywnie",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { onPause(active.id, active.pausedAt == 0L) }, enabled = !busy) {
                    Text(if (active.pausedAt > 0L) "▶ Wznów licznik" else "⏸ Wstrzymaj licznik")
                }
            }
            val done = active.entries.count { it.done }
            Text(if (allCompleted) "🎉 Wszystkie ćwiczenia ukończone" else "🟢 ${active.title} • Pozostało ${pendingExercises.size} z ${exercises.size} ćwiczeń", style = MaterialTheme.typography.titleMedium)
            val completion = if (active.entries.isEmpty()) 0f else done.toFloat() / active.entries.size
            val reducedMotion = LocalReducedMangoMotion.current
            val animatedCompletion by animateFloatAsState(targetValue = completion,
                animationSpec = tween(if (reducedMotion) 0 else 180), label = "workoutProgress")
            Text("Zapisano $done z ${active.entries.size} serii",
                modifier = Modifier.testTag("workout_saved_set_count"))
            if (allCompleted) {
                Text("Wszystkie serie ukończone. Zakończ trening, aby zapisać go w dzienniku.",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(progress = { animatedCompletion },
                modifier = Modifier.fillMaxWidth())
            val priorSets = remember(selected, sports.sets, active.date) {
                selected?.let { SportsSupport.previous(sports, it, active.date) }.orEmpty()
            }
            val latestSet = remember(selected, sports.sets, active.id) {
                selected?.let { WorkoutSetSupport.lastKnownSet(sports, it, active) }
            }
            val latestActual = remember(selected, sports.sets, workouts, active.id, active.started, active.date) {
                selected?.let { WorkoutSetSupport.previousActualLoad(sports, workouts, it, active) }
            }
            if (!allCompleted) Card(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TERAZ ĆWICZYSZ", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SportBadge(SportGlyph.STRENGTH, selected = true)
                        Text(selected.orEmpty(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(latestActual?.let { "Ostatni ciężar: ${StrengthLoadProgression.kg(it.kg)} kg × ${it.reps} powt." }
                        ?: "Ostatni ciężar: brak zapisu",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("workout_last_load"))
                    Text("Ostatni zapas: ${latestActual?.rir?.let { "RIR " + StrengthLoadProgression.rirLabel(it) } ?: "nie oceniono"}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("workout_last_rir"))
                    Text("Ćwiczenie ${exercises.indexOf(selected) + 1} z ${exercises.size}", style = MaterialTheme.typography.labelLarge)
                    if (selected != null) {
                        val goal = remember(sports.plans, active.entries, active.plannedSessionId, active.date, selected) {
                            WorkoutSetSupport.activeGoal(sports, active, selected)
                        }
                        val activeDay = remember(active.date) {
                            runCatching { java.time.LocalDate.parse(active.date) }.getOrDefault(progressionDay)
                        }
                        key(active.id, selected) {
                            StrengthLoadCoachCard(listOf(goal), workouts, activeDay,
                                before = active.started, onAskAi = onAskProgressionAi,
                                compact = true, latestActual = latestActual,
                                currentRir = active.entries.filter { it.exercise == selected && it.done }.mapNotNull { it.rir }.minOrNull(),
                                availableLoads = sports.availableExerciseLoads)
                            if (onSaveExerciseLoads != null) AvailableStrengthLoadsCard(selected,
                                AvailableStrengthLoads.forExercise(sports, selected), busy, onSaveExerciseLoads)
                        }
                    }
                }
            }
            if (restDeadline > 0L || restPaused > 0) {
                Text(if (rest == 0) "Przerwa zakończona" else "Przerwa: ${rest / 60}:${(rest % 60).toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("workout_rest_timer"))
                if (rest > 0) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        if (restPaused > 0) startRest(restPaused)
                        else {
                            restPaused = WorkoutSetSupport.remainingSeconds(
                                restDeadline, android.os.SystemClock.elapsedRealtime()
                            )
                            restDeadline = 0L
                        }
                    }) { Text(if (restPaused > 0) "Wznów przerwę" else "Wstrzymaj przerwę") }
                    TextButton(onClick = { startRest(0) }) { Text("Pomiń") }
                }
            }
            val nextEntry = active.entries.indexOfFirst { it.exercise == selected && !it.done }
            active.entries.getOrNull(nextEntry)?.let { entry ->
                val prior = priorSets.getOrNull((entry.number - 1).coerceAtLeast(0)) ?: latestSet
                val lastInSession = active.entries.filter { it.exercise == entry.exercise && it.done && it.number < entry.number }
                    .maxByOrNull { it.number }
                var kg by rememberSaveable(active.id, nextEntry, entry.exercise) {
                    mutableStateOf(lastInSession?.kg?.toString() ?: if (entry.kg > 0.0) entry.kg.toString() else prior?.kg?.toString() ?: "0")
                }
                var reps by rememberSaveable(active.id, nextEntry, entry.exercise) {
                    mutableStateOf(lastInSession?.reps?.toString() ?: prior?.reps?.toString() ?: entry.reps.toString())
                }
                val exerciseEntries = active.entries.filter { it.exercise == entry.exercise }
                Text("Seria ${entry.number} z ${exerciseEntries.size} • zapisano ${exerciseEntries.count { it.done }}",
                    style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(kg, { kg = it }, label = { Text("kg") },
                        modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(reps, { reps = it }, label = { Text("Powtórzenia") },
                        modifier = Modifier.weight(1f), singleLine = true)
                }
                var rir by rememberSaveable(active.id, nextEntry, entry.exercise) { mutableStateOf<Int?>(null) }
                var chooseRir by remember(active.id, nextEntry, entry.exercise) { mutableStateOf(false) }
                if (onEntryWithRir != null) {
                    Box {
                        TextButton(onClick = { chooseRir = true }, enabled = !busy,
                            modifier = Modifier.testTag("workout_rir_choice")) {
                            Text("Zapas powtórzeń (opcjonalnie): ${StrengthLoadProgression.rirLabel(rir)} ▾")
                        }
                        DropdownMenu(expanded = chooseRir, onDismissRequest = { chooseRir = false }) {
                            Text("Ile powtórzeń mogłaś jeszcze bezpiecznie zrobić?",
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodySmall)
                            (listOf<Int?>(null) + (0..5).map { it }).forEach { value ->
                                DropdownMenuItem(
                                    text = { Text(when (value) {
                                        null -> "Nie oceniaj"
                                        0 -> "0 — brak zapasu"
                                        5 -> "5+ powtórzeń w zapasie"
                                        else -> "$value powt. w zapasie"
                                    }) },
                                    onClick = { rir = value; chooseRir = false },
                                    modifier = Modifier.testTag("workout_rir_${value ?: "unknown"}"),
                                )
                            }
                        }
                    }
                }
                val weight = kg.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..2000.0 }
                val count = reps.toIntOrNull()?.takeIf { it in 1..1000 }
                Button(onClick = {
                    if (weight != null && count != null) {
                        val committed: () -> Unit = {
                            committedSetIndex = nextEntry
                            startRest(WorkoutSetSupport.restSeconds(sports, active, entry.exercise))
                        }
                        if (onEntryWithRir != null) onEntryWithRir(active.id, nextEntry, count, weight, true, rir, committed)
                        else onEntry(active.id, nextEntry, count, weight, true, committed)
                    }
                }, enabled = !busy && weight != null && count != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("workout_save_set")) {
                    Text("Zapisz serię")
                }
            }
            if (onAppendSet != null) {
                val canAdd = exercises.filter { WorkoutSessionStore.canAppendSet(active, it) }
                fun appendTo(exercise: String) {
                    if (!busy && exercise in canAdd) {
                        onAppendSet(active.id, exercise) {
                            exerciseIndex = exercises.indexOf(exercise).coerceAtLeast(0)
                            showAppendOptions = false
                            showExerciseList = false
                        }
                    }
                }
                val current = selected?.takeIf { it in canAdd }
                OutlinedButton(
                    onClick = { if (current != null) appendTo(current) else showAppendOptions = true },
                    enabled = !busy && canAdd.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().testTag("workout_add_set"),
                ) { Text(if (current == null) "+ Dodaj serię" else "+ Dodaj serię do ćwiczenia") }
                if (canAdd.any { PermanentSetCounts.canSave(sports, active, it) }) {
                    Text("Dodatkowe serie zgodnych ćwiczeń zapisują się też w planie na stałe.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (current != null && canAdd.any { it != current }) {
                    TextButton(onClick = { showAppendOptions = true }, enabled = !busy,
                        modifier = Modifier.testTag("workout_add_set_other")) { Text("Dodaj serię do innego ćwiczenia") }
                }
                if (canAdd.isEmpty()) Text("Osiągnięto limit serii w tej sesji.", style = MaterialTheme.typography.bodySmall)
                if (showAppendOptions) AlertDialog(
                    onDismissRequest = { showAppendOptions = false },
                    title = { Text("Do którego ćwiczenia dodać serię?") },
                    text = {
                        androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(canAdd.size) { i ->
                                val exercise = canAdd[i]
                                val count = active.entries.count { it.exercise == exercise }
                                TextButton(
                                    onClick = { appendTo(exercise) }, enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().testTag("workout_add_set_choice_$i"),
                                ) { Text("$exercise • dodaj serię ${count + 1}") }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showAppendOptions = false }) { Text("Anuluj") } },
                )
            }
            if (!allCompleted) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(45, 60, 90).forEach { seconds ->
                    TextButton(onClick = { startRest(seconds) }) { Text("$seconds s") }
                }
            }
            WorkoutSetPlaylist(active.id, active.entries, selected, committedSetIndex,
                onCommitShown = { committedSetIndex = -1 },
                onSelect = { exercise -> exerciseIndex = exercises.indexOf(exercise).coerceAtLeast(0) })
            if (!allCompleted && onAdjustSession != null) {
                var showAdjustments by rememberSaveable(active.id) { mutableStateOf(false) }
                TextButton(onClick = { showAdjustments = true }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("workout_adjust_session")) {
                    Text("Dostosuj trening")
                }
                if (showAdjustments) WorkoutSessionAdjustmentsDialog(active, busy,
                    onDismiss = { showAdjustments = false },
                    onAdjust = { name, edit, onCommitted ->
                        if (!busy && WorkoutSessionAdjustments.canApply(active, name, edit)) {
                            val preview = WorkoutSessionAdjustments.apply(active, name, edit)
                            val order = preview.entries.map { it.exercise }.distinct()
                            val next = selected?.takeIf { current ->
                                preview.entries.any { it.exercise == current && !it.done }
                            } ?: preview.entries.firstOrNull { !it.done }?.exercise
                            onAdjustSession(active.id, name, edit) {
                                exerciseIndex = order.indexOf(next).coerceAtLeast(0)
                                committedSetIndex = -1
                                onCommitted()
                            }
                        }
                    })
            }
            if (selected != null && !allCompleted) {
                TextButton(onClick = { showIllustration = !showIllustration }, modifier = Modifier.testTag("workout_illustration_toggle")) {
                    Text(if (showIllustration) "Ukryj ilustrację" else "Pokaż ilustrację ćwiczenia")
                }
                if (showIllustration) WorkoutOfflineIllustration(selected)
                OutlinedButton(onClick = { showTechnique = true }, modifier = Modifier.fillMaxWidth()
                    .testTag("workout_open_offline_technique")) {
                    Icon(Icons.Outlined.Image, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Technika offline")
                }
                val videoUrl = ImportedExerciseVideos.forExercise(selected)
                if (videoUrl != null) {
                    TextButton(onClick = { showVideo = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.PlayCircleOutline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Film instruktażowy online")
                    }
                    if (showVideo) AlertDialog(
                        onDismissRequest = { showVideo = false },
                        title = { Text("Technika: $selected") },
                        text = {
                            EmbeddedYoutubeWorkout(videoUrl, Modifier.fillMaxWidth(),
                                offlineTechnique = { WorkoutTechniquePhotos(selected) })
                        },
                        confirmButton = { TextButton(onClick = { showVideo = false }) { Text("Wróć do serii") } }
                    )
                }
            }
            if (!allCompleted && showTechnique) {
                AlertDialog(onDismissRequest = { showTechnique = false },
                    title = { Text(selected.orEmpty()) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            WorkoutTechniquePhotos(selected.orEmpty())
                        }
                    },
                    confirmButton = { TextButton(onClick = { showTechnique = false }) { Text("Zamknij") } })
            }
            if (selected != null) {
                val exerciseHistory = remember(selected, workouts) {
                    MangoWorkoutInsights.exerciseHistory(selected, workouts).takeLast(6)
                }
                if (exerciseHistory.isNotEmpty()) {
                    var showHistory by rememberSaveable(selected) { mutableStateOf(false) }
                    TextButton(onClick = { showHistory = !showHistory }) {
                        Text(if (showHistory) "Ukryj historię" else "📈 Historia ćwiczenia")
                    }
                    if (showHistory) {
                        val peak = exerciseHistory.maxOfOrNull { it.maxKg }?.coerceAtLeast(1.0) ?: 1.0
                        Text("Ciężar maksymalny • ostatnie sesje",
                            style = MaterialTheme.typography.labelMedium)
                        exerciseHistory.forEach { point ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(point.date.takeLast(5), modifier = Modifier.width(46.dp),
                                    style = MaterialTheme.typography.labelSmall)
                                LinearProgressIndicator(
                                    progress = { (point.maxKg / peak).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f))
                                Text("${point.maxKg} kg",
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        val peakReps = exerciseHistory.maxOfOrNull { it.maxReps }?.coerceAtLeast(1) ?: 1
                        val peakVolume = exerciseHistory.maxOfOrNull { it.volumeKg }?.coerceAtLeast(1.0) ?: 1.0
                        Text("Powtórzenia • ostatnie sesje",
                            style = MaterialTheme.typography.labelMedium)
                        exerciseHistory.forEach { point ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(point.date.takeLast(5), modifier = Modifier.width(46.dp),
                                    style = MaterialTheme.typography.labelSmall)
                                LinearProgressIndicator(progress = {
                                    (point.maxReps.toFloat() / peakReps).coerceIn(0f, 1f)
                                }, modifier = Modifier.weight(1f))
                                Text("${point.maxReps}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text("Objętość • ostatnie sesje",
                            style = MaterialTheme.typography.labelMedium)
                        exerciseHistory.forEach { point ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(point.date.takeLast(5), modifier = Modifier.width(46.dp),
                                    style = MaterialTheme.typography.labelSmall)
                                LinearProgressIndicator(progress = {
                                    (point.volumeKg / peakVolume).toFloat().coerceIn(0f, 1f)
                                }, modifier = Modifier.weight(1f))
                                Text("${"%.0f".format(point.volumeKg)} kg",
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        exerciseHistory.forEach { point ->
                            Text("${point.date}: ${point.maxKg} kg × maks. ${point.maxReps} • ${"%.1f".format(point.volumeKg)} kg objętości",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            val completedForExercise = active.entries.count { it.exercise == selected && it.done }
            if (!allCompleted) OutlinedButton(onClick = { showReplacement = true },
                enabled = !busy && completedForExercise == 0,
                modifier = Modifier.fillMaxWidth()) { Text("⇄ Zamień ćwiczenie") }
            if (!allCompleted && showReplacement) {
                val choices = MangoExerciseAlternatives.candidates(
                    selected.orEmpty(), StrengthExerciseLibrary.exercises.map { it.name },
                    home = equipmentFilter == "Dom"
                ).filter { candidate -> active.entries.none { it.exercise == candidate } }
                AlertDialog(onDismissRequest = { showReplacement = false },
                    title = { Text("Zamień ćwiczenie") },
                    text = {
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Wszystko", "Dom", "Siłownia").forEach { option ->
                                    FilterChip(selected = equipmentFilter == option,
                                        onClick = { equipmentFilter = option },
                                        label = { Text(option) })
                                }
                            }
                            Text("Ta sama orientacyjna grupa mięśniowa. Sprawdź technikę i dostępny sprzęt.",
                                style = MaterialTheme.typography.bodySmall)
                        if (choices.isEmpty()) Text("Brak potwierdzonych zamienników w bibliotece. " +
                            "Nie proponujemy losowych ćwiczeń.")
                        androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                            items(choices.size) { n ->
                                TextButton(onClick = {
                                    onReplaceExercise(active.id, selected.orEmpty(), choices[n])
                                    showReplacement = false
                                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(choices[n])
                                }
                            }
                        }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showReplacement = false }) { Text("Anuluj") } })
            }
            if (!allCompleted) OutlinedButton(onClick = { showExerciseList = !showExerciseList }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showExerciseList) "Ukryj listę ćwiczeń" else "☰ Lista ćwiczeń")
            }
            if (!allCompleted && showExerciseList) pendingExercises.forEach { exercise ->
                val position = exercises.indexOf(exercise)
                TextButton(onClick = { exerciseIndex = position; showExerciseList = false },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(SportExerciseIcons.forExercise(exercise) + " " + exercise)
                }
            }
            if (!allCompleted) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exerciseIndex = (index - 1).coerceAtLeast(0) },
                    enabled = index > 0) { Text("← Wstecz") }
                OutlinedButton(onClick = { exerciseIndex = (index + 1).coerceAtMost(exercises.lastIndex) },
                    enabled = index < exercises.lastIndex) { Text("Dalej →") }
            }
            if (allCompleted) Text("Wszystkie serie zapisane. Możesz zakończyć trening i zobaczyć podsumowanie.")
            Button(onClick = { if (allCompleted) showFinishConfirmation = true else showExitChoice = true }, enabled = !busy,
                modifier = Modifier.fillMaxWidth()) { Text("🏁 Zakończ trening") }
            if (showExitChoice) AlertDialog(
                onDismissRequest = { showExitChoice = false },
                title = { Text("Co zrobić z treningiem?") },
                text = { Text("Zapisz wykonane serie w dzienniku lub odrzuć sesję próbną bez zapisywania. Twój plan pozostanie bez zmian.") },
                confirmButton = { Button(onClick = { showExitChoice = false; showFinishConfirmation = true }, enabled = done > 0) { Text("Zapisz trening") } },
                dismissButton = {
                    Column {
                        TextButton(onClick = { showExitChoice = false; onDiscard(active.id) }) { Text("Nie zapisuj — odrzuć trening") }
                        TextButton(onClick = { showExitChoice = false }) { Text("Kontynuuj trening") }
                    }
                }
            )
            if (showFinishConfirmation) AlertDialog(
                onDismissRequest = { showFinishConfirmation = false },
                title = { Text("Zakończyć trening?") },
                text = { Column {
                    Text("Zapisano $done z ${active.entries.size} serii. Niewykonane serie pozostaną pominięte w podsumowaniu.")
                    Text(if (effort == 0) "Odczuwalny wysiłek: nie oceniono" else "Odczuwalny wysiłek: $effort/10")
                    Slider(
                        value = effort.toFloat(),
                        onValueChange = { effort = it.roundToInt().coerceIn(0, 10) },
                        valueRange = 0f..10f,
                        steps = 9,
                        modifier = Modifier.testTag("workout_effort_slider"),
                    )
                    if (effort != 0) TextButton(onClick = { effort = 0 }) { Text("Usuń ocenę") }
                } },
                confirmButton = { Button(onClick = {
                    showFinishConfirmation = false
                    onFinish(active.id, effort) { finishedHere = active.id }
                }) { Text("Zakończ i zapisz") } },
                dismissButton = { TextButton(onClick = { showFinishConfirmation = false }) { Text("Wróć do treningu") } }
            )
            Text("Postęp zapisuje się po każdej zatwierdzonej serii. Po powrocie do aplikacji można wznowić sesję.",
                style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { showExtras = !showExtras }) {
            Text(if (showExtras) "Ukryj dodatkowe opcje" else "Więcej: raport, regeneracja i muzyka")
        }
        if (showExtras) {
            val weekly = remember(workouts) {
                MangoWorkoutInsights.weeklyReport(java.time.LocalDate.now(), workouts)
            }
            var showWeekly by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { showWeekly = !showWeekly }) {
                Text(if (showWeekly) "Ukryj raport tygodniowy" else "📊 Raport tygodniowy Premium")
            }
            if (showWeekly) {
                Card {
                    Column(Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Porównanie tygodni • tylko zapisane treningi siłowe", style = MaterialTheme.typography.titleMedium)
                        Text("Pierwsza liczba: bieżący tydzień (może być niepełny). Druga: poprzedni, zakończony tydzień.", style = MaterialTheme.typography.bodySmall)
                        Text("Ukończone treningi: ${weekly.sessions} teraz • ${weekly.previousSessions} poprzednio")
                        Text("Wykonane serie w tym tygodniu: ${weekly.sets}")
                        Text("Czas siłowy: ${weekly.minutes} min teraz • ${weekly.previousMinutes} min poprzednio")
                        Text("Rekordy ciężaru: ${weekly.records}")
                        weekly.averageEffort?.let { Text("Średni wysiłek: ${"%.1f".format(it)}/10") }
                        Text("Objętość siłowa: ${"%.0f".format(weekly.volumeKg)} kg teraz • ${"%.0f".format(weekly.previousVolumeKg)} kg poprzednio")
                        val maxVolume = maxOf(weekly.volumeKg, weekly.previousVolumeKg, 1.0)
                        Text("Bieżący tydzień", style = MaterialTheme.typography.labelSmall)
                        LinearProgressIndicator(progress = {
                            (weekly.volumeKg / maxVolume).toFloat().coerceIn(0f, 1f)
                        }, modifier = Modifier.fillMaxWidth())
                        Text("Poprzedni tydzień", style = MaterialTheme.typography.labelSmall)
                        LinearProgressIndicator(progress = {
                            (weekly.previousVolumeKg / maxVolume).toFloat().coerceIn(0f, 1f)
                        }, modifier = Modifier.fillMaxWidth())
                        Text("Różnica dotychczas: ${"%+.0f".format(weekly.volumeKg - weekly.previousVolumeKg)} kg")
                        Text("Bieganie, spacery i inne aktywności z Health Connect nie są doliczane do objętości ciężarów.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val lastCompleted = workouts.filter { it.ended > 0L }.maxByOrNull { it.ended }
            if (lastCompleted != null) {
                TextButton(onClick = { recoveryNote = !recoveryNote }) {
                    Text("😴 Mango Trener regeneracji")
                }
                if (recoveryNote) {
                    val elapsedHours = ((System.currentTimeMillis() - lastCompleted.ended)
                        .coerceAtLeast(0L) / 3600000L)
                    val today = java.time.LocalDate.now().toString()
                    val sleep = sports.daily.filter { it.date <= today }.maxByOrNull { it.date }
                        ?.takeIf { it.date >= java.time.LocalDate.now().minusDays(1).toString() }
                        ?.sleepMinutes
                    val check = sports.recovery.filter { it.date <= today }.maxByOrNull { it.date }
                        ?.takeIf { it.date >= java.time.LocalDate.now().minusDays(2).toString() }
                    if (sleep != null) Text("💤 Ostatni sen: ${sleep / 60} h ${sleep % 60} min")
                    if (check != null) Text("Energia: ${check.energy}/5 • zmęczenie: ${check.fatigue}/5")
                    val lowRecovery = (sleep != null && sleep < 360) ||
                        (check != null && (check.fatigue >= 4 || check.energy <= 2))
                    Text(when {
                        lowRecovery -> "Regeneracja może być niewystarczająca. Rozważ lżejszy trening."
                        lastCompleted.effort >= 8 && elapsedHours < 24 ->
                            "Ostatni trening był intensywny. Rozważ odpoczynek lub mniejsze obciążenie."
                        elapsedHours < 12 ->
                            "Od ostatniej sesji minęło mniej niż 12 godzin. Oceń zmęczenie."
                        else -> "Dostosuj obciążenie do samopoczucia i techniki."
                    }, style = MaterialTheme.typography.bodySmall)
                    if (sleep == null && check == null)
                        Text("Brak aktualnych danych snu lub samopoczucia. Sprawdź synchronizację Health Connect.",
                            style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedButton(
                onClick = {
                    val spotify = Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/"))
                        .setPackage("com.spotify.music")
                    val opened = runCatching { context.startActivity(spotify) }.isSuccess
                    if (!opened) runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://open.spotify.com/")))
                    }
                }, modifier = Modifier.fillMaxWidth()
            ) { Text("🎵 Otwórz Spotify — muzyka podczas treningu") }
            Text("Licznik, serie i pokaz ruchu offline nie odtwarzają dźwięku. " +
                "Jeśli zewnętrzny YouTube zatrzyma Spotify, odtwarzanie może wymagać ręcznego wznowienia.",
                style = MaterialTheme.typography.bodySmall)
        }

    }
}


@Composable
private fun WorkoutOfflineIllustration(exercise: String) {
    val context = LocalContext.current
    val picture by produceState<android.graphics.Bitmap?>(null, exercise) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val selectedVariant = context.getSharedPreferences("FITMangoTechniqueVariants", 0).getString(exercise, null)
            (0..1).firstNotNullOfOrNull { step ->
                ExerciseLibraryImageSource.technique(context, exercise, selectedVariant ?: exercise, step)
            } ?: ExerciseLibraryImageSource.preview(context, exercise)
        }
    }
    picture?.let {
        Image(it.asImageBitmap(), contentDescription = "Ilustracja ćwiczenia: $exercise",
            modifier = Modifier.fillMaxWidth().height(145.dp).testTag("workout_offline_illustration"),
            contentScale = ContentScale.Fit)
        ExerciseLibraryImageCredit(exercise)
    }
}

@Composable
private fun WorkoutSavedLeaf(workoutId: String, play: Boolean, onPlayed: () -> Unit) {
    val reduced = LocalReducedMangoMotion.current
    val tilt = remember(workoutId) { Animatable(0f) }
    LaunchedEffect(workoutId, reduced) {
        if (reduced) tilt.snapTo(0f)
        if (play) {
            onPlayed()
            if (!reduced) {
                tilt.animateTo(-14f, tween(115))
                tilt.animateTo(0f, tween(145))
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("workout_saved_leaf")) {
        Icon(Icons.Outlined.Eco, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = tilt.value })
        Text("Trening zapisany", style = MaterialTheme.typography.titleMedium)
    }
}
