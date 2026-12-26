package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.graphicsLayer
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** Honors Android's animator scale and touch-exploration accessibility preference. */
@Composable
internal fun progressMotionEnabled(): Boolean {
    val context = LocalContext.current
    val scale = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    return scale > 0f
}

@Composable
fun WeightTrendChart(points: List<WeightPoint>) {
    var selection by remember(points) { mutableIntStateOf(-1) }
    val selected = points.getOrNull(selection)
    val days = remember(points) { points.map { LocalDate.parse(it.date).toEpochDay() } }
    if (points.size < 2) { Text("Dodaj pomiary z co najmniej dwóch dat, aby zobaczyć wykres."); return }
    val smooth = remember(points) { EffectsSupport.smoothed(points) }
    val motion = progressMotionEnabled() && !LocalReducedMangoMotion.current
    val lineReveal = remember(points) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(points, motion) {
        if (!motion) lineReveal.snapTo(1f)
        else {
            lineReveal.snapTo(0f)
            lineReveal.animateTo(1f, tween(650))
        }
    }
    val drawFraction = lineReveal.value
    val lo = points.minOf { it.kg } - .5; val hi = points.maxOf { it.kg } + .5
    val from = LocalDate.parse(points.first().date).toEpochDay(); val to = LocalDate.parse(points.last().date).toEpochDay()
    val rawColor = MangoCoral; val trendColor = MaterialTheme.colorScheme.secondary; val axis = MaterialTheme.colorScheme.outline
    val values = points.map { it.kg }
    val averageWeight = values.average()
    val minWeight = values.minOrNull() ?: 0.0
    val maxWeight = values.maxOrNull() ?: 0.0
    val weightChange = points.last().kg - points.first().kg
    val changeLabel = String.format(
        java.util.Locale.getDefault(), "%+.1f kg", weightChange
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("kg • ${String.format(java.util.Locale.getDefault(), "%.1f–%.1f", lo, hi)}",
            style = MaterialTheme.typography.bodySmall)
        Text("Zmiana w okresie: $changeLabel", color = MaterialTheme.colorScheme.secondary,
            style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Średnia: ${String.format(java.util.Locale.getDefault(), "%.2f", averageWeight)} kg",
            color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        Text("Min–max: ${String.format(java.util.Locale.getDefault(), "%.1f–%.1f", minWeight, maxWeight)} kg",
            color = GoldAccent, style = MaterialTheme.typography.bodySmall)
    }
    val firstWeek = points.filter { point ->
        runCatching { !LocalDate.parse(point.date).isAfter(LocalDate.parse(points.first().date).plusDays(6)) }.getOrDefault(false)
    }
    val lastWeek = points.filter { point ->
        runCatching { !LocalDate.parse(point.date).isBefore(LocalDate.parse(points.last().date).minusDays(6)) }.getOrDefault(false)
    }
    if (firstWeek.isNotEmpty() && lastWeek.isNotEmpty()) {
        val firstAverage = firstWeek.map { it.kg }.average()
        val lastAverage = lastWeek.map { it.kg }.average()
        val averageDelta = lastAverage - firstAverage
        Text("Zmiana średniej z pierwszych i ostatnich 7 dni: " +
            String.format(java.util.Locale.getDefault(), "%+.2f kg", averageDelta),
            style = MaterialTheme.typography.bodySmall)
        Text("Trend jest orientacyjny. Pojedynczy pomiar i krótkie wahania wagi nie przesądzają o postępach.",
            style = MaterialTheme.typography.bodySmall)
    }
    Text("Liczba pomiarów: ${points.size} • zakres: ${points.first().date} – ${points.last().date}",
        style = MaterialTheme.typography.labelSmall)
    val selectedFraction = days.getOrNull(selection)?.let { WeightChartCursorSupport.fraction(it, from, to) }
    Column(Modifier.padding(horizontal = 8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 46.dp)) {
            val lane = maxWidth
            val labelWidth = lane.coerceAtMost(140.dp)
            val firstX = (lane * (selectedFraction ?: 0f) - labelWidth / 2).coerceIn(0.dp, lane - labelWidth)
            val labelX by animateDpAsState(firstX, tween(if (motion) 110 else 0), label = "weight_cursor_label")
            selected?.let { point ->
                val dateFmt = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
                Surface(Modifier.offset(x = labelX).width(labelWidth), color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                    Text(
                        "${LocalDate.parse(point.date).format(dateFmt)} • " +
                            String.format(java.util.Locale.getDefault(), "%.2f kg", point.kg),
                        modifier = Modifier.padding(7.dp).testTag("effects_weight_cursor_label"),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(170.dp)
            .semantics { contentDescription = "Wykres wagi: ${points.size} pomiarów. Średnia ${String.format(java.util.Locale.getDefault(), "%.1f", averageWeight)} kilogramów. Zmiana $changeLabel. Zakres ${points.first().date} do ${points.last().date}." }
            .testTag("effects_weight_chart")
            .pointerInput(days) {
                detectTapGestures { tap ->
                    selection = WeightChartCursorSupport.nearest(days, tap.x / size.width.coerceAtLeast(1)) ?: -1
                }
            }
            .pointerInput(days) {
                detectHorizontalDragGestures(onDragStart = { pos ->
                    selection = WeightChartCursorSupport.nearest(days, pos.x / size.width.coerceAtLeast(1)) ?: -1
                }) { change, _ ->
                    selection = WeightChartCursorSupport.nearest(days, change.position.x / size.width.coerceAtLeast(1)) ?: -1
                    change.consume()
                }
            }) {
            fun position(p: WeightPoint) = Offset(WeightChartCursorSupport.fraction(
                LocalDate.parse(p.date).toEpochDay(), from, to) * size.width,
                ((hi - p.kg) / (hi - lo) * size.height).toFloat())
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            fun animatedSegment(a: WeightPoint, b: WeightPoint, color: androidx.compose.ui.graphics.Color, thickness: Float) {
                val aX = position(a).x
                val bX = position(b).x
                val revealX = size.width * drawFraction
                if (aX <= revealX) {
                    val fraction = if (bX <= aX) 1f else ((revealX - aX) / (bX - aX)).coerceIn(0f, 1f)
                    val begin = position(a)
                    val end = position(b)
                    drawLine(color, begin, Offset(begin.x + (end.x - begin.x) * fraction, begin.y + (end.y - begin.y) * fraction), thickness)
                }
            }
            points.zipWithNext().forEach { (a, b) -> animatedSegment(a, b, rawColor.copy(alpha = .4f), 1.dp.toPx()) }
            points.filter { position(it).x <= size.width * drawFraction }.forEach { drawCircle(rawColor, 3.dp.toPx(), position(it)) }
            smooth.zipWithNext().forEach { (a, b) -> animatedSegment(a, b, trendColor, 3.dp.toPx()) }
            selected?.let { point ->
                val p = position(point)
                drawLine(axis.copy(alpha = .7f), Offset(p.x, 0f), Offset(p.x, size.height), 1.dp.toPx())
                drawCircle(trendColor, 6.dp.toPx(), p, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(points.first().date, style = MaterialTheme.typography.bodySmall); Text(points.last().date, style = MaterialTheme.typography.bodySmall) }
    Text("Punkty: pomiary. Linia: średnia z 7 dni (min. 2 pomiary). Dotknij lub przesuń palcem po wykresie.",
        style = MaterialTheme.typography.bodySmall)
    if (selected != null) points.getOrNull(selection - 1)?.let { previous ->
        Text("Od poprzedniego pomiaru: " + String.format(java.util.Locale.getDefault(), "%+.2f kg", selected.kg - previous.kg),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_weight_cursor_delta"))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(enabled = selection > 0, onClick = { selection-- }) { Text("‹ Poprzedni") }
        TextButton(enabled = selection < points.lastIndex, onClick = { selection++ }) { Text("Następny ›") }
    }
}

@Composable
fun EffectsScreen(viewModel: DietaViewModel, onBack: () -> Unit, onProfile: () -> Unit, onSport: () -> Unit = {}, onAi: () -> Unit = {}, onMeasurements: () -> Unit = {}, onPhotos: () -> Unit = {}) {
    val context = LocalContext.current
    val motion = progressMotionEnabled()
    val weights by viewModel.weightLogs.collectAsStateWithLifecycle()
    val measurements by viewModel.bodyMeasurements.collectAsStateWithLifecycle()
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val confirmations by viewModel.healthConnect.weeklyEnergy.confirmations.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val dietBreaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val revision by viewModel.usability.revision.collectAsStateWithLifecycle()
    val aiBusy by viewModel.effectsAiBusy.collectAsStateWithLifecycle()
    val aiText by viewModel.effectsAiResult.collectAsStateWithLifecycle()
    val health by viewModel.healthConnect.healthConnectSync.collectAsStateWithLifecycle()
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val today = LocalDate.parse(date)
    val phases by viewModel.reductionPhases.phases.collectAsStateWithLifecycle(initialValue = emptyList())
    val analysisFloor = DietBreak.analysisFloor(dietBreaks, today, phases)
    val dietPaused = dietBreaks.any { today in it }
    val currentRecompositionPhase = phases.filter { it.start <= today }.maxByOrNull { it.start }
        ?.takeIf { it.goal == "Rekompozycja" }?.start
    val recompositionFloor = listOfNotNull(analysisFloor, currentRecompositionPhase).maxOrNull()
    fun inCurrentStage(raw: String) = analysisFloor == null ||
        (ReductionPhaseSupport.date(raw)?.let { it >= analysisFloor } == true)
    var range by rememberSaveable { mutableIntStateOf(30) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableIntStateOf(0) }
    var adjustment by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showGoalPicker by rememberSaveable { mutableStateOf(false) }
    val settings by produceState(EffectsSettings(), revision) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { EffectsSupport.read(context) }.getOrDefault(EffectsSettings()) } }
    val sportsViewModel: SportsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val sports by sportsViewModel.data.collectAsStateWithLifecycle()
    val workouts by sportsViewModel.workouts.collectAsStateWithLifecycle()
    val energySettings by produceState<com.example.viewmodel.EnergyProfileSettings?>(null, revision) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { EnergyCalculatorSupport.read(context) }.getOrNull() } }
    val scaleMeasurements by produceState<List<com.example.viewmodel.ScaleMeasurement>>(emptyList(), revision) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { ScaleMeasurementsSupport.read(context) }.getOrDefault(emptyList()) } }
    val report by produceState<EffectsReport?>(null, weights, measurements, days, confirmations, profile, sports, settings, date, range, energySettings, scaleMeasurements, analysisFloor) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { EffectsSupport.analyze(ScaleMeasurementsSupport.withScaleWeights(weights, scaleMeasurements), measurements, days, confirmations, profile, sports, settings, today, range, energySettings, analysisFloor) }
    }
    val recomposition by produceState<RecompositionReport?>(null, profile?.goal, weights, measurements, days,
        confirmations, sports, settings, today, range, scaleMeasurements, recompositionFloor, dietPaused) {
        value = null
        if (profile?.goal == "Rekompozycja" && !dietPaused) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            RecompositionSupport.build(today, range, settings.goalChanged,
                ScaleMeasurementsSupport.withScaleWeights(weights, scaleMeasurements), measurements, days, confirmations, sports, settings, recompositionFloor)
        }
    }
    val weeklyGuidance by produceState<WeeklyGuidance?>(null, date, weights, measurements, scaleMeasurements, days, confirmations, settings.cycleStarts, analysisFloor) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val from = maxOf(today.minusDays(7), analysisFloor ?: LocalDate.MIN).toString()
            val until = today.minusDays(1).toString()
            val approvals = confirmations.associateBy { it.date }
            val confirmed = days.distinctBy { it.date }.count { day ->
                day.date in from..until && day.meals.isNotEmpty() &&
                    WeeklyEnergySupport.isFoodConfirmed(day, approvals[day.date])
            }
            val points = EffectsSupport.weightPoints(ScaleMeasurementsSupport.withScaleWeights(weights, scaleMeasurements), measurements)
            WeeklyGuidanceSupport.build(today, confirmed, points, settings.cycleStarts, analysisFloor)
        }
    }
    var low by rememberSaveable { mutableStateOf("") }; var high by rememberSaveable { mutableStateOf("") }
    var hunger by rememberSaveable(date) { mutableIntStateOf(3) }; var energy by rememberSaveable(date) { mutableIntStateOf(3) }
    var sleep by rememberSaveable(date) { mutableStateOf("") }
    LaunchedEffect(settings.low, settings.high) { low = settings.low?.toString().orEmpty(); high = settings.high?.toString().orEmpty() }
    LaunchedEffect(settings.wellbeing, date) { settings.wellbeing.find { it.date == date }?.let { hunger = it.hunger; energy = it.energy; sleep = it.sleepHours?.toString().orEmpty() } }
    fun completed(error: String?) { busy = false; message = error; if (error == null) feedback++ }
    fun n(value: Double?, unit: String) = value?.let { String.format(java.util.Locale.getDefault(), "%.2f %s", it, unit) } ?: "brak danych"
    LazyColumn(Modifier.fillMaxSize().background(DarkBackground).padding(horizontal = 16.dp), state = rememberLazyListState(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FitMangoAssetIcon(com.example.R.drawable.fit_icon_progress,
                    modifier = Modifier.padding(end = 8.dp).size(34.dp))
                Text("Moje postępy", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("Wróć") }
            }
            if (dietPaused) Text("Przerwa od diety • bez zatwierdzania dni i oceny efektów.",
                modifier = Modifier.testTag("effects_diet_break"))
            else if (analysisFloor != null) Text("Bieżące efekty od $analysisFloor. Przerwy i wcześniejsze etapy są dostępne osobno w historii.",
                style = MaterialTheme.typography.bodySmall)
            SuccessFeedback(feedback, "Zapisano")
            message?.let { Text(it, color = ErrorInk) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(14, 30, 90).forEach { value -> FilterChip(range == value, { range = value }, label = { Text("$value dni") }) } }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Cel: ${profile?.goal ?: "nieustawiony"}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { showGoalPicker = !showGoalPicker }) { Text(if (showGoalPicker) "Zamknij" else "Zmień cel") }
            }
            if (showGoalPicker) {
                Column {
                    listOf("Redukcja", "Utrzymanie", "Budowanie masy", "Rekompozycja").forEach { goal ->
                        FilterChip(profile?.goal == goal, {
                            busy = true
                            viewModel.setEffectsGoal(goal) { error ->
                                completed(error)
                                if (error == null) showGoalPicker = false
                            }
                        }, enabled = !busy, label = { Text(goal) })
                    }
                    Text("Zmiana celu kalorii wymaga osobnego zatwierdzenia.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        profile?.takeIf { it.goal == "Rekompozycja" && !dietPaused }?.let { currentProfile ->
            item(key = "recomposition_report") { RecompositionCard(recomposition, currentProfile, onProfile, onMeasurements, onSport) }
        }
        item(key = "reduction_phase_history") {
            ReductionPhaseCard(viewModel.reductionPhases, dietBreaks, today, profile,
                ScaleMeasurementsSupport.withScaleWeights(weights, scaleMeasurements), measurements, onProfile)
        }
        weeklyGuidance?.let { guidance ->
            item {
                MangoCard(Modifier.fillMaxWidth().testTag("effects_weekly_guidance")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Raport tygodniowy", style = MaterialTheme.typography.titleMedium)
                        Text("Ostatnie 7 zakończonych dni · ${today.minusDays(7)} – ${today.minusDays(1)}",
                            style = MaterialTheme.typography.labelSmall)
                        Text(guidance.action, style = MaterialTheme.typography.titleSmall)
                        Text(guidance.evidence, style = MaterialTheme.typography.bodySmall)
                        guidance.cycle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        item {
            val current = report?.takeIf { it.analysisFloor == analysisFloor }
            if (current != null && !dietPaused && profile?.goal != "Rekompozycja") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProgressMetric("Aktualna waga", current.points.lastOrNull()?.kg?.let { n(it, "kg") } ?: "—", Icons.Outlined.MonitorWeight, Modifier.weight(1f))
                    ProgressMetric("Zmiana wagi", if (current.points.size >= 2) n(current.points.last().kg - current.points.first().kg, "kg") else "—", Icons.Outlined.ShowChart, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProgressMetric("Cel dzienny", profile?.targetCalories?.let { "$it kcal" } ?: "—", Icons.Outlined.LocalFireDepartment, Modifier.weight(1f))
                    ProgressMetric("Trend tygodniowy", n(current.trendKgWeek, "kg"), Icons.Outlined.Timeline, Modifier.weight(1f))
                }
                Text(current.summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressShortcut("Sylwetka", Icons.Outlined.MonitorWeight, onMeasurements, Modifier.weight(1f), "progress_hub_body")
                ProgressShortcut("Zdjęcia", Icons.Outlined.CameraAlt, onPhotos, Modifier.weight(1f), "progress_hub_photos")
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressShortcut("Trening", Icons.Outlined.FitnessCenter, onSport, Modifier.weight(1f), "progress_hub_sport")
                ProgressShortcut("Analiza AI", Icons.Outlined.AutoAwesome, onAi, Modifier.weight(1f), "progress_hub_ai")
            }
        }
        item(key = "weekly_balance_readout") {
            WeeklySummaryCard(viewModel, detailed = true) {
                if (!dietPaused && (analysisFloor == null || analysisFloor <= today.minusDays(28))) {
                    PlateauComparisonCard(viewModel, today,
                        ScaleMeasurementsSupport.withScaleWeights(weights, scaleMeasurements), measurements,
                        days, confirmations, sports, workouts, analysisFloor)
                } else Text("Porównanie trendu będzie dostępne po zebraniu danych po przerwie.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { CollapsibleMangoCard("Wspólny raport AI • sylwetka, dieta i sport", "effects_ai") {
            Text("Jeden raport obejmuje pomiary sylwetki, daty zdjęć, dietę, treningi i dostępne dane Health Connect. Zdjęcia nie są wysyłane do AI ani oceniane wizualnie. Raport lokalny działa bez AI. Po nowych wpisach wygeneruj analizę ponownie.")
            TextButton(onClick = onProfile) { Text("Ustawienia AI w Profilu") }
            val aiPulse by animateFloatAsState(if (aiBusy && motion) 0.72f else 1f, animationSpec = tween(if (motion) 450 else 0), label = "ai_busy_pulse")
            Button(enabled = !aiBusy && report != null && !dietPaused && (analysisFloor == null || analysisFloor < today), onClick = { viewModel.runEffectsAiAnalysis(range) }) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp).graphicsLayer { alpha = aiPulse })
                Spacer(Modifier.width(8.dp))
                Text(if (aiBusy) "Przygotowywanie…" else "Wyjaśnij moje efekty")
            }
            if (aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            com.example.ui.components.WeeklyDiaryCoverageCard(viewModel)
            AnimatedVisibility(visible = !dietPaused && aiText.isNotBlank(), enter = if (motion) fadeIn(tween(280)) else fadeIn(tween(0)), exit = fadeOut(tween(0))) { com.example.ui.components.DietitianReportContent(aiText) }
        } }
        item {
            val sorted = measurements.filter { !dietPaused && inCurrentStage(it.date) && it.weightKg.isFinite() && it.weightKg > 0f }
                .sortedBy { it.date }
            val first = sorted.firstOrNull()
            val last = sorted.lastOrNull()
            Card(colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Moja przemiana • pomiary sylwetki", style = MaterialTheme.typography.titleMedium)
                    if (first != null && last != null && first.id != last.id) {
                        val difference = com.example.viewmodel.MangoDailyTools.weightChange(
                            first.weightKg, last.weightKg)
                        Text("Od ${first.date} do ${last.date}")
                        if (difference != null) Text("Zmiana masy: " +
                            String.format(java.util.Locale.getDefault(), "%+.1f kg", difference))
                        if (first.waistCm > 0f && last.waistCm > 0f)
                            Text("Zmiana talii: " + String.format(java.util.Locale.getDefault(),
                                "%+.1f cm", last.waistCm - first.waistCm))
                        Text("To porównanie zapisanych pomiarów, nie ocena wyglądu.",
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(if (dietPaused) "Ocena efektów wstrzymana. Pomiary pozostają w historii." else "Dodaj co najmniej dwa pomiary, aby porównać postępy.")
                    }
                }
            }
        }
        val r = report?.takeIf { it.analysisFloor == analysisFloor }
        if (r != null) {
            if (!dietPaused) item {
                val check = remember(days, confirmations, r.points, today, sports.history, analysisFloor) {
                    DeficitMonitorSupport.evaluate(days, confirmations, r.points, today, sessions = sports.history, analysisFloor = analysisFloor)
                }
                var expanded by rememberSaveable { mutableStateOf(false) }
                var contextRevision by remember { mutableIntStateOf(0) }
                var contextDayOffset by rememberSaveable { mutableIntStateOf(0) }
                val contextDay = today.minusDays(contextDayOffset.toLong())
                val contextEntries = remember(contextRevision) { DeficitContextStore.read(context) }
                Card(modifier = Modifier.fillMaxWidth().testTag("deficit_monitor"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Czy mój deficyt działa? • ${check.periodDays} dni", style = MaterialTheme.typography.titleMedium)
                        Text(check.status, style = MaterialTheme.typography.titleLarge)
                        Text(check.weightStatus, style = MaterialTheme.typography.bodyMedium)
                        Text("Wiarygodność: " + check.confidence, style = MaterialTheme.typography.bodySmall)
                        if (expanded) {
                        Text(check.foodStatus, style = MaterialTheme.typography.bodyMedium)
                        Text("Kalorie treningowe z zegarka: " + (check.averageWatchActiveKcal?.let {
                            String.format(java.util.Locale.getDefault(), "%.0f kcal na sesję z odczytem", it)
                        } ?: "brak danych") + " • wszystkie sesje: " + check.watchSessions,
                            style = MaterialTheme.typography.bodySmall)
                        Text("To kontekst aktywności, nie całkowity wydatek energetyczny. Nie dodawaj drugi raz do TDEE.",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Wspólny wykres: waga • kroki • oznaczenia", style = MaterialTheme.typography.titleSmall)
                        val chartStart = today.minusDays(28)
                        val chartWeights = r.points.mapNotNull { point ->
                            val day = runCatching { LocalDate.parse(point.date) }.getOrNull()
                            if (day != null && day in chartStart..today.minusDays(1) && point.kg.isFinite() && point.kg > 0)
                                day to point.kg else null
                        }.distinctBy { it.first }.sortedBy { it.first }
                        val chartSteps = sports.daily.mapNotNull { entry ->
                            val day = runCatching { LocalDate.parse(entry.date) }.getOrNull()
                            val count = entry.steps
                            if (day != null && inCurrentStage(day.toString()) && day in chartStart..today.minusDays(1) && count != null && count >= 0)
                                day to count.toDouble() else null
                        }.distinctBy { it.first }
                        val chartMarks = contextEntries.keys.mapNotNull { key ->
                            runCatching { LocalDate.parse(key) }.getOrNull()?.takeIf { inCurrentStage(it.toString()) && it in chartStart..today.minusDays(1) }
                        }
                        val weightColor = MaterialTheme.colorScheme.primary
                        val stepsColor = MaterialTheme.colorScheme.tertiary
                        val markColor = MaterialTheme.colorScheme.error
                        val gridColor = MaterialTheme.colorScheme.outlineVariant
                        val minKg = chartWeights.minOfOrNull { it.second } ?: 0.0
                        val kgRange = ((chartWeights.maxOfOrNull { it.second } ?: minKg) - minKg).coerceAtLeast(0.5)
                        val maxSteps = (chartSteps.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
                        var chartDay by rememberSaveable { mutableIntStateOf(27) }
                        if (chartWeights.isEmpty() && chartSteps.isEmpty() && chartMarks.isEmpty()) {
                            Text("Brak danych do wykresu. Dodaj ważenia, aktywność lub oznaczenia.")
                        } else {
                            Canvas(Modifier.fillMaxWidth().height(210.dp).testTag("deficit_combined_chart")
                                .semantics { contentDescription = "Wykres z 28 dni: linia wagi, słupki kroków i punkty oznaczeń. Osobne skale." }
                                .pointerInput(today) { detectTapGestures { tap ->
                                    chartDay = ((tap.x / size.width.coerceAtLeast(1)) * 27f).toInt().coerceIn(0, 27)
                                } }) {
                                fun xpos(day: LocalDate) = java.time.temporal.ChronoUnit.DAYS.between(chartStart, day).toFloat() / 27f * size.width
                                drawLine(gridColor, Offset(0f, size.height * .60f), Offset(size.width, size.height * .60f), 1.dp.toPx())
                                val locations = chartWeights.map { (day, kg) ->
                                    Offset(xpos(day), (size.height * (.55 - .48 * ((kg - minKg) / kgRange))).toFloat())
                                }
                                locations.zipWithNext().forEach { (a, b) -> drawLine(weightColor, a, b, 2.dp.toPx()) }
                                locations.forEach { drawCircle(weightColor, 3.dp.toPx(), it) }
                                chartSteps.forEach { (day, steps) ->
                                    val x = xpos(day)
                                    drawLine(stepsColor, Offset(x, size.height * .90f),
                                        Offset(x, size.height * (.90f - .25f * (steps / maxSteps).toFloat())),
                                        (size.width / 45f).coerceAtLeast(2f))
                                }
                                chartMarks.forEach { day -> drawCircle(markColor, 3.5.dp.toPx(), Offset(xpos(day), size.height * .97f)) }
                                val cursor = xpos(chartStart.plusDays(chartDay.toLong()))
                                drawLine(gridColor, Offset(cursor, 0f), Offset(cursor, size.height), 1.dp.toPx())
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(chartStart.toString(), style = MaterialTheme.typography.labelSmall)
                                Text(today.minusDays(1).toString(), style = MaterialTheme.typography.labelSmall)
                            }
                            val selectedDay = chartStart.plusDays(chartDay.toLong())
                            val selectedWeight = chartWeights.find { it.first == selectedDay }?.second
                            val selectedSteps = chartSteps.find { it.first == selectedDay }?.second
                            Text("Dzień: " + selectedDay + " • waga: " +
                                (selectedWeight?.let { String.format(java.util.Locale.getDefault(), "%.2f kg", it) } ?: "brak") +
                                " • kroki: " + (selectedSteps?.toLong()?.toString() ?: "brak"),
                                style = MaterialTheme.typography.bodySmall)
                            val selectedMarks = contextEntries[selectedDay.toString()].orEmpty()
                            if (selectedMarks.isNotEmpty()) Text("Oznaczenia: " +
                                selectedMarks.mapNotNull { DeficitContextStore.options()[it] }.joinToString(", "),
                                style = MaterialTheme.typography.bodySmall)
                            Text("Linia: kg • słupki: kroki • punkty: oznaczenia. Dotknij wykresu, aby wybrać dzień. Skale niezależne; brak dowodu przyczynowości.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text(check.explanation, style = MaterialTheme.typography.bodySmall)
                        Text("Zatwierdzone dni: ${check.approvedDays}/${check.periodDays} • ważenia: ${check.weightReadings}")
                        check.averageCalories?.let {
                            Text("Średnie spożycie (tylko zatwierdzone dni): " + String.format(java.util.Locale.getDefault(), "%.0f kcal/dzień", it))
                        }
                        check.averageGoalDifference?.let {
                            Text("Różnica od celu jedzenia (nie deficyt): " +
                                String.format(java.util.Locale.getDefault(), "%+.0f kcal/dzień", it))
                        }
                        check.weightChange?.let {
                            Text("Zmiana średniej z pierwszego i ostatniego tygodnia: " +
                                String.format(java.util.Locale.getDefault(), "%+.2f kg", it))
                        }
                        }
                        TextButton(onClick = { expanded = !expanded },
                            modifier = Modifier.testTag("deficit_monitor_details")) {
                            Text(if (expanded) "Ukryj szczegóły" else "Dlaczego? Co sprawdzić?")
                        }
                        if (expanded) {
                            if (check.weekdayCalories != null && check.weekendCalories != null) {
                                Text("Dni robocze: " + String.format(java.util.Locale.getDefault(), "%.0f", check.weekdayCalories) +
                                    " kcal • weekendy: " + String.format(java.util.Locale.getDefault(), "%.0f", check.weekendCalories) + " kcal")
                                Text("Średnie wyłącznie z zatwierdzonych dni; liczba dni może się różnić.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Możliwe wyjaśnienia i ograniczenia", style = MaterialTheme.typography.titleSmall)
                            Text("Cykl menstruacyjny, regeneracja po treningu i wahania wody mogą maskować zmianę masy. Porównuj pomiary w podobnej fazie cyklu, jeśli dotyczy. Bez zapisów nie ustalamy fazy ani przyczyny.", style = MaterialTheme.typography.bodySmall)
                            check.observations.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                            Text("Na kolejne 7–14 dni", style = MaterialTheme.typography.titleSmall)
                            check.actions.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                            val startDate = today.minusDays(28)
                            val activityDays = sports.daily.filter { entry ->
                                runCatching { inCurrentStage(entry.date) && LocalDate.parse(entry.date) in startDate..today.minusDays(1) }.getOrDefault(false)
                            }
                            val steps = activityDays.mapNotNull { it.steps?.takeIf { value -> value >= 0 } }
                            val sleeps = activityDays.mapNotNull { it.sleepMinutes?.takeIf { value -> value > 0 } }
                            Text("Aktywność i sen • kontekst", style = MaterialTheme.typography.titleSmall)
                            Text(steps.takeIf { it.isNotEmpty() }?.let {
                                "Kroki: średnio " + String.format(java.util.Locale.getDefault(), "%.0f", it.average()) + " z " + it.size + " dni"
                            } ?: "Kroki: brak danych", style = MaterialTheme.typography.bodySmall)
                            Text(sleeps.takeIf { it.isNotEmpty() }?.let {
                                "Sen: średnio " + String.format(java.util.Locale.getDefault(), "%.1f h", it.average() / 60.0) + " z " + it.size + " dni"
                            } ?: "Sen: brak danych", style = MaterialTheme.typography.bodySmall)
                            Text("Średnie wagi w kolejnych tygodniach", style = MaterialTheme.typography.titleSmall)
                            (3 downTo 0).forEach { offset ->
                                val end = today.minusDays(1 + offset * 7L)
                                val begin = end.minusDays(6)
                                val weightsInWeek = r.points.filter { point ->
                                    runCatching { LocalDate.parse(point.date) in begin..end }.getOrDefault(false)
                                }
                                if (weightsInWeek.size >= 2) Text(
                                    begin.toString() + " – " + end.toString() + ": " + String.format(java.util.Locale.getDefault(), "%.2f kg", weightsInWeek.map { it.kg }.average()),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Czynniki wpływające na wagę • opcjonalne oznaczenia", style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { contextDayOffset = (contextDayOffset + 1).coerceAtMost(27) }) {
                                    Text("◀ Poprzedni")
                                }
                                Text(contextDay.toString(), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { contextDayOffset = (contextDayOffset - 1).coerceAtLeast(0) }) {
                                    Text("Następny ▶")
                                }
                            }
                            Text("Wybierz dzień i zaznacz obserwowane czynniki. To nie diagnoza.",
                                style = MaterialTheme.typography.bodySmall)
                            DeficitContextStore.options().forEach { (code, label) ->
                                FilterChip(selected = code in contextEntries[contextDay.toString()].orEmpty(),
                                    onClick = {
                                        if (DeficitContextStore.toggle(context, contextDay, code)) contextRevision++
                                    }, label = { Text(label) })
                            }
                            contextEntries.toSortedMap().filterKeys { date ->
                                runCatching { inCurrentStage(date) && LocalDate.parse(date) in startDate..today }.getOrDefault(false)
                            }.forEach { (day, codes) ->
                                Text(day + ": " + codes.mapNotNull { DeficitContextStore.options()[it] }.joinToString(", "),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Odczyty i oznaczenia nie dowodzą przyczynowości; nie zmieniają automatycznie celu kalorii.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item { MangoCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Bilans wagi • ${r.periodDays} zakończonych dni", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Icon(Icons.Outlined.MonitorWeight, contentDescription = null, tint = LeafGreen, modifier = Modifier.size(18.dp)); Text("Zmiana wagi", style = MaterialTheme.typography.labelMedium) }
                            Text(if (r.points.size >= 2) String.format(java.util.Locale.getDefault(), "%+.1f kg", r.points.last().kg - r.points.first().kg) else "—",
                                style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Icon(Icons.Outlined.ShowChart, contentDescription = null, tint = LeafGreen, modifier = Modifier.size(18.dp)); Text("Trend tygodniowy", style = MaterialTheme.typography.labelMedium) }
                            Text(r.trendKgWeek?.let { String.format(java.util.Locale.getDefault(), "%+.2f kg", it) } ?: "—",
                                style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                Text(r.summary, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Icon(Icons.Outlined.Timeline, contentDescription = null, tint = LeafGreen); Text("Wykres wagi", style = MaterialTheme.typography.titleSmall) }
                WeightTrendChart(r.points)
                Text("Zmiana obwodu talii: ${r.waistChange?.let { String.format(java.util.Locale.getDefault(), "%+.2f cm", it) } ?: "brak dwóch wiarygodnych pomiarów"} • Ważenia: ${r.points.size}", style = MaterialTheme.typography.bodySmall)

            } } }
        item {
            var planExpanded by rememberSaveable { mutableStateOf(false) }
            val reducedMangoMotion = LocalReducedMangoMotion.current
            MangoCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).then(if (reducedMangoMotion) Modifier else Modifier.animateContentSize(animationSpec = tween(220)))) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MangoSectionArt(sectionArtwork("effects_reduction"),
                            sectionArtworkAccent("effects_reduction"), size = 44.dp)
                        Text("Etapy redukcji", style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { planExpanded = !planExpanded }) {
                            Text(if (planExpanded) "Zwiń −" else "Szczegóły +")
                        }
                    }
                    if (planExpanded) {
                        ReductionPlanCard(settings.reductionPlan, today, busy, profile?.targetCalories, onProfile) { plan ->
                            busy = true
                            viewModel.saveEffectsSettings(settings.copy(reductionPlan = plan), ::completed)
                        }
                    }
                }
            }
        }
            item { CollapsibleMangoCard("Jakość danych", "effects_quality") {
                Text("Zakończone dni w okresie: ${r.periodDays}. Dni z jedzeniem: ${r.loggedDays}. Z aktualnym zatwierdzeniem: ${r.confirmedDays}. Pełny zapis potwierdzony przez Ciebie: ${r.completeDays}.")
                Text("Szacunkowe wartości składników: ${r.partialDays} dni. Pomiary wagi: ${r.points.size}. Dzisiejszy dzień jedzenia nie jest analizowany.")
                Text("Brak wpisu to brak danych. Każdy zatwierdzony dzień oznacza pełny zapis i wchodzi do średnich. Szacunki składników oznaczamy osobno; automatyczna korekta kalorii wymaga precyzyjnych danych.")
            } }
            item { CollapsibleMangoCard("Cykl menstruacyjny", "effects_cycle") {
                var cycleDate by rememberSaveable { mutableStateOf(today.toString()) }
                val parsed = runCatching { LocalDate.parse(cycleDate) }.getOrNull()
                OutlinedTextField(cycleDate, { cycleDate = it.take(10) }, label = { Text("Pierwszy dzień miesiączki (RRRR-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                Button(enabled = !busy && parsed != null && parsed <= today && cycleDate !in settings.cycleStarts && settings.cycleStarts.size < 120, onClick = {
                    busy = true; viewModel.saveEffectsSettings(settings.copy(cycleStarts = (settings.cycleStarts + cycleDate).sorted()), ::completed)
                }) { Text("Dodaj początek cyklu") }
                settings.cycleStarts.sortedDescending().forEach { start -> Row(verticalAlignment = Alignment.CenterVertically) { Text(start, Modifier.weight(1f)); TextButton(enabled = !busy, onClick = { busy = true; viewModel.saveEffectsSettings(settings.copy(cycleStarts = settings.cycleStarts - start), ::completed) }) { Text("Usuń") } } }
                Text(r.cycleComparison)
                Text("Porównanie dni cyklu jest orientacyjne; nie potwierdza owulacji ani faz hormonalnych.", style = MaterialTheme.typography.bodySmall)
            } }
            if (!dietPaused) item { CollapsibleMangoCard("Inteligentne TDEE i cel", "effects_energy") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Inteligentne TDEE • ostatnie 14 zakończonych dni", style = MaterialTheme.typography.titleMedium)
                Text(r.calibratedTdee?.let { "Wstępny szacunek: ${it.toInt()} kcal/dzień" } ?: "Za mało wiarygodnych danych do kalibracji.")
                Text("Precyzyjne zatwierdzone dni: ${r.calibrationDays}/14. Potrzeba min. 12 dni i 7 pomiarów wagi rozłożonych na min. 10 dni. Woda i cykl mogą zniekształcać wynik. Nie dodawaj ponownie kalorii treningowych; cel nie zmienia się automatycznie.", style = MaterialTheme.typography.bodySmall)
                Text("Kontrola 28 dni: " + (r.tdee28?.toInt()?.let { "$it kcal/dzień" } ?: "brak danych"))
                Text("Kontrola 90 dni: " + (r.tdee90?.toInt()?.let { "$it kcal/dzień" } ?: "brak danych"))
                Text("Utrzymanie z profilu: ${r.maintenance?.toInt()?.let { "$it kcal/dzień" } ?: "uzupełnij Profil"}.")
                Text("Cel jedzenia: ${profile?.targetCalories ?: "brak danych"} kcal. Średnia ze wszystkich zatwierdzonych dni (także zaakceptowanych szacunków): ${r.meanCalories?.toInt() ?: "brak danych"} kcal; białko: ${r.meanProtein?.toInt() ?: "brak danych"} g.")
                Text(EnergyCalculatorSupport.base(profile, energySettings)?.explanation ?: "Uzupełnij poprawny Profil; indywidualne cele ustaw ręcznie.", style = MaterialTheme.typography.bodySmall)
                r.referenceIntake?.let { Text("Przy stabilnym trendzie średnia spożycia wyniosła ${it.toInt()} kcal. To punkt odniesienia z zapisów, nie pomiar Twojego metabolizmu.") }
                Text(r.reasons)
                r.proposedDelta?.let { delta ->
                    val target = profile?.targetCalories ?: 0
                    Button(enabled = !busy, onClick = { adjustment = target to delta }, modifier = Modifier.testTag("effects_review_adjustment")) { Text("Rozważ: $target → ${target + delta} kcal") }
                }
                }
            } }
            item { CollapsibleMangoCard("Podsumowanie wybranego okresu", "effects_week") { Text(r.weeklyText) } }
            item { CollapsibleMangoCard("Aktywność i regeneracja", "effects_wellbeing") {
                Text(r.strengthText)
                Text("Pokazujemy zapisane wyniki; porównaj także powtórzenia i technikę ćwiczenia.", style = MaterialTheme.typography.bodySmall)
                Text(r.wellbeingText)
                Text("Zapis na dziś ($date)")
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Głód $hunger/5", Modifier.weight(1f)); TextButton(onClick = { hunger = (hunger - 1).coerceAtLeast(1) }) { Text("−") }; TextButton(onClick = { hunger = (hunger + 1).coerceAtMost(5) }) { Text("+") } }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Energia $energy/5", Modifier.weight(1f)); TextButton(onClick = { energy = (energy - 1).coerceAtLeast(1) }) { Text("−") }; TextButton(onClick = { energy = (energy + 1).coerceAtMost(5) }) { Text("+") } }
                OutlinedTextField(sleep, { sleep = it.take(6) }, label = { Text("Sen w godzinach (opcjonalnie)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                health?.sleepDurationMinutes?.takeIf { it > 0 }?.let { minutes -> TextButton(onClick = { sleep = (minutes / 60.0).toString().take(5) }) { Text("Użyj ostatniego odczytu snu (${minutes / 60} h ${minutes % 60} min)") } }
                val sleepValue = sleep.replace(',', '.').toDoubleOrNull()
                Button(enabled = !busy && (sleep.isBlank() || sleepValue != null && sleepValue.isFinite() && sleepValue in 0.0..24.0), onClick = {
                    busy = true
                    viewModel.saveEffectsSettings(settings.copy(wellbeing = (settings.wellbeing.filterNot { it.date == date } + WellbeingDay(date, hunger, energy, sleepValue)).sortedByDescending { it.date }.take(730)), ::completed)
                }) { Text("Zapisz samopoczucie ✓") }
            } }
        }
        item { CollapsibleMangoCard("Przedział wagi na utrzymanie", "effects_band") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(low, { low = it.take(6) }, label = { Text("Od kg") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(high, { high = it.take(6) }, label = { Text("Do kg") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
            val l = low.replace(',', '.').toDoubleOrNull(); val h = high.replace(',', '.').toDoubleOrNull()
            Button(enabled = !busy && l != null && h != null && l.isFinite() && h.isFinite() && l in 30.0..400.0 && h > l && h <= 400, onClick = {
                busy = true; viewModel.saveEffectsSettings(settings.copy(low = l, high = h), ::completed)
            }) { Text("Zapisz przedział") }
        } }

    }
    adjustment?.takeIf { !dietPaused }?.let { (target, delta) -> AlertDialog(onDismissRequest = { if (!busy) adjustment = null }, title = { Text("Zatwierdzić korektę?") },
        text = { Text("Cel: $target → ${target + delta} kcal. Białko i tłuszcze zachowujemy; węglowodany dopasujemy do nowego celu. Kolejna propozycja pojawi się najwcześniej po 21 dniach nowych obserwacji.") },
        confirmButton = { TextButton(enabled = !busy, onClick = { busy = true; viewModel.applyEffectsAdjustment(target, delta, range) { completed(it); if (it == null) adjustment = null } }) { Text("Zatwierdź") } },
        dismissButton = { TextButton(enabled = !busy, onClick = { adjustment = null }) { Text("Odrzuć") } }) }
}

@Composable
private fun ProgressMetric(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}
@Composable
private fun ProgressShortcut(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit, modifier: Modifier, tag: String) {
    OutlinedCard(onClick = action, modifier = modifier.testTag(tag)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
