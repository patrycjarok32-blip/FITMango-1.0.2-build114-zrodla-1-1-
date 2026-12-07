package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.WaterAccent
import com.example.viewmodel.BeverageBalance

internal val OtherBeverageColor = Color(0xFF9F65BF)

@Composable
internal fun BeverageBreakdown(
    balance: BeverageBalance,
    modifier: Modifier = Modifier,
    waterGoalMl: Int? = null,
    waterVesselTag: String = "hydration_water_glass",
) {
    val targetFill = waterGoalMl?.let { (balance.waterMl / it.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) }
        ?: if (balance.waterMl > 0) 0.62f else 0f
    val fill = if (waterGoalMl != null) mangoFloat(targetFill) else targetFill
    Column(modifier.fillMaxWidth().testTag("beverage_breakdown"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(
            Modifier.fillMaxWidth().background(
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.06f),
                RoundedCornerShape(12.dp),
            ).padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Row(Modifier.fillMaxWidth()) {
                BeverageVessel(mug = false, fill = fill, tag = waterVesselTag, modifier = Modifier.weight(1f))
                BeverageVessel(mug = true, fill = 0f, tag = "hydration_other_mug", modifier = Modifier.weight(1f))
            }
            Box(
                Modifier.fillMaxWidth().height(2.dp).background(
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f),
                    RoundedCornerShape(2.dp),
                )
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Woda: ${balance.waterMl} ml",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Inne napoje: ${balance.otherMl} ml",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (balance.unknownMl > 0) {
            BeverageLabel("Bez kategorii: ${balance.unknownMl} ml", MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BeverageVessel(mug: Boolean, fill: Float, tag: String, modifier: Modifier = Modifier) {
    // The label carries the meaning for assistive tech. Glass and handle are decorative.
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Canvas(
            Modifier.size(width = 38.dp, height = 32.dp)
                .testTag(tag)
        ) {
            val w = size.width
            val h = size.height
            fun p(x: Float, y: Float) = Offset(x * w, y * h)
            drawOval(Color.Black.copy(alpha = 0.09f), p(0.13f, 0.90f), Size(w * 0.74f, h * 0.10f))
            if (mug) {
                drawOval(
                    Color(0xFF9D68B9), p(0.61f, 0.40f), Size(w * 0.27f, h * 0.29f),
                    style = Stroke(width = w * 0.09f),
                )
                val cup = Path().apply {
                    moveTo(w * 0.18f, h * 0.30f)
                    lineTo(w * 0.70f, h * 0.30f)
                    lineTo(w * 0.66f, h * 0.77f)
                    quadraticBezierTo(w * 0.65f, h * 0.93f, w * 0.45f, h * 0.93f)
                    quadraticBezierTo(w * 0.23f, h * 0.93f, w * 0.22f, h * 0.77f)
                    close()
                }
                drawPath(cup, Brush.horizontalGradient(listOf(Color(0xFFDAB8EA), OtherBeverageColor, Color(0xFF795092))))
                drawOval(Color(0xFFE4CDEF), p(0.18f, 0.23f), Size(w * 0.52f, h * 0.16f))
                drawOval(Color(0xFF87609E), p(0.23f, 0.26f), Size(w * 0.42f, h * 0.09f))
            } else {
                val glass = Path().apply {
                    moveTo(w * 0.23f, h * 0.18f)
                    lineTo(w * 0.77f, h * 0.18f)
                    lineTo(w * 0.68f, h * 0.84f)
                    quadraticBezierTo(w * 0.67f, h * 0.95f, w * 0.50f, h * 0.95f)
                    quadraticBezierTo(w * 0.33f, h * 0.95f, w * 0.32f, h * 0.84f)
                    close()
                }
                drawPath(glass, Brush.horizontalGradient(listOf(Color(0xFFC4E6F5), Color(0xFFDDF2FA), Color(0xFF8ABED9))))
                clipPath(glass) {
                    val start = 0.91f - (0.65f * fill)
                    if (fill > 0f) drawRect(
                        Brush.horizontalGradient(listOf(Color(0xFF90CEE8), WaterAccent, Color(0xFF579DBE))),
                        topLeft = p(0f, start),
                        size = Size(w, h * (0.94f - start)),
                    )
                }
                drawOval(Color(0xFF84B6D2), p(0.23f, 0.13f), Size(w * 0.54f, h * 0.13f), style = Stroke(width = w * 0.022f))
                drawLine(Color.White.copy(alpha = 0.65f), p(0.32f, 0.29f), p(0.38f, 0.78f), strokeWidth = w * 0.035f)
            }
        }
    }
}

@Composable
internal fun BeverageLabel(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.size(8.dp)) { drawCircle(color) }
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun BeverageBalanceMeter(balance: BeverageBalance, goal: Int, modifier: Modifier = Modifier) {
    val denominator = maxOf(goal, balance.totalMl, 1).toFloat()
    // Animate cumulative boundaries so categories cannot overlap when the source proportions change.
    val water = mangoFloat(balance.waterMl / denominator)
    val known = mangoFloat((balance.waterMl + balance.otherMl) / denominator)
    val total = mangoFloat(balance.totalMl / denominator)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val unknown = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.fillMaxWidth().height(7.dp)) {
        drawRect(track)
        val end = total.coerceIn(0f, 1f)
        val first = water.coerceIn(0f, end)
        val second = known.coerceIn(first, end)
        fun segment(left: Float, right: Float, color: Color) {
            if (right > left) drawRect(color, Offset(left * size.width, 0f), Size((right - left) * size.width, size.height))
        }
        segment(0f, first, WaterAccent)
        segment(first, second, OtherBeverageColor)
        segment(second, end, unknown)
    }
}
