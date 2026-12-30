package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.viewmodel.WorkoutSession

private data class MapRegion(val group: TrainingMapGroup, val x: Float, val y: Float, val width: Float, val height: Float)

private fun paired(group: TrainingMapGroup, x: Float, y: Float, width: Float, height: Float) =
    listOf(MapRegion(group, x, y, width, height), MapRegion(group, 1f - x, y, width, height))

private val frontRegions = paired(TrainingMapGroup.SHOULDERS, .288f, .225f, .12f, .105f) +
    paired(TrainingMapGroup.CHEST, .424f, .255f, .15f, .105f) +
    paired(TrainingMapGroup.BICEPS, .238f, .343f, .084f, .13f) +
    MapRegion(TrainingMapGroup.CORE, .5f, .395f, .205f, .19f) +
    paired(TrainingMapGroup.THIGHS, .426f, .632f, .132f, .198f) +
    paired(TrainingMapGroup.CALVES, .426f, .827f, .095f, .154f)

private val backRegions = paired(TrainingMapGroup.SHOULDERS, .288f, .225f, .12f, .105f) +
    paired(TrainingMapGroup.BACK, .42f, .317f, .15f, .213f) +
    paired(TrainingMapGroup.TRICEPS, .238f, .343f, .084f, .13f) +
    paired(TrainingMapGroup.GLUTES, .43f, .513f, .138f, .107f) +
    paired(TrainingMapGroup.THIGHS, .426f, .642f, .132f, .157f) +
    paired(TrainingMapGroup.CALVES, .426f, .827f, .095f, .154f)

@Composable
internal fun WorkoutTrainingMap(session: WorkoutSession) {
    val evidence = remember(session) { TrainingMapSupport.entries(session) }
    if (evidence.isEmpty()) return
    var chosen by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    val selected = evidence.keys.firstOrNull { it.name == chosen } ?: evidence.keys.first()
    var back by rememberSaveable(session.id) {
        mutableStateOf(selected in setOf(TrainingMapGroup.BACK, TrainingMapGroup.GLUTES, TrainingMapGroup.TRICEPS))
    }
    fun choose(group: TrainingMapGroup) {
        chosen = group.name
        val visible = if (back) backRegions else frontRegions
        val other = if (back) frontRegions else backRegions
        if (visible.none { it.group == group } && other.any { it.group == group }) back = !back
    }

    MangoCard(Modifier.fillMaxWidth().testTag("saved_training_map")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mapa treningu", style = MaterialTheme.typography.titleMedium)
            Text("${session.title} · ${session.date}", style = MaterialTheme.typography.bodyMedium)
            Text("Mapa grupuje wykonane serie według kategorii ćwiczeń. Nie mierzy pracy mięśni.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !back, onClick = { back = false }, label = { Text("Przód") },
                    modifier = Modifier.testTag("training_map_front"))
                FilterChip(selected = back, onClick = { back = true }, label = { Text("Tył") },
                    modifier = Modifier.testTag("training_map_back"))
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TrainingSilhouette(back, evidence.keys, selected, ::choose)
            }
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(evidence.keys.toList(), key = { it.name }) { group ->
                    FilterChip(selected = group == selected, onClick = { choose(group) },
                        modifier = Modifier.testTag("training_map_group_" + group.name),
                        label = { Text(group.label + " · " + evidence.getValue(group).size) })
                }
            }
            Text(selected.label, style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.testTag("training_map_selected"))
            val exerciseRows = remember(evidence, selected) {
                evidence.getValue(selected).groupBy { it.exercise }
            }
            var expanded by rememberSaveable(session.id, selected.name) { mutableStateOf(false) }
            val displayed = if (expanded) exerciseRows.entries.toList() else exerciseRows.entries.take(5)
            displayed.forEach { (exercise, sets) ->
                Text(exercise, style = MaterialTheme.typography.titleSmall)
                // Show recorded set numbers and reps; don't infer load or actual activation.
                Text(sets.sortedBy { it.number }.joinToString(" · ") { "${it.number}. × ${it.reps} powt." },
                    style = MaterialTheme.typography.bodySmall)
            }
            if (exerciseRows.size > 5) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Pokaż mniej" else "Wszystkie ćwiczenia (${exerciseRows.size})")
                }
            }
        }
    }
}

