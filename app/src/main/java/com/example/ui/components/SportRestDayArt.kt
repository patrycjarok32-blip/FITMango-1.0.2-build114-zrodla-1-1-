package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Deliberately static: a planned break is not a failed or unfinished workout. */
@Composable
internal fun SportRestDayArt() {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().testTag("sport_rest_day_art"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.size(64.dp)) {
            val d = size.minDimension
            fun pt(x: Float, y: Float) = Offset(d * x, d * y)
            drawCircle(colors.primaryContainer, d * .43f, pt(.49f, .50f))
            drawCircle(colors.tertiaryContainer, d * .115f, pt(.78f, .25f))
            val leaf = Path().apply {
                moveTo(d * .24f, d * .69f)
                cubicTo(d * .26f, d * .36f, d * .49f, d * .24f, d * .75f, d * .29f)
                cubicTo(d * .71f, d * .57f, d * .55f, d * .78f, d * .24f, d * .69f)
                close()
            }
            drawPath(leaf, colors.primary)
            drawLine(colors.onPrimary, pt(.30f, .65f), pt(.62f, .41f), d * .034f, StrokeCap.Round)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Dziś regeneracja", style = MaterialTheme.typography.titleLarge)
            Text("Zaplanowany odpoczynek jest częścią planu.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
