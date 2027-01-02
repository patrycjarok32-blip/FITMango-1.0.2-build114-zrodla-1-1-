package com.example.ui.components

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.example.viewmodel.PostStrengthTreadmillVideo
import androidx.core.content.ContextCompat
import com.example.TreadmillTimer
import com.example.TreadmillTimerService
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.viewmodel.PostStrengthTreadmill
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.SportsData
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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

private val treadmillLowerGroups = setOf(TrainingMapGroup.THIGHS, TrainingMapGroup.GLUTES,
    TrainingMapGroup.CALVES, TrainingMapGroup.WHOLE_BODY)

internal fun treadmillRecovery(workout: WorkoutSession, history: List<WorkoutSession>, sports: com.example.viewmodel.SportsData):
    com.example.viewmodel.SportRecoveryAssessment.Result? {
    val day = runCatching { java.time.LocalDate.parse(workout.date) }.getOrNull() ?: return null
    // This recommendation is for the session that just finished, not today's recovery applied to an old workout.
    if (day != java.time.LocalDate.now()) return null
    val estimate = com.example.viewmodel.SportRecoveryAssessment.estimate(sports, day, history)
    // An incomplete step/sleep/training comparison must not be treated as evidence
    // of full recovery when choosing the treadmill incline.
    return when (estimate.recommendation) {
        com.example.viewmodel.SportRecoveryAssessment.Recommendation.UNKNOWN ->
            estimate.copy(level = com.example.viewmodel.SportRecoveryAssessment.Level.LIMITED)
        com.example.viewmodel.SportRecoveryAssessment.Recommendation.LIGHT,
        com.example.viewmodel.SportRecoveryAssessment.Recommendation.REST ->
            estimate.copy(level = com.example.viewmodel.SportRecoveryAssessment.Level.CAUTION)
        com.example.viewmodel.SportRecoveryAssessment.Recommendation.NORMAL -> estimate
    }
}

internal fun treadmillGuidedPlan(workout: WorkoutSession, history: List<WorkoutSession>,
    recovery: com.example.viewmodel.SportRecoveryAssessment.Result?): PostStrengthTreadmill.Plan {
    val lowerSets = TrainingMapSupport.entries(workout).filterKeys { it in treadmillLowerGroups }.values.sumOf { it.size }
    return PostStrengthTreadmill.suggestGuided(treadmillFocus(workout), workout, history, recovery, lowerSets)
}

