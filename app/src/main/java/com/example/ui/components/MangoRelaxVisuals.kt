package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.sleep.MangoRelaxScene
import com.example.sleep.MangoSleepSupport
import kotlin.math.sin

/** Original static vector scenes drawn at the tile's size; no image requests or animation loops. */
@Composable
internal fun RelaxSceneTile(scene: MangoRelaxScene, selected: Boolean, enabled: Boolean,
    actionLabel: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.clip(shape).background(
        if (selected) Color(0xFF3D4865) else Color(0xFF222E46))
        .clickable(enabled = enabled, onClickLabel = actionLabel, role = Role.Button, onClick = onClick)
        .testTag("mango_relax_scene_" + scene.name)) {
        Canvas(Modifier.fillMaxWidth().height(65.dp)) {
            val w = size.width
            val h = size.height
            fun at(x: Float, y: Float) = Offset(w * x, h * y)
            val tones = when (scene) {
                MangoRelaxScene.RAIN -> listOf(Color(0xFF283C63), Color(0xFF527EAA))
                MangoRelaxScene.OCEAN -> listOf(Color(0xFF26375D), Color(0xFF367F91))
                MangoRelaxScene.FOREST -> listOf(Color(0xFF25495A), Color(0xFF739E8A))
                MangoRelaxScene.QUIET -> listOf(Color(0xFF343564), Color(0xFF836CA2))
                MangoRelaxScene.DEEP -> listOf(Color(0xFF342C4D), Color(0xFF9B766C))
                MangoRelaxScene.WHITE -> listOf(Color(0xFF425370), Color(0xFF839BAD))
            }
            drawRect(Brush.verticalGradient(tones))
            val moon = Color(0xFFFFEDC2)
            val pale = Color(0xFFD8EEF3)
            when (scene) {
                MangoRelaxScene.RAIN -> {
                    for (i in 0..18) {
                        val x = ((i * 37) % 101) / 100f
                        val y = ((i * 19) % 71) / 100f
                        drawLine(pale.copy(alpha = .65f), at(x, y), at(x - .05f, y + .19f),
                            strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    }
                    drawLine(Color(0xFF1A2B45), at(.50f, 0f), at(.50f, 1f), 3.dp.toPx())
                    drawLine(Color(0xFF1A2B45), at(0f, .63f), at(1f, .63f), 3.dp.toPx())
                }
                MangoRelaxScene.OCEAN -> {
                    drawCircle(moon, h * .19f, at(.72f, .24f))
                    for (row in 0..2) {
                        val path = Path().apply {
                            moveTo(0f, h * (.54f + row * .17f))
                            for (i in 0..30) {
                                val x = i / 30f
                                val y = .54f + row * .17f + (sin((x * 8 + row).toDouble()) * .06f).toFloat()
                                lineTo(x * w, y * h)
                            }
                            lineTo(w, h); lineTo(0f, h); close()
                        }
                        drawPath(path, listOf(Color(0xFF527C9B), Color(0xFF3A687E), Color(0xFF244A65))[row])
                    }
                }
                MangoRelaxScene.FOREST -> {
                    drawCircle(moon.copy(alpha = .9f), h * .19f, at(.72f, .23f))
                    for (i in 0..7) {
                        val x = .04f + i * .15f
                        val tip = .14f + ((i * 23) % 40) / 100f
                        val c = if (i % 2 == 0) Color(0xFF244A48) else Color(0xFF315D53)
                        val path = Path().apply {
                            moveTo(w * x, h * tip); lineTo(w * (x + .15f), h); lineTo(w * (x - .15f), h); close()
                        }
                        drawPath(path, c)
                    }
                }
                MangoRelaxScene.QUIET -> {
                    drawCircle(moon, h * .21f, at(.70f, .32f))
                    drawCircle(tones[0], h * .20f, at(.75f, .26f))
                    for (i in 0..8) drawCircle(pale.copy(alpha = .8f), h * .018f,
                        at(((i * 13 + 7) % 91) / 100f, ((i * 29 + 5) % 71) / 100f))
                    val path = Path().apply {
                        moveTo(0f, h * .75f); quadraticBezierTo(w * .26f, h * .46f, w * .57f, h * .82f)
                        quadraticBezierTo(w * .82f, h * .62f, w, h * .76f); lineTo(w, h); lineTo(0f, h); close()
                    }
                    drawPath(path, Color(0xFF353955))
                }
                MangoRelaxScene.DEEP, MangoRelaxScene.WHITE -> {
                    for (i in 1..5) drawCircle(pale.copy(alpha = .16f + i * .08f),
                        radius = h * (.07f + i * .074f), center = at(.50f, .50f),
                        style = Stroke(width = if (scene == MangoRelaxScene.DEEP) 3.dp.toPx() else 1.dp.toPx()))
                    drawCircle(moon, h * .07f, at(.5f, .5f))
                }
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(scene.title, style = MaterialTheme.typography.labelLarge, color = Color(0xFFF1F3FA))
            Text(scene.detail, style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D7E5))
            if (selected) Text("Wybrano", style = MaterialTheme.typography.labelSmall, color = Color(0xFFBCE7D9))
        }
    }
}

/** Explicitly started visual cue, which works without audio and requires no sensor data. */
@Composable
internal fun RelaxBreathingCue(elapsed: Long, modifier: Modifier = Modifier) {
    val expansion = MangoSleepSupport.breathExpansion(elapsed)
    Column(modifier.fillMaxWidth().testTag("mango_relax_breath_visual"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(100.dp)) {
            val radius = size.minDimension / 2f
            drawCircle(Color(0xFF95D8C9).copy(alpha = .16f), radius * .98f)
            drawCircle(Color(0xFFC3B6FC).copy(alpha = .37f), radius * (.58f + expansion * .35f))
            drawCircle(Color(0xFFB6DFD7), radius * (.43f + expansion * .29f))
        }
        Text(MangoSleepSupport.breathCue(elapsed), style = MaterialTheme.typography.titleSmall)
    }
}
