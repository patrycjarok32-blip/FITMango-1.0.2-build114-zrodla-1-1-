package com.example.ui.screens

import com.example.ui.components.FitMangoIcon as Icon

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.MeasurementHistorySupport
import com.example.viewmodel.MeasurementHistoryRow
import com.example.data.BodyMeasurementEntity
import com.example.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasurementsScreen(
    viewModel: DietaViewModel,
    onBack: () -> Unit
) {
    val bodyMeasurements by viewModel.bodyMeasurements.collectAsStateWithLifecycle()
    val history = remember(bodyMeasurements) { MeasurementHistorySupport.newestFirst(bodyMeasurements) }

    var weightInput by remember { mutableStateOf("") }
    var waistInput by remember { mutableStateOf("") }
    var hipsInput by remember { mutableStateOf("") }
    var chestInput by remember { mutableStateOf("") }
    var armsInput by remember { mutableStateOf("") }
    var thighsInput by remember { mutableStateOf("") }

    var deletion by remember { mutableStateOf<com.example.data.BodyMeasurementEntity?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var saveErrorMessage by remember { mutableStateOf<String?>(null) }
    var pendingMeasurementCount by remember { mutableIntStateOf(-1) }
    var saveConfirmation by remember { mutableStateOf(false) }
    val motion = progressMotionEnabled()
    LaunchedEffect(bodyMeasurements.size) {
        if (pendingMeasurementCount >= 0 && bodyMeasurements.size > pendingMeasurementCount) {
            pendingMeasurementCount = -1
            saveConfirmation = true
            if (motion) kotlinx.coroutines.delay(1800)
            saveConfirmation = false
        }
    }

    fun String.parsePolishFloat(): Float? {
        return this.replace(",", ".").trim().toFloatOrNull()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    MangoIllustratedTitle(com.example.R.drawable.fit_icon_measure, size = 24.dp) {
                        Text("Pomiary & Progres", fontWeight = FontWeight.Black)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Wstecz", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(DarkBackground, WarmBrown.copy(alpha = 0.2f))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text("Szczegółowe wykresy i analiza sylwetki są dostępne w Centrum Postępów i AI. Tutaj dodajesz i przeglądasz pomiary.",
                    style = MaterialTheme.typography.bodySmall)
            }

            // Input Form Card
            item {
                MangoCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Nowy Pomiar Ciała",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 16.sp
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = weightInput,
                                onValueChange = { weightInput = it; saveErrorMessage = null },
                                label = { Text("Waga (kg)") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = JuicyOrange, unfocusedBorderColor = WarmBrown, focusedTextColor = Cream, unfocusedTextColor = Cream)
                            )
                            OutlinedTextField(
                                value = waistInput,
                                onValueChange = { waistInput = it },
                                label = { Text("Talia (cm)") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = JuicyOrange, unfocusedBorderColor = WarmBrown, focusedTextColor = Cream, unfocusedTextColor = Cream)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = hipsInput,
                                onValueChange = { hipsInput = it },
                                label = { Text("Biodra (cm)") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = JuicyOrange, unfocusedBorderColor = WarmBrown, focusedTextColor = Cream, unfocusedTextColor = Cream)
                            )
                            OutlinedTextField(
                                value = chestInput,
                                onValueChange = { chestInput = it },
                                label = { Text("Klatka (cm)") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = JuicyOrange, unfocusedBorderColor = WarmBrown, focusedTextColor = Cream, unfocusedTextColor = Cream)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = armsInput,
                                onValueChange = { armsInput = it },
                                label = { Text("Ramię (cm)") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = JuicyOrange, unfocusedBorderColor = WarmBrown, focusedTextColor = Cream, unfocusedTextColor = Cream)
                            )
                            OutlinedTextField(
                                value = thighsInput,
                                onValueChange = { thighsInput = it },
                                label = { Text("Udo (cm)") },
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = JuicyOrange, unfocusedBorderColor = WarmBrown, focusedTextColor = Cream, unfocusedTextColor = Cream)
                            )
                        }

                        AnimatedVisibility(saveConfirmation, enter = fadeIn(tween(if (motion) 250 else 0)), exit = fadeOut(tween(if (motion) 200 else 0))) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = LeafGreen)
                                Text("Pomiar zapisany", color = LeafGreen)
                            }
                        }
                        saveErrorMessage?.let { err ->
                            Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        MangoPrimaryButton(
                            text = "Zapisz Pomiar",
                            onClick = {
                                val parsedWeight = weightInput.parsePolishFloat()
                                if (parsedWeight == null) {
                                    saveErrorMessage = "Wprowadź poprawną wartość wagi (np. 61.5 lub 61,0)"
                                    return@MangoPrimaryButton
                                }
                                val parsedWaist = waistInput.parsePolishFloat() ?: 0f
                                val parsedHips = hipsInput.parsePolishFloat() ?: 0f
                                val parsedChest = chestInput.parsePolishFloat() ?: 0f
                                val parsedArms = armsInput.parsePolishFloat() ?: 0f
                                val parsedThighs = thighsInput.parsePolishFloat() ?: 0f

                                pendingMeasurementCount = bodyMeasurements.size
                                viewModel.addBodyMeasurement(
                                    weightKg = parsedWeight,
                                    waist = parsedWaist,
                                    hips = parsedHips,
                                    chest = parsedChest,
                                    arms = parsedArms,
                                    thighs = parsedThighs
                                )

                                // Clear inputs
                                weightInput = ""
                                waistInput = ""
                                hipsInput = ""
                                chestInput = ""
                                armsInput = ""
                                thighsInput = ""
                                saveErrorMessage = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // History List Card
            item {
                MangoSectionTitle(text = "Historia Pomiarów", showSparkle = true)
                if (history.isNotEmpty()) Text("Od najnowszego do najstarszego", style = MaterialTheme.typography.bodySmall)
                saveErrorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            measurementDiary(history, deleting, onDelete = { deletion = it })
        }
    }
    deletion?.let { row -> AlertDialog(onDismissRequest = { if (!deleting) deletion = null },
        title = { Text("Usunąć ten pomiar?") },
        text = { Text("${MeasurementHistorySupport.displayDate(row.date)} • ${row.weightKg} kg. Usuniemy wybrany wpis i odpowiadający zapis wagi, jeśli nie jest potrzebny innemu pomiarowi. Inne wpisy z tego dnia pozostają. Dane w Renpho i Health Connect pozostają bez zmian.") },
        confirmButton = { TextButton(enabled = !deleting, onClick = {
            deleting = true
            viewModel.deleteBodyMeasurement(row.id) { error -> deleting = false; saveErrorMessage = error; deletion = null }
        }) { Text(if (deleting) "Usuwanie…" else "Usuń pomiar") } },
        dismissButton = { TextButton(enabled = !deleting, onClick = { deletion = null }) { Text("Anuluj") } }) }

}

internal fun LazyListScope.measurementDiary(
    history: List<MeasurementHistoryRow>,
    deleting: Boolean,
    onDelete: (BodyMeasurementEntity) -> Unit,
) {
    if (history.isEmpty()) {
        item {
            Text("Brak zapisanych pomiarów.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val latest = history.first().takeIf { it.hasKnownDate }
    if (latest != null) {
        item(key = latest.measurement.id) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("measurement_latest"),
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                MeasurementDiaryEntry(latest, featured = true, deleting = deleting, onDelete = onDelete)
            }
        }
        if (history.size > 1) {
            item {
                Text("Pozostałe pomiary", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    items(if (latest == null) history else history.drop(1), key = { it.measurement.id }) { row ->
        Column {
            MeasurementDiaryEntry(row, featured = false, deleting = deleting, onDelete = onDelete)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun MeasurementDiaryEntry(
    row: MeasurementHistoryRow,
    featured: Boolean,
    deleting: Boolean,
    onDelete: (BodyMeasurementEntity) -> Unit,
) {
    val m = row.measurement
    var menuOpen by remember(m.id) { mutableStateOf(false) }
    val details = listOf(
        "Talia" to m.waistCm, "Biodra" to m.hipsCm, "Klatka" to m.chestCm,
        "Ramię" to m.armsCm, "Udo" to m.thighsCm,
    ).filter { it.second > 0 }.joinToString(" · ") { (label, cm) -> "$label: $cm cm" }
    Row(
        modifier = Modifier.fillMaxWidth().testTag("measurement_item_${m.id}")
            .padding(horizontal = if (featured) 12.dp else 4.dp, vertical = if (featured) 14.dp else 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (featured) {
            MangoSectionArt(R.drawable.fit_clay_measure, MaterialTheme.colorScheme.primary, size = 40.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (featured) {
                Text("Najnowszy pomiar", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${m.weightKg} kg",
                style = if (featured) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(row.displayDate, style = MaterialTheme.typography.bodyMedium)
            Text(if (m.source == "HEALTH_CONNECT") "Health Connect" else "Ręczny",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box {
            IconButton(
                enabled = !deleting, onClick = { menuOpen = true },
                modifier = Modifier.testTag("measurement_menu_${m.id}"),
            ) {
                androidx.compose.material3.Icon(
                    Icons.Default.MoreVert, contentDescription = "Opcje pomiaru z ${row.displayDate}",
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Usuń") },
                    enabled = !deleting,
                    modifier = Modifier.testTag("delete_measurement_${m.id}"),
                    onClick = { menuOpen = false; onDelete(m) },
                )
            }
        }
    }
}

@Composable
fun WeightTrendChart(weights: List<Float>, dates: List<String>) {
    if (weights.size < 2) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .background(MutedSurface2, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Dodaj co najmniej 2 pomiary wagi, aby zobaczyć wykres trendu.",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                fontSize = 11.sp,
                modifier = Modifier.padding(12.dp)
            )
        }
        return
    }

    val minWeight = weights.minOrNull() ?: 0f
    val maxWeight = weights.maxOrNull() ?: 100f
    val range = (maxWeight - minWeight).coerceAtLeast(1f)

    val pointGlowColor = MaterialTheme.colorScheme.primary

    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .padding(vertical = 8.dp)
    ) {
        val width = size.width
        val height = size.height
        val stepX = width / (weights.size - 1)

        val points = weights.mapIndexed { idx, w ->
            val x = idx * stepX
            val y = height - ((w - minWeight) / range * height)
            androidx.compose.ui.geometry.Offset(x, y)
        }

        // Draw grid lines
        for (i in 0..4) {
            val yGrid = height / 4 * i
            drawLine(
                color = WarmBrown.copy(alpha = 0.15f),
                start = androidx.compose.ui.geometry.Offset(0f, yGrid),
                end = androidx.compose.ui.geometry.Offset(width, yGrid),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Draw trend line
        for (i in 0 until points.size - 1) {
            drawLine(
                color = OrangeInk,
                start = points[i],
                end = points[i + 1],
                strokeWidth = 3.dp.toPx()
            )
        }

        // Draw glow and points
        points.forEach { pt ->
            drawCircle(
                color = pointGlowColor,
                radius = 5.dp.toPx(),
                center = pt
            )
            drawCircle(
                color = OrangeInk,
                radius = 2.5.dp.toPx(),
                center = pt
            )
        }
    }
}
