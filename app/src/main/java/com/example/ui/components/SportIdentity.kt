package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.viewmodel.TodaySessionKind

internal enum class SportGlyph { TODAY, PLAN, STRENGTH, PROGRESS, RUN, BIKE, MOBILITY, CARDIO, WALK, TREADMILL, OTHER, REST, LEGS, PULL, PUSH, CORE }

internal fun sportGlyph(kind: TodaySessionKind) = when (kind) {
    TodaySessionKind.STRENGTH -> SportGlyph.STRENGTH
    TodaySessionKind.RUN -> SportGlyph.RUN
    TodaySessionKind.BIKE -> SportGlyph.BIKE
    TodaySessionKind.MOBILITY -> SportGlyph.MOBILITY
    TodaySessionKind.CARDIO -> SportGlyph.CARDIO
    TodaySessionKind.WALK -> SportGlyph.WALK
    TodaySessionKind.TREADMILL -> SportGlyph.TREADMILL
    TodaySessionKind.OTHER -> SportGlyph.OTHER
}

/** Original two-tone line icons, with the label already present next to every badge. */
@Composable
internal fun SportBadge(glyph: SportGlyph, selected: Boolean = false, diameter: Dp = 36.dp,
    modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val training = glyph == SportGlyph.STRENGTH || glyph == SportGlyph.RUN || glyph == SportGlyph.CARDIO
    val background = when {
        selected -> scheme.primaryContainer
        training -> scheme.tertiaryContainer
        else -> scheme.secondaryContainer
    }
    val ink = when {
        selected -> scheme.onPrimaryContainer
        training -> scheme.onTertiaryContainer
        else -> scheme.onSecondaryContainer
    }
    val badgeScale by animateFloatAsState(targetValue = if (selected) 1.08f else 1f,
        animationSpec = tween(if (LocalReducedMangoMotion.current) 0 else 160), label = "sport badge")
    Surface(shape = RoundedCornerShape(9.dp), color = background, modifier = modifier.size(diameter)) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(diameter * .68f).scale(badgeScale)) {
                withTransform({ scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) }) {
                    val stroke = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    fun line(vararg points: Float) {
                        val path = Path().apply {
                            moveTo(points[0], points[1])
                            for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
                        }
                        drawPath(path, ink, style = stroke)
                    }
                    fun ring(x: Float, y: Float, radius: Float) {
                        drawCircle(ink, radius, Offset(x, y), style = stroke)
                    }
                    fun dot(x: Float, y: Float) {
                        drawCircle(ink, 1.05f, Offset(x, y))
                    }
                    when (glyph) {
                        SportGlyph.TODAY -> {
                            ring(12f, 12f, 5f)
                            line(12f, 2.5f, 12f, 4.5f); line(12f, 19.5f, 12f, 21.5f)
                            line(2.5f, 12f, 4.5f, 12f); line(19.5f, 12f, 21.5f, 12f)
                            line(5.15f, 5.15f, 6.6f, 6.6f); line(17.4f, 17.4f, 18.85f, 18.85f)
                            line(5.15f, 18.85f, 6.6f, 17.4f); line(17.4f, 6.6f, 18.85f, 5.15f)
                        }
                        SportGlyph.PLAN -> {
                            line(4f, 6f, 20f, 6f, 20f, 20f, 4f, 20f, 4f, 6f)
                            line(8f, 3.5f, 8f, 8f); line(16f, 3.5f, 16f, 8f)
                            line(4.5f, 10.5f, 19.5f, 10.5f)
                            dot(8f, 15f); dot(12f, 15f); dot(16f, 15f)
                        }
                        SportGlyph.STRENGTH -> {
                            line(3f, 12f, 21f, 12f); line(5f, 8f, 5f, 16f); line(8f, 5.5f, 8f, 18.5f)
                            line(16f, 5.5f, 16f, 18.5f); line(19f, 8f, 19f, 16f)
                        }
                        SportGlyph.PROGRESS -> {
                            line(3.5f, 5f, 3.5f, 20f, 21f, 20f)
                            line(6.5f, 16f, 11f, 11.5f, 14.5f, 14f, 20f, 6f)
                            line(15.5f, 6f, 20f, 6f, 20f, 10.5f)
                        }
                        SportGlyph.RUN -> {
                            ring(15.5f, 4f, 1.6f)
                            line(6f, 9f, 10f, 7.5f, 13.5f, 8f, 17f, 11f, 20.5f, 10f)
                            line(13.5f, 8f, 10.5f, 13f, 15f, 15.5f, 14f, 21f)
                            line(10.5f, 13f, 7f, 17f, 3f, 17f)
                        }
                        SportGlyph.BIKE -> {
                            ring(5.5f, 16.5f, 3.7f); ring(18.5f, 16.5f, 3.7f)
                            line(5.5f, 16.5f, 9f, 11f, 14.5f, 11f, 12f, 16.5f, 5.5f, 16.5f)
                            line(18.5f, 16.5f, 15.8f, 7f, 18.5f, 7f); line(7.5f, 9f, 10.5f, 9f)
                        }
                        SportGlyph.MOBILITY -> {
                            ring(12f, 5f, 1.8f)
                            line(4.5f, 10f, 12f, 9.5f, 19.5f, 10f)
                            line(12f, 9.5f, 12f, 14.5f, 7f, 16f, 5f, 20f)
                            line(12f, 14.5f, 17f, 16f, 19f, 20f)
                        }
                        SportGlyph.CARDIO -> {
                            line(2.5f, 13f, 7f, 13f, 10f, 6f, 13f, 18f, 16f, 11f, 18f, 13f, 21.5f, 13f)
                        }
                        SportGlyph.LEGS -> {
                            ring(13f, 4f, 1.5f)
                            line(13f, 7f, 10f, 12f, 16f, 14f, 14.5f, 20f, 18.5f, 20f)
                            line(10f, 12f, 7f, 15f, 6f, 20f, 9f, 20f)
                            line(12f, 8f, 17f, 10f, 20f, 9f)
                        }
                        SportGlyph.PULL -> {
                            line(4f, 4.5f, 20f, 4.5f)
                            ring(12f, 10f, 1.6f)
                            line(6f, 6f, 7.5f, 12.5f, 12f, 14f, 16.5f, 12.5f, 18f, 6f)
                            line(12f, 14f, 12f, 17.5f, 9.5f, 21f)
                            line(12f, 17.5f, 14.5f, 21f)
                        }
                        SportGlyph.PUSH -> {
                            ring(7f, 15f, 1.5f)
                            line(9.5f, 16.5f, 15f, 14.5f, 20f, 13f)
                            line(12f, 15.5f, 10f, 20f, 6f, 20f)
                            line(13.5f, 14.8f, 15f, 10f, 15f, 5f)
                            line(11.5f, 5f, 18.5f, 5f); line(13f, 3.5f, 13f, 6.5f); line(17f, 3.5f, 17f, 6.5f)
                        }
                        SportGlyph.CORE -> {
                            ring(12f, 12f, 8f); ring(12f, 12f, 4f)
                            dot(12f, 12f)
                        }
                        SportGlyph.TREADMILL -> {
                            line(3f, 18f, 18f, 18f, 21f, 9f, 17.5f, 9f)
                            line(4f, 14f, 16f, 14f, 18.5f, 5f, 22f, 5f)
                            dot(5f, 20.5f); dot(17f, 20.5f)
                        }
                        SportGlyph.OTHER -> {
                            ring(12f, 12f, 8f)
                            line(7.5f, 12f, 10f, 12f, 11.5f, 9f, 13f, 15f, 14.5f, 12f, 16.5f, 12f)
                        }
                        SportGlyph.REST -> {
                            line(5f, 16f, 8f, 9f, 18.5f, 5f, 16f, 15f, 9f, 18.5f, 5f, 16f)
                            line(5f, 20f, 14.5f, 10f)
                        }
                        SportGlyph.WALK -> {
                            ring(13.5f, 4.5f, 1.7f)
                            line(7f, 13f, 10.5f, 9.5f, 13.5f, 9f, 16f, 13f, 19f, 13f)
                            line(13.5f, 9f, 12f, 15f, 8f, 21f)
                            line(12f, 15f, 15.5f, 16.5f, 17f, 21f)
                        }
                    }
                }
            }
        }
    }
}