@Composable
internal fun WorkoutTrainingMapHistory(workouts: List<WorkoutSession>) {
    val sessions = remember(workouts) { TrainingMapSupport.sessions(workouts) }
    if (sessions.isEmpty()) return
    var opened by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val index = sessions.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { opened = !opened },
            modifier = Modifier.fillMaxWidth().testTag("open_saved_training_maps")) {
            Text(if (opened) "Zwiń mapę treningu" else "Otwórz mapę zapisanego treningu")
        }
        if (opened) {
            if (sessions.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = index < sessions.lastIndex, onClick = { selectedId = sessions[index + 1].id }) {
                    Text("Starszy")
                }
                TextButton(enabled = index > 0, onClick = { selectedId = sessions[index - 1].id }) {
                    Text("Nowszy")
                }
            }
            WorkoutTrainingMap(sessions[index])
        }
    }
}

@Composable
internal fun TrainingSilhouette(
    back: Boolean,
    available: Set<TrainingMapGroup>,
    selected: TrainingMapGroup,
    onSelect: (TrainingMapGroup) -> Unit,
    regionColors: Map<TrainingMapGroup, androidx.compose.ui.graphics.Color> = emptyMap(),
    tag: String = "training_map_silhouette",
) {
    val regions = if (back) backRegions else frontRegions
    val currentSelect by rememberUpdatedState(onSelect)
    val colors = MaterialTheme.colorScheme
    Canvas(
        Modifier.size(width = 162.dp, height = 226.dp)
            .testTag(if (back) tag + "_back" else tag + "_front")
            .semantics { contentDescription = (if (back) "Sylwetka od tyłu" else "Sylwetka od przodu") +
                ". Wybierz również partię przyciskiem poniżej." }
            .pointerInput(regions, available) {
                detectTapGestures { pos ->
                    val x = pos.x / size.width
                    val y = pos.y / size.height
                    regions.filter { it.group in available }
                        .map { r ->
                            val dx = (r.x - x) / (r.width * .70f)
                            val dy = (r.y - y) / (r.height * .70f)
                            r to dx * dx + dy * dy
                        }.filter { it.second <= 1f }
                        .minByOrNull { it.second }?.first?.let { currentSelect(it.group) }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        fun point(x: Float, y: Float) = Offset(w * x, h * y)
        fun extent(x: Float, y: Float) = Size(w * x, h * y)
        val silhouette = if (selected == TrainingMapGroup.WHOLE_BODY && regionColors.isEmpty()) colors.primaryContainer else colors.surfaceVariant
        val shade = Brush.verticalGradient(listOf(silhouette, colors.outlineVariant), endY = h)
        drawOval(shade, topLeft = point(.408f, .025f), size = extent(.184f, .135f))
        drawRoundRect(shade, topLeft = point(.459f, .141f), size = extent(.082f, .087f), cornerRadius = CornerRadius(w * .04f))
        drawRoundRect(shade, topLeft = point(.282f, .18f), size = extent(.436f, .295f), cornerRadius = CornerRadius(w * .14f))
        drawRoundRect(shade, topLeft = point(.345f, .405f), size = extent(.31f, .166f), cornerRadius = CornerRadius(w * .11f))
        for (side in listOf(-1f, 1f)) {
            drawLine(shade, point(.5f + side * .185f, .235f), point(.5f + side * .285f, .456f),
                strokeWidth = w * .111f, cap = StrokeCap.Round)
            drawLine(shade, point(.5f + side * .075f, .535f), point(.5f + side * .075f, .914f),
                strokeWidth = w * .142f, cap = StrokeCap.Round)
        }
        for (r in regions) {
            val color = regionColors[r.group] ?: when {
                r.group == selected -> colors.primary
                r.group in available -> colors.tertiary
                else -> colors.surface.copy(alpha = .34f)
            }
            val topLeft = point(r.x - r.width / 2, r.y - r.height / 2)
            val regionSize = extent(r.width, r.height)
            drawOval(color, topLeft = topLeft, size = regionSize)
            if (regionColors.isNotEmpty() && r.group == selected) drawOval(colors.onSurface,
                topLeft = topLeft, size = regionSize, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        }
    }
}
