package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Deliberately static: a planned break is not a failed or unfinished workout. */
@Composable
internal fun SportRestDayArt() {
    Row(Modifier.fillMaxWidth().testTag("sport_rest_day_art"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FitMangoAssetIcon(com.example.R.drawable.fit_mango_3d_recovery,
            modifier = Modifier.size(64.dp).testTag("mango_rest_day_art"))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Dziś regeneracja", style = MaterialTheme.typography.titleLarge)
            Text("Zaplanowany odpoczynek jest częścią planu.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
