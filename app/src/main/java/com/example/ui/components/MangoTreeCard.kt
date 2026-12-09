package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.viewmodel.MangoTreeLevel
import com.example.viewmodel.MangoTreeStage
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun MangoTreeCard(stage: MangoTreeStage) {
    val reduced = LocalReducedMangoMotion.current
    val phase = remember { Animatable(1f) }
    var playedOnEntry by rememberSaveable { mutableStateOf(false) }
    var previousDays by remember { mutableIntStateOf(stage.recordedDays) }
    var lastReplay by remember { mutableIntStateOf(0) }
    var replay by remember { mutableIntStateOf(0) }
    val moving by remember { derivedStateOf { phase.value < 1f } }
    LaunchedEffect(stage.recordedDays, replay, reduced) {
        val animate = !playedOnEntry || stage.recordedDays > previousDays || replay != lastReplay
        playedOnEntry = true
        previousDays = stage.recordedDays
        lastReplay = replay
        if (animate && !reduced) {
            phase.snapTo(0f)
            phase.animateTo(1f, tween(940, easing = LinearEasing))
        } else phase.snapTo(1f)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("premium6_mango_tree"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            Modifier.then(
                if (reduced) Modifier else Modifier.clickable(
                    role = Role.Button, onClickLabel = "Porusz drzewkiem Mango", onClick = { replay++ },
                )
            ).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Canvas(Modifier.size(86.dp).testTag(if (moving && !reduced) "mango_tree_moving" else "mango_tree_still")) {
                // Read the value during drawing so animation does not lay out the card every frame.
                drawMangoTree(stage, if (reduced) 1f else phase.value)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Moje drzewko Mango", style = MaterialTheme.typography.titleSmall)
                Text(stage.title, style = MaterialTheme.typography.labelLarge)
                Text("Dni w dzienniku: ${stage.recordedDays}", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { stage.stageGrowth }, modifier = Modifier.fillMaxWidth())
                Text("${stage.nextTitle} · próg: ${stage.nextMilestone} dni", style = MaterialTheme.typography.bodySmall)
                if (stage.level == MangoTreeLevel.FRUITING) {
                    Text("Zbiory Mango: ${(stage.recordedDays - 30).coerceAtLeast(0) / 10 + 1}", style = MaterialTheme.typography.bodySmall)
                }
                Text("Przerwy nie cofają wzrostu.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun DrawScope.drawMangoTree(stage: MangoTreeStage, phase: Float) {
    val level = stage.level
    val growth = stage.stageGrowth
    val unit = size.minDimension / 100f
    scale(unit, unit, pivot = Offset.Zero) {
        val pulse = sin(PI * phase).toFloat().coerceAtLeast(0f)
        val sway = sin(2.0 * PI * phase).toFloat() * 4.5f * pulse
        val gardenColors = when (level) {
            MangoTreeLevel.SEED -> listOf(Color(0xFFFFF1BF), Color(0xFFEDD0A2))
            MangoTreeLevel.SPROUT -> listOf(Color(0xFFF1F7C9), Color(0xFFC2E2B6))
            MangoTreeLevel.YOUNG -> listOf(Color(0xFFF1F6D9), Color(0xFFAAD6C1))
            MangoTreeLevel.FRUITING -> listOf(Color(0xFFFFF0BA), Color(0xFFE6BA87))
        }
        drawCircle(Brush.radialGradient(gardenColors, center = Offset(50f, 46f), radius = 45f),
            radius = 45f, center = Offset(50f, 46f))
        drawOval(Color(0x28537A58), Offset(22f, 86f), Size(56f, 7f))
        drawOval(Brush.horizontalGradient(listOf(Color(0xFFD7AE77), Color(0xFFB88B5E)), 26f, 75f),
            Offset(25f, 81f), Size(50f, 8f))
        if (level == MangoTreeLevel.FRUITING) {
            drawCircle(Color(0xFFFFDC82), 9f + growth * 2f, Offset(78f + 3f * growth, 25f))
            // The mature tree gradually becomes a small garden; progress is never reset at harvest.
            val flowers = listOf(Offset(18f, 75f), Offset(84f, 75f), Offset(13f, 67f),
                Offset(87f, 66f), Offset(25f, 79f), Offset(76f, 80f))
            flowers.take(((stage.recordedDays - 30).coerceAtLeast(0) / 12).coerceAtMost(flowers.size)).forEach { spot ->
                drawLine(Color(0xFF528461), spot, spot + Offset(0f, 6f), 1.4f, StrokeCap.Round)
                drawCircle(Color(0xFFFFF1B4), 2.7f, spot)
                drawCircle(Color(0xFFC77349), 1.1f, spot)
            }
        }
        rotate(sway, pivot = Offset(50f, 83f)) {
            when (level) {
                MangoTreeLevel.SEED -> {
                    rotate(-26f, Offset(50f, 73f)) {
                        drawOval(Brush.verticalGradient(listOf(Color(0xFFDDAC65), Color(0xFF96562E)), 63f, 82f),
                            Offset(38f, 63f), Size(25f, 19f))
                        drawOval(Color(0x6EFFF1BA), Offset(42f, 66f), Size(11f + growth * 4f, 5f))
                        if (growth >= .4f) drawLine(Color(0xFF744932), Offset(49f, 67f), Offset(55f, 78f), 1.4f, StrokeCap.Round)
                    }
                }
                MangoTreeLevel.SPROUT -> {
                    val height = 13f * growth
                    drawLine(Color(0xFF4E8250), Offset(50f, 84f), Offset(50f, 57f - height), 4f, StrokeCap.Round)
                    drawLeaf(42f, 58f - height, 30f, 27f, 13f)
                    drawLeaf(58f, 50f - height, -36f, 28f, 14f)
                    if (growth >= .4f) drawLeaf(57f, 65f, -20f, 20f, 8f)
                }
                MangoTreeLevel.YOUNG, MangoTreeLevel.FRUITING -> {
                    drawLine(Color(0xFF8D5B3A), Offset(50f, 83f), Offset(50f, 46f), 8f, StrokeCap.Round)
                    drawLine(Color(0xFFCD9A66), Offset(48f, 79f), Offset(48f, 48f), 2f, StrokeCap.Round)
                    drawLine(Color(0xFFA87348), Offset(50f, 66f), Offset(37f, 48f), 4f, StrokeCap.Round)
                    drawLine(Color(0xFFA87348), Offset(51f, 62f), Offset(64f, 45f), 4f, StrokeCap.Round)
                    val canopy = if (level == MangoTreeLevel.FRUITING) 1.10f else .86f + .16f * growth
                    scale(canopy + .07f * pulse, canopy + .08f * pulse, pivot = Offset(50f, 66f)) {
                        drawCanopy(35f, 48f, 15f)
                        drawCanopy(65f, 47f, 16f)
                        drawCanopy(51f, 31f, 21f)
                        drawCanopy(51f, 47f, 16f)
                        drawLeaf(42f, 30f, -27f, 14f, 6f)
                        drawLeaf(63f, 40f, -20f, 14f, 6f)
                        if (level == MangoTreeLevel.FRUITING) {
                            val fruitSpots = listOf(Offset(28f, 52f), Offset(54f, 24f), Offset(72f, 51f),
                                Offset(42f, 39f), Offset(52f, 60f), Offset(66f, 35f), Offset(35f, 24f),
                                Offset(36f, 64f), Offset(58f, 42f))
                            fruitSpots.take(stage.fruitCount).forEachIndexed { index, spot ->
                                val tilt = if (index % 2 == 0) -22f else 18f
                                val fruitScale = .76f + .08f * pulse
                                scale(fruitScale, fruitScale, pivot = spot) { drawFruit(spot.x, spot.y, tilt) }
                            }
                        }
                    }
                }
            }
        }
        if (phase > 0f && phase < 1f && level != MangoTreeLevel.SEED) {
            listOf(Offset(23f, 31f), Offset(77f, 23f), Offset(83f, 62f)).forEachIndexed { index, spot ->
                val alpha = pulse * (0.72f - index * .08f)
                val y = spot.y - phase * 7f
                val spark = Color(0xFFDA9C4F).copy(alpha = alpha)
                drawLine(spark, Offset(spot.x - 3f, y), Offset(spot.x + 3f, y), 1.8f, StrokeCap.Round)
                drawLine(spark, Offset(spot.x, y - 3f), Offset(spot.x, y + 3f), 1.8f, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawCanopy(x: Float, y: Float, r: Float) {
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFAAD383), Color(0xFF68A46B), Color(0xFF497F5D)),
            center = Offset(x - r * .3f, y - r * .46f), radius = r * 1.5f,
        ),
        radius = r, center = Offset(x, y),
    )
}

private fun DrawScope.drawLeaf(x: Float, y: Float, tilt: Float, w: Float, h: Float) {
    rotate(tilt, pivot = Offset(x, y)) {
        val leaf = Path().apply {
            moveTo(x - w / 2, y)
            quadraticBezierTo(x, y - h, x + w / 2, y)
            quadraticBezierTo(x, y + h, x - w / 2, y)
            close()
        }
        drawPath(leaf, Brush.verticalGradient(listOf(Color(0xFFBBDC89), Color(0xFF53935D)), y - h, y + h))
    }
}

private fun DrawScope.drawFruit(x: Float, y: Float, tilt: Float) {
    rotate(tilt, pivot = Offset(x, y)) {
        val mango = Path().apply {
            moveTo(x, y - 6f)
            cubicTo(x + 7f, y - 8f, x + 9f, y + 3f, x + 2f, y + 9f)
            cubicTo(x - 7f, y + 14f, x - 8f, y + 4f, x - 5f, y - 2f)
            quadraticBezierTo(x - 4f, y - 6f, x, y - 6f)
            close()
        }
        drawPath(mango, Brush.verticalGradient(listOf(Color(0xFFFFD681), Color(0xFFF7A642), Color(0xFFD87343)), y - 8f, y + 10f))
        drawOval(Color(0xAAFFF6C0), Offset(x - 3.9f, y - 3.5f), Size(2.5f, 6f))
    }
}
