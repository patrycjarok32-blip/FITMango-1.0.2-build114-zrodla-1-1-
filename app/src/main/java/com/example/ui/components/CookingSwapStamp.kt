package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Local acknowledgement only: created after the confirmed save, never from a loaded substitution. */
@Composable
internal fun CookingSwapStamp(onExpired: () -> Unit) {
    val reduced = LocalReducedMangoMotion.current
    val expire by rememberUpdatedState(onExpired)
    val scale = remember { Animatable(if (reduced) 1f else .84f) }
    LaunchedEffect(reduced) {
        if (reduced) scale.snapTo(1f) else {
            scale.animateTo(1.04f, tween(160))
            scale.animateTo(1f, tween(110))
        }
        delay(2_300L)
        expire()
    }
    Surface(
        color = Color(0xFFF8DFC0),
        contentColor = Color(0xFF673924),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFFC68660)),
        shadowElevation = 2.dp,
        modifier = Modifier.testTag("cooking_swap_stamp")
            .semantics { liveRegion = LiveRegionMode.Polite }
            .graphicsLayer {
                val factor = if (reduced) 1f else scale.value
                scaleX = factor
                scaleY = factor
            },
    ) {
        Text("✓ Zamieniono", Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}
