package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.WaterAccent
import com.example.viewmodel.BeverageBalance

internal val OtherBeverageColor = Color(0xFF9F65BF)

@Composable
internal fun BeverageBreakdown(balance: BeverageBalance, modifier: Modifier = Modifier) {
    val unknown = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.testTag("beverage_breakdown"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BeverageLabel("Woda: ${balance.waterMl} ml", WaterAccent)
        BeverageLabel("Inne napoje: ${balance.otherMl} ml", OtherBeverageColor)
        if (balance.unknownMl > 0) BeverageLabel("Bez kategorii: ${balance.unknownMl} ml", unknown)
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
