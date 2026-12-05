package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.viewmodel.WorkoutEntry
import kotlinx.coroutines.delay

/** The dots mirror saved entry state; clicking an exercise never writes a set. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutSetPlaylist(
    workoutId: String,
    entries: List<WorkoutEntry>,
    selected: String?,
    lastCommittedIndex: Int,
    onCommitShown: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val groups = remember(entries) { entries.withIndex().groupBy { it.value.exercise }.entries.toList() }
    if (groups.isEmpty()) return
    val selectedIndex = groups.indexOfFirst { it.key == selected }.coerceAtLeast(0)
    val listState = key(workoutId) { rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex) }
    val reducedMotion = LocalReducedMangoMotion.current
    val committed = entries.getOrNull(lastCommittedIndex)?.takeIf { it.done }
    val committedGroup = groups.indexOfFirst { it.key == committed?.exercise }
    val latestCallback by rememberUpdatedState(onCommitShown)
    LaunchedEffect(workoutId, selectedIndex, committedGroup, lastCommittedIndex, reducedMotion) {
        if (committedGroup >= 0) {
            val onScreen = listState.layoutInfo.visibleItemsInfo.any { it.index == committedGroup }
            if (!onScreen) listState.scrollToItem(committedGroup)
            if (!reducedMotion) delay(280)
            latestCallback()
        }
        if (selected != null) {
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
            if (!visible) listState.scrollToItem(selectedIndex)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("Kolejka ćwiczeń", style = MaterialTheme.typography.titleSmall)
        LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("workout_set_playlist")) {
            items(groups, key = { it.key }) { (exercise, sets) ->
                val active = exercise == selected
                val total = sets.size
                val done = sets.count { it.value.done }
                OutlinedCard(onClick = { onSelect(exercise) }, enabled = active || done < total,
                    colors = CardDefaults.outlinedCardColors(containerColor = if (active)
                        MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
                    modifier = Modifier.width(152.dp)) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            SportBadge(playlistGlyph(exercise), selected = active, diameter = 19.dp)
                            Text(exercise, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier
                                .semantics { contentDescription = "Serie zapisane: $done z $total" }) {
                            sets.forEach { (index, entry) ->
                                key(index) {
                                    val pulse = entry.done && index == lastCommittedIndex
                                    val scale = remember(index) { Animatable(1f) }
                                    LaunchedEffect(pulse, reducedMotion) {
                                        scale.snapTo(1f)
                                        if (pulse && !reducedMotion) {
                                            scale.animateTo(1.36f, tween(100))
                                            scale.animateTo(1f, tween(140))
                                        }
                                    }
                                    val ink = MaterialTheme.colorScheme.primary
                                    Box(Modifier.size(9.dp).scale(if (reducedMotion) 1f else scale.value)
                                        .testTag("workout_dot_${index}_${if (entry.done) "saved" else "open"}")
                                        .then(if (entry.done) Modifier.background(ink, CircleShape)
                                            else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)))
                                }
                            }
                        }
                        Text("$done / $total serii", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}


private fun playlistGlyph(name: String): SportGlyph =
    when (StrengthExerciseLibrary.exercises.firstOrNull { it.name.equals(name, ignoreCase = true) }?.group) {
        "Nogi", "Pośladki", "Łydki" -> SportGlyph.LEGS
        "Plecy", "Biceps" -> SportGlyph.PULL
        "Klatka", "Barki", "Triceps" -> SportGlyph.PUSH
        "Core" -> SportGlyph.CORE
        else -> SportGlyph.STRENGTH
    }