@Composable
internal fun PostStrengthTreadmillCard(workout: WorkoutSession, history: List<WorkoutSession>,
    embedded: Boolean = false, onDismiss: () -> Unit = {},
    sportsData: SportsData = SportsData(), videoActions: PostStrengthVideoActions? = null,
    videoBusy: Boolean = false) {
    val focus = remember(workout) { treadmillFocus(workout) }
    val uriHandler = LocalUriHandler.current
    var videoOpenFailed by remember(workout.id) { mutableStateOf(false) }
    var selectedFilmId by rememberSaveable(workout.id) { mutableStateOf<String?>(null) }
    var showFilms by rememberSaveable(workout.id) { mutableStateOf(false) }
    val recovery = remember(workout, history, sportsData) { treadmillRecovery(workout, history, sportsData) }
    val suggestedPlan = remember(workout, history, recovery) { treadmillGuidedPlan(workout, history, recovery) }
    val recoveryCaution = suggestedPlan.variant == PostStrengthTreadmill.Variant.HARD
    var dismissed by rememberSaveable(workout.id) { mutableStateOf(false) }
    var details by rememberSaveable(workout.id) { mutableStateOf(!embedded) }
    var showOther by rememberSaveable(workout.id) { mutableStateOf(false) }
    var manualLimit by rememberSaveable(workout.id) { mutableIntStateOf(0) }
    var editingLimit by rememberSaveable(workout.id) { mutableStateOf(false) }
    val attendance = sportsData.postStrengthVideos.firstOrNull { it.workoutId == workout.id }
    val pendingElsewhere = sportsData.postStrengthVideos.any { !it.completed && it.workoutId != workout.id }
    val ownWalk = TreadmillTimer.session?.takeIf { it.workoutId == workout.id }
    val plan = ownWalk?.plan ?: if (manualLimit == 0) suggestedPlan
        else suggestedPlan.withInclineLimit(manualLimit)
    val films = remember(workout, history, plan, recoveryCaution) {
        PostStrengthTreadmillVideo.choicesForSession(workout, history, ::treadmillFocus,
            plan = plan, recoveryCaution = recoveryCaution)
    }
    val video = films.firstOrNull { it.id == selectedFilmId } ?: films.firstOrNull()
    val directCount = films.count { it.isDirectMatch(plan) }
    if (dismissed) return
    val other = TreadmillTimer.session?.takeIf {
        it.workoutId != workout.id && it.elapsed(SystemClock.elapsedRealtime()) < it.plan.durationMillis
    }
    // Never hide controls for a running or paused walk. Review the recommendation before starting.
    val expanded = details || ownWalk != null || other != null || attendance != null
    val content: @Composable () -> Unit = {
        Column(if (embedded) Modifier else Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (embedded) "Opcjonalne cardio" else "Marsz na bieżni po siłowym",
                style = MaterialTheme.typography.titleMedium)
            if (attendance == null) Text(plan.variant.label, modifier = Modifier.testTag("post_strength_treadmill_variant"),
                style = MaterialTheme.typography.titleSmall)
            if (embedded && ownWalk == null && other == null && attendance == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { details = !details }, modifier = Modifier.weight(1f).testTag("post_strength_treadmill_details")) {
                        Text(if (details) "Zwiń cardio" else "Zobacz trening cardio")
                    }
                    if (!details) TextButton(onClick = { dismissed = true; onDismiss() }) { Text("Pomiń") }
                }
                if (!expanded) Text("Mango Trener: " + MangoStrengthSessionCue.after(suggestedPlan) +
                    " Bieżnię ustawiasz ręcznie.", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("mango_post_strength_cue"))
            }
            if (expanded) {
                if (attendance == null && ownWalk == null) {
                    Text(plan.reason, style = MaterialTheme.typography.bodySmall)
                    Text("Sugerowany szczyt: ${plan.maximumIncline}% • limit: ${if (manualLimit == 0) 12 else manualLimit}%",
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("post_strength_treadmill_recommended_peak"))
                }
            if (attendance != null && videoActions != null) {
                PostStrengthVideoAttendanceRow(attendance, sportsData, history, videoBusy, videoActions)
            } else if (other != null) {
                TextButton(onClick = { showOther = true }) { Text("Wróć do rozpoczętego marszu") }
            } else {
                if (ownWalk == null) {
                    TextButton(onClick = { editingLimit = true }, modifier = Modifier.testTag("post_strength_treadmill_limit_edit")) {
                        Text(if (manualLimit == 0) "Ustaw limit nachylenia" else "Limit nachylenia: $manualLimit%")
                    }
                    Text("Cardio z trenerem na YouTube", style = MaterialTheme.typography.titleSmall)
                    Text("${PostStrengthTreadmillVideo.catalogSize} filmów w bibliotece • ${films.size} propozycji • $directCount zgodne zakresem i formatem",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("post_strength_treadmill_video_count"))
                    if (video != null) {
                        Text(video.title, modifier = Modifier.testTag("post_strength_treadmill_video_title"))
                        Text(video.fitLabelForPlan(plan), style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.testTag("post_strength_treadmill_video_fit"))
                        Text(video.cueForPlan(plan), style = MaterialTheme.typography.bodySmall)
                        Button(
                            enabled = !videoBusy && !pendingElsewhere,
                            onClick = {
                                videoOpenFailed = runCatching { uriHandler.openUri(video.url) }.isFailure
                                if (!videoOpenFailed) videoActions?.onOpened?.invoke(workout.id, video.id, video.title)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("post_strength_treadmill_video_open"),
                        ) { Text("Otwórz trening na YouTube") }
                    } else Text("Brak dobranych filmów przy tych ustawieniach. Skorzystaj z marszu w aplikacji.")
                    if (films.size > 1) {
                        TextButton(onClick = { showFilms = !showFilms },
                            modifier = Modifier.testTag("post_strength_treadmill_video_next")) {
                            Text(if (showFilms) "Zwiń propozycje" else "Pokaż wszystkie treningi (${films.size})")
                        }
                        if (showFilms) {
                            films.forEach { film ->
                                OutlinedCard(onClick = {
                                    selectedFilmId = film.id
                                    showFilms = false
                                    videoOpenFailed = false
                                }, modifier = Modifier.fillMaxWidth().testTag("post_strength_treadmill_video_choice_${film.id}")) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(film.title, style = MaterialTheme.typography.bodyMedium)
                                        Text(film.fitLabelForPlan(plan), style = MaterialTheme.typography.labelSmall)
                                        if (film.id == video?.id) Text("Wybrany", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    TextButton(
                        onClick = { videoOpenFailed = runCatching {
                            uriHandler.openUri(PostStrengthTreadmillVideo.searchUrl(focus, workout.effort, plan = plan, recoveryCaution = recoveryCaution))
                        }.isFailure },
                        modifier = Modifier.testTag("post_strength_treadmill_video_search"),
                    ) { Text("Szukaj więcej podobnych na YouTube") }
                    Text("Wyniki wyszukiwania nie są sprawdzone. Film i marsz w aplikacji to alternatywy.",
                        style = MaterialTheme.typography.bodySmall)
                    if (pendingElsewhere) Text("Dokończ lub anuluj rozpoczęte cardio w Dzisiaj.", style = MaterialTheme.typography.bodySmall)
                    Text("Bieżnię ustawiasz ręcznie.",
                        style = MaterialTheme.typography.bodySmall)
                    if (videoOpenFailed) Text("Nie udało się otworzyć YouTube. Nadal możesz użyć marszu w aplikacji.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Alternatywa: marsz w aplikacji • 20 min • ${plan.stages.size} etapów",
                        style = MaterialTheme.typography.titleSmall)
                }
                TreadmillTimerControls(workout.id, plan, onEnd = { dismissed = true; onDismiss() })
            }
            }
        }
    }
    val modifier = Modifier.fillMaxWidth().testTag("post_strength_treadmill")
    if (embedded) Column(modifier) { content() } else Card(modifier) { content() }
    if (showOther) TreadmillTimerDialog { showOther = false }
    if (editingLimit && ownWalk == null) {
        val limits = PostStrengthTreadmill.inclineLimits
        var pending by rememberSaveable(workout.id) { mutableIntStateOf(if (manualLimit == 0) limits.last else manualLimit.coerceIn(limits)) }
        AlertDialog(
            onDismissRequest = { editingLimit = false },
            title = { Text("Limit nachylenia podczas marszu") },
            text = {
                Column {
                    Text("Rozgrzewka i schłodzenie: 1%. Wybrany limit to maksimum, nie cel do osiągnięcia.")
                    Text("Do $pending%")
                    Slider(
                        value = pending.toFloat(),
                        onValueChange = { pending = it.roundToInt().coerceIn(limits) },
                        valueRange = limits.first.toFloat()..limits.last.toFloat(),
                        steps = limits.last - limits.first - 1,
                        modifier = Modifier.testTag("treadmill_incline_limit"),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { manualLimit = pending; editingLimit = false }) { Text("Użyj limitu") }
            },
            dismissButton = {
                TextButton(onClick = { manualLimit = 0; editingLimit = false }) { Text("Użyj sugestii") }
            },
        )
    }
}

@Composable
internal fun TreadmillTimerDialog(onDismiss: () -> Unit) {
    val current = TreadmillTimer.session
    if (current == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Marsz na bieżni") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TreadmillTimerControls(current.workoutId, current.plan, onEnd = onDismiss, compact = true)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Wróć do aplikacji") } })
}

