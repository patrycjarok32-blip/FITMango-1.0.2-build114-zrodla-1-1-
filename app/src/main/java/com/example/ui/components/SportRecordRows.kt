package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val recordTime = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun SportRecordHeading(record: SportSession, time: String? = null, compact: Boolean = false) {
    val glyph = sportRecordGlyph(record)
    val manual = ActivityRecoverySupport.manual(record)
    val source = when {
        manual -> "Wpis ręczny"
        glyph == SportGlyph.RUN -> "Bieg z zegarka"
        glyph == SportGlyph.TREADMILL -> "Bieżnia z zegarka"
        else -> "Z zegarka"
    }
    val clock = time ?: runCatching {
        Instant.parse(record.start).atZone(ZoneId.systemDefault()).format(recordTime)
    }.getOrNull()
    val metrics = SportRecordDisplay.metrics(record)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SportBadge(glyph, diameter = if (compact) 30.dp else 38.dp,
            modifier = Modifier.testTag("sport_record_glyph_${glyph.name}").semantics {
                contentDescription = sportRecordGlyphLabel(glyph, record)
            })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(SportSessionPresentation.label(record), style = MaterialTheme.typography.titleSmall)
            if (metrics.isNotBlank()) Text(metrics, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("sport_record_metrics_${record.id}"))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!manual) Icon(Icons.Outlined.Watch, contentDescription = null, modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (compact && clock != null) "$source · $clock" else source, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("sport_record_source_${record.id}"))
            }
            val detail = listOfNotNull(clock,
                record.source.takeIf { !manual && it.isNotBlank() }).joinToString(" · ")
            if (!compact && detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SportPlanConfirmation(recordId: String, title: String, play: Boolean, onPlayed: () -> Unit) {
    val scale = remember(recordId) { Animatable(1f) }
    val reduced = LocalReducedMangoMotion.current
    LaunchedEffect(play, reduced) {
        if (!play || reduced) {
            scale.snapTo(1f)
        } else {
            scale.snapTo(.72f)
            scale.animateTo(1.16f, tween(125))
            scale.animateTo(1f, tween(145))
        }
        if (play) onPlayed()
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.testTag("sport_watch_linked_$recordId")) {
        Icon(Icons.Outlined.CheckCircle, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp).scale(if (reduced) 1f else scale.value))
        Text("Zaliczono: $title", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun SportCalendarGlyphs(plans: List<SportPlan>, modifier: Modifier = Modifier) {
    val units = plans.filterNot { it.rest }
    val rest = units.isEmpty() && plans.any { it.rest }
    val kinds = units.map(SportTodaySupport::kind)
    val glyphs = if (rest) listOf(SportGlyph.REST) else kinds.map(::sportGlyph)
    val label = when {
        rest -> "Regeneracja"
        kinds.isEmpty() -> "Bez zaplanowanej sesji"
        else -> "Zaplanowano: " + kinds.joinToString(", ") { it.label }
    }
    val visible = glyphs.take(if (glyphs.size > 4) 3 else 4)
    Box(modifier.fillMaxWidth().height(34.dp).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        if (glyphs.isEmpty()) {
            Text("·", style = MaterialTheme.typography.labelSmall, modifier = Modifier.clearCalendarTextSemantics())
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val count = visible.size + if (visible.size < glyphs.size) 1 else 0
                repeat((count + 1) / 2) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (index in row * 2 until minOf(count, row * 2 + 2)) {
                            visible.getOrNull(index)?.let {
                                SportBadge(it, diameter = 14.dp,
                                    modifier = Modifier.testTag("sport_day_glyph_${it.name}"))
                            } ?: Text("+${glyphs.size - visible.size}", style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.clearCalendarTextSemantics())
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.clearCalendarTextSemantics() = this.clearAndSetSemantics { }
