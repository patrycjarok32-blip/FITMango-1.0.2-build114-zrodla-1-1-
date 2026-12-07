package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Owned by the dialog, so recomputation and temporary absence never replay the reveal. */
internal class FirstFoodReveal {
    private var shown = false
    fun consume(): Boolean = (!shown).also { shown = true }
}

@Composable
internal fun FirstFoodRevealModifier(reveal: FirstFoodReveal): Modifier {
    val animate = remember(reveal) { reveal.consume() }
    val reduce = LocalReducedMangoMotion.current
    val phase = remember { Animatable(if (animate && !reduce) 0f else 1f) }
    LaunchedEffect(reduce) {
        if (reduce) phase.snapTo(1f)
        else if (animate && phase.value < 1f) phase.animateTo(1f, tween(165))
    }
    if (!animate || reduce) return Modifier
    return Modifier.graphicsLayer {
        alpha = 0.76f + 0.24f * phase.value
        translationY = 5.dp.toPx() * (1f - phase.value)
    }
}

/** Trigger is only advanced after the diary confirms the exact edit was saved. */
@Composable
internal fun HistoricalTotalHighlight(calories: Int, target: Int, saveEvent: Int) {
    val reduce = LocalReducedMangoMotion.current
    val amount = remember { Animatable(0f) }
    var handled by remember { mutableIntStateOf(0) }
    LaunchedEffect(saveEvent, reduce) {
        val fresh = saveEvent > handled
        if (fresh) handled = saveEvent
        if (!fresh || reduce) amount.snapTo(0f)
        else {
            amount.snapTo(1f)
            amount.animateTo(0f, tween(700))
        }
    }
    val shape = RoundedCornerShape(8.dp)
    val tint = MaterialTheme.colorScheme.primary.copy(alpha = if (reduce) 0f else .18f * amount.value)
    Text("Zjedzone: $calories / $target kcal",
        modifier = Modifier.testTag("history_day_total").clip(shape).background(tint).padding(horizontal = 3.dp, vertical = 2.dp))
}