private fun notificationPermissionMissing(context: Context) = Build.VERSION.SDK_INT >= 33 &&
    ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED

@Composable
internal fun TreadmillTimerControls(workoutId: String, plan: PostStrengthTreadmill.Plan, onEnd: () -> Unit,
                                   compact: Boolean = false) {
    val context = LocalContext.current
    val session = TreadmillTimer.session?.takeIf { it.workoutId == workoutId }
    var clock by remember(workoutId) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var notificationUnavailable by rememberSaveable(workoutId) { mutableStateOf(false) }
    var askedPermission by rememberSaveable(workoutId) { mutableStateOf(false) }
    var fullscreen by rememberSaveable(workoutId) { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (TreadmillTimer.session?.workoutId == workoutId) {
            notificationUnavailable = !allowed || !TreadmillTimerService.showIfAllowed(context)
        }
    }
    LaunchedEffect(session) {
        clock = SystemClock.elapsedRealtime()
        while (session?.running == true) {
            TreadmillTimer.finishIfElapsed(clock)
            if (session.elapsed(clock) >= session.plan.durationMillis) break
            delay(250L)
            clock = SystemClock.elapsedRealtime()
        }
    }
    val elapsed = session?.elapsed(clock) ?: 0L
    val step = plan.stepAt(elapsed)
    val stage = step?.stage
    val running = session?.running == true
    val controls: @Composable () -> Unit = {
        if (session == null && !compact) {
            plan.stages.forEach {
                Text("${it.name} · ${it.minutes} min · ${it.speed} km/h · ${it.incline}",
                    style = MaterialTheme.typography.bodySmall)
            }
            Text("Tempo i nachylenie są orientacyjne. Bieżnię ustawiasz ręcznie. Jeśli źle się czujesz lub coś Cię boli, przerwij albo pomiń.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (stage == null) {
            if (session != null) TreadmillStageBands(plan, elapsed)
            Text("Czas marszu minął. Aplikacja nie zapisała dodatkowej aktywności.")
        } else if (session != null) {
            TreadmillStagePanel(plan, elapsed, running)
            if (!fullscreen) {
                OutlinedButton(onClick = { fullscreen = true },
                    modifier = Modifier.fillMaxWidth().testTag("treadmill_fullscreen")) {
                    Text("Pełny ekran bieżni")
                }
            }
        }
        if (stage != null) {
            Button(onClick = {
                val now = SystemClock.elapsedRealtime()
                clock = now
                TreadmillTimer.toggle(workoutId, plan, now)
                if (!running) {
                    if (notificationPermissionMissing(context) && !askedPermission) {
                        askedPermission = true
                        permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else notificationUnavailable = !TreadmillTimerService.showIfAllowed(context)
                }
            }, modifier = Modifier.testTag("post_strength_treadmill_control")) {
                Text(if (running) "Wstrzymaj odliczanie" else if (session != null) "Wznów marsz" else "Rozpocznij marsz")
            }
        }
        if (notificationUnavailable && stage != null && session != null) {
            Text("Licznik działa w aplikacji. Aby widzieć go na pasku, włącz powiadomienia FITMango.",
                style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { TreadmillTimer.end(workoutId); fullscreen = false; onEnd() },
            modifier = Modifier.testTag("post_strength_treadmill_dismiss")) {
            Text(if (stage == null) "Zamknij" else if (session != null) "Zakończ marsz" else "Pomiń")
        }
    }
    if (fullscreen && session != null) {
        Text("Licznik otwarty na pełnym ekranie", style = MaterialTheme.typography.bodySmall)
        Dialog(onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            val view = LocalView.current
            DisposableEffect(view) {
                val previous = view.keepScreenOn
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = previous }
            }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Mango • Bieżnia", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { fullscreen = false }, modifier = Modifier.testTag("treadmill_exit_fullscreen")) {
                            Text("Wróć")
                        }
                    }
                    controls()
                }
            }
        }
    } else {
        if (fullscreen) LaunchedEffect(Unit) { fullscreen = false }
        controls()
    }
}
