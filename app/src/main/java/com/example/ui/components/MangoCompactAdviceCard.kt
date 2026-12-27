package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.MangoTodayTip
import com.example.viewmodel.MangoTipDestination

/** Replaces the former single-tip card; nothing is rendered when no action is useful. */
@Composable
internal fun MangoCompactAdviceCard(tips: List<MangoTodayTip>, onAction: (MangoTipDestination) -> Unit) {
    val visible = tips.take(3)
    if (visible.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().testTag("mango_daily_coach"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text("🥭 Mango AI • dziś", style = MaterialTheme.typography.titleSmall)
            visible.take(if (expanded) 3 else 1).forEachIndexed { index, tip ->
                key(tip.destination) {
                    if (index > 0) HorizontalDivider()
                    Text(tip.text, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag(if (index == 0) "mango_daily_tip_text" else "mango_daily_tip_text_$index"))
                    TextButton(onClick = { onAction(tip.destination) },
                        modifier = Modifier.testTag(if (index == 0) "mango_daily_tip_action" else "mango_daily_tip_action_$index"),
                        contentPadding = PaddingValues(horizontal = 4.dp)) { Text(tip.destination.action) }
                }
            }
            if (visible.size > 1) TextButton(onClick = { expanded = !expanded },
                modifier = Modifier.testTag("mango_daily_tip_expand")) {
                Text(if (expanded) "Zwiń" else "Więcej (${visible.size - 1})")
            }
        }
    }
}
