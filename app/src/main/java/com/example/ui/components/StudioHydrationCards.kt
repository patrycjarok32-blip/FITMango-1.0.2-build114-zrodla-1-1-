package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.viewmodel.BeverageBalanceSupport
import com.example.viewmodel.DietaViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
fun StudioHydrationCards(viewModel: DietaViewModel, details: @Composable () -> Unit) {
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val logs by viewModel.beverageLogs.collectAsStateWithLifecycle()
    val balance = remember(logs) { BeverageBalanceSupport.current(logs) }
    val water = balance.waterMl
    val intake = balance.totalMl
    val taken by viewModel.creatineTakenToday.collectAsStateWithLifecycle()
    val goal = days.find { it.date == date }?.waterGoal ?: 2500
    var expanded by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var recent by remember(date) { mutableStateOf<Int?>(null) }
    LaunchedEffect(viewModel, date) {
        viewModel.beverageSaved.collectLatest { saved ->
            if (saved.date == date) {
                error = null
                recent = saved.amountMl
                delay(2000)
                recent = null
            }
        }
    }
    Column(Modifier.mangoExpand(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MangoCard(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MangoSectionArt(com.example.R.drawable.fit_icon_water, WaterAccent, size = 30.dp)
                        Text("Nawodnienie", color = WaterAccent, style = MaterialTheme.typography.titleSmall)
                    }
                    Text("$intake / $goal ml łącznie", style = MaterialTheme.typography.bodyMedium)
                    val fill = mangoFloat((water / goal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier.size(width = 34.dp, height = 48.dp)
                                .clip(RoundedCornerShape(bottomStart = 9.dp, bottomEnd = 9.dp, topStart = 3.dp, topEnd = 3.dp))
                                .background(WaterAccent.copy(alpha = 0.12f))
                                .testTag("hydration_animated_glass")
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                val waterHeight = size.height * fill
                                drawRect(
                                    color = WaterAccent.copy(alpha = 0.72f),
                                    topLeft = Offset(0f, size.height - waterHeight),
                                    size = androidx.compose.ui.geometry.Size(size.width, waterHeight)
                                )
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            BeverageBalanceMeter(balance, goal)
                            Text("${(intake / goal.coerceAtLeast(1).toDouble() * 100).toInt()}% celu",
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    BeverageBreakdown(balance)
                    Row {
                        TextButton(onClick = { viewModel.addSpecificBeverage("Woda", 250) { error = it } },
                            modifier = Modifier.weight(1f).testTag("compact_water_add"), contentPadding = PaddingValues(0.dp)) { Text("+250", color = WaterAccent) }
                        TextButton(onClick = { viewModel.addSpecificBeverage("Woda", 500) { error = it } },
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("+500", color = WaterAccent) }
                    }
                }
            }
            MangoCard(Modifier.weight(1f), isSelected = taken) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MangoSectionArt(com.example.R.drawable.fit_icon_creatine, MangoYellow, size = 30.dp)
                        Text("Kreatyna", color = MangoYellow, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(if (taken) "Dzisiaj: 5 / 5 g ✓" else "Dzisiaj: 0 / 5 g", style = MaterialTheme.typography.bodyMedium)
                    Text(if (taken) "Zapisano dzisiaj" else "Twój dzienny wpis", style = MaterialTheme.typography.bodySmall, color = GoldAccent)
                    TextButton(onClick = { viewModel.markCreatineTaken { error = it } }, enabled = !taken,
                        modifier = Modifier.testTag("studio_creatine_quick"), contentPadding = PaddingValues(0.dp)) {
                        Text(if (taken) "Zapisano ✓" else "Oznacz jako przyjęte")
                    }
                }
            }
        }
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().testTag("compact_start_water")) {
            Text(if (expanded) "Zwiń napoje i historię −" else "Dodaj napój / historia +")
        }
        recent?.let { ml ->
            Text("Dodano $ml ml", modifier = Modifier.testTag("hydration_saved_feedback")
                .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (expanded) details()
    }
}
