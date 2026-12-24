package com.example.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.WaterAccent
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class WeeklyMetric(val label: String, val unit: String) {
    ENERGY("Kalorie", "kcal"), PROTEIN("Białko", "g"), WATER("Napoje", "ml"), PRODUCE("Warzywa i owoce", "g")
}
private val WeeklyOrange = Color(0xFFFFA21B)
private val WeeklyGreen = Color(0xFF00C99A)

@Composable
fun WeeklySummaryCard(
    viewModel: DietaViewModel,
    onOpenDay: ((String) -> Unit)? = null,
    onOpenProgress: (() -> Unit)? = null,
    detailed: Boolean = false,
    plateauContent: (@Composable () -> Unit)? = null,
) {
    val days by viewModel.habits.days.collectAsState()
    val drinkLogs by viewModel.datedBeverageLogs.collectAsState(initial = emptyList())
    val date by viewModel.currentDate.collectAsState()
    val profile by viewModel.userProfile.collectAsState()
    val weights by viewModel.weightLogs.collectAsState()
    val coordinator = viewModel.healthConnect
    val energy by coordinator.weeklyEnergy.energy.collectAsState()
    val confirmations by coordinator.weeklyEnergy.confirmations.collectAsState()
    val loading by coordinator.weeklyEnergyLoading.collectAsState()
    val syncMessage by coordinator.weeklyEnergyMessage.collectAsState()
    val sync by coordinator.healthConnectSync.collectAsState()
    val fmt = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var metric by rememberSaveable { mutableStateOf(WeeklyMetric.ENERGY) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("FITMangoHabits", android.content.Context.MODE_PRIVATE) }
    var profileEnergy by remember(preferences) { mutableStateOf(preferences.getBoolean("weeklyUseMaintenance", true)) }
    DisposableEffect(preferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "weeklyUseMaintenance") profileEnergy = preferences.getBoolean("weeklyUseMaintenance", true)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val energyRevision by viewModel.usability.revision.collectAsState()
    val energySettings = remember(energyRevision) { runCatching { EnergyCalculatorSupport.read(context) }.getOrNull() }
    val maintenance = remember(profile, energySettings) { WeeklyEnergySupport.maintenanceCalories(profile, energySettings) }
    val today = remember(date) { LocalDate.parse(date) }
    val breaks by viewModel.dietBreaks.ranges.collectAsState(initial = emptyList())
    val dates = remember(today, offset) { WeeklyEnergySupport.completedWeek(today, offset) }
    val start = dates.first()
    val end = dates.last()
    val pausedDates = remember(breaks, start) { DietBreak.pausedDays(breaks, start, 7) }
    val drinks = remember(dates, days, drinkLogs, metric) {
        if (metric != WeeklyMetric.WATER) null else {
            val logsByDay = drinkLogs.groupBy { it.date }
            val totals = days.associate { it.date to it.drinksMl }
            dates.map { day ->
                val key = day.toString()
                totals[key]?.takeIf { it > 0 }?.let { BeverageBalanceSupport.archived(it, logsByDay[key].orEmpty()) }
            }
        }
    }
    val analysisEnergy = remember(profileEnergy, dates, maintenance, energy) {
        if (profileEnergy) dates.map { d -> DailyEnergy(d.toString(), maintenance, true, 0L) } else energy
    }
    val coverage = remember(days, analysisEnergy, confirmations, start, end, today, profileEnergy, pausedDates) {
        WeeklyEnergySupport.coverage(days, analysisEnergy, confirmations, start, end, today,
            if (profileEnergy) "profile" else "health", pausedDates)
    }
    val expenditureLabel = if (profileEnergy) "Szacowane zapotrzebowanie" else "Spalanie z Health Connect"
    val section = if (detailed) "weekly_energy_details" else "weekly_summary"
    CollapsibleMangoCard(if (detailed) "Bilans energii i trend wagi" else "Podsumowanie tygodnia", section) {
        if (!profileEnergy) LaunchedEffect(start, end, sync?.lastSyncTimeMillis) { coordinator.loadWeeklyEnergy(start, end) }
        Text("${start.format(fmt)} – ${end.format(fmt)}", style = MaterialTheme.typography.titleMedium)
        Text("7 zakończonych dni", style = MaterialTheme.typography.bodySmall)
        WeeklyBalanceOverview(coverage, profileEnergy)
        Text("Podstawa: $expenditureLabel", style = MaterialTheme.typography.bodySmall)

        val foodValues = dates.map { d -> if (d in pausedDates && metric in listOf(WeeklyMetric.ENERGY, WeeklyMetric.PROTEIN)) null else days.firstOrNull { it.date == d.toString() }?.let { day ->
            when (metric) {
                WeeklyMetric.ENERGY -> day.calories.toFloat().takeIf { day.meals.isNotEmpty() }
                WeeklyMetric.PROTEIN -> day.protein.toFloat().takeIf { day.meals.isNotEmpty() }
                WeeklyMetric.WATER -> day.drinksMl.toFloat().takeIf { day.drinksMl > 0 }
                WeeklyMetric.PRODUCE -> day.produceGrams.toFloat().takeIf { day.produce.any { it.category in listOf("fruit", "vegetable") && it.grams != null } }
            }
        } }
        val burned = if (metric == WeeklyMetric.ENERGY) dates.map { d ->
            if (d in pausedDates) null else analysisEnergy.firstOrNull { it.date == d.toString() && it.fullDayWindow }
                ?.totalKcal?.takeIf { it.isFinite() && it > 0 }?.toFloat()
        } else List(7) { null }
        val goal = when (metric) {
            WeeklyMetric.ENERGY -> profile?.targetCalories?.toFloat()
            WeeklyMetric.PROTEIN -> profile?.targetProtein?.toFloat()?.takeIf { it > 0 }
            WeeklyMetric.WATER -> days.firstOrNull { it.date == date }?.waterGoal?.toFloat()
            WeeklyMetric.PRODUCE -> days.firstOrNull { it.date == date }?.produceGoal?.toFloat()
        }
        val chartMax = (foodValues.filterNotNull() + burned.filterNotNull() + listOfNotNull(goal))
            .maxOrNull()?.coerceAtLeast(1f)?.times(1.15f) ?: 1f
        Text("${metric.label} • ${metric.unit}", style = MaterialTheme.typography.titleSmall)
        WeeklyBars(dates, foodValues, burned, metric == WeeklyMetric.ENERGY, goal, chartMax, metric.unit, selected, drinks = drinks) {
            selected = it
            onOpenDay?.invoke(it)
        }
        val guidance = if (onOpenDay != null) "Dotknij dnia, aby otworzyć Historię dni." else "Dotknij dnia, aby sprawdzić bilans."
        Text("— brak danych. $guidance", style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("weekly_report_data_guidance"))
        if (metric == WeeklyMetric.ENERGY) {
            Text("🟠 Zjedzone   🟢 $expenditureLabel", style = MaterialTheme.typography.bodySmall)
        }
        drinks?.let { points ->
            BeverageLabel("Woda", WaterAccent)
            BeverageLabel("Inne napoje", OtherBeverageColor)
            if (points.any { (it?.unknownMl ?: 0) > 0 }) {
                BeverageLabel("Bez kategorii (brak pewnego podziału)", MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val selectedDrink = dates.indexOfFirst { it.toString() == selected }.takeIf { it >= 0 }?.let(points::get)
            selectedDrink?.let { BeverageBreakdown(it) }
        }

        if (detailed) {
            plateauContent?.invoke()
            val selectedDate = selected
            if (selectedDate != null && LocalDate.parse(selectedDate) in pausedDates) {
                Text("Przerwa od diety • dzień poza bilansem.", style = MaterialTheme.typography.bodySmall)
            } else if (selectedDate != null && metric == WeeklyMetric.ENERGY) {
                val e = analysisEnergy.firstOrNull { it.date == selectedDate && it.fullDayWindow }
                val dayFood = days.firstOrNull { it.date == selectedDate && it.meals.isNotEmpty() }
                val value = e?.totalKcal?.takeIf { it.isFinite() && it > 0 }
                val foodLabel = dayFood?.let { "${it.calories} kcal" } ?: "brak danych"
                val energyLabel = value?.let { "${it.roundToInt()} kcal" } ?: "brak pełnego odczytu"
                Text("${LocalDate.parse(selectedDate).format(fmt)} • zjedzone: $foodLabel • podstawa bilansu: $energyLabel",
                    style = MaterialTheme.typography.bodySmall)
                if (selectedDate !in coverage.analysis.includedDates) {
                    Text("Tego dnia nie ujęto w bilansie.", style = MaterialTheme.typography.bodySmall)
                }
            }
            val explanationDate = selectedDate ?: coverage.analysis.includedDates.lastOrNull() ?: end.toString()
            if (LocalDate.parse(explanationDate) !in pausedDates && breaks.none { today in it })
                EnergyExplanationButton(viewModel, explanationDate, profileEnergy)
            // Do not attribute a weight change spanning a break to the diet.
            val weightChange = remember(weights, start, end, pausedDates) {
                if (pausedDates.isNotEmpty()) null else WeeklyEnergySupport.weightChange(weights, start, end)
            }
            Text(if (pausedDates.isNotEmpty()) "Zmiana wagi: okres obejmuje przerwę; porównanie wyłączone."
                else if (weightChange == null) "Zmiana wagi: potrzeba pomiarów z dwóch różnych dni."
                else "Zmiana wagi między pierwszym i ostatnim pomiarem: ${String.format(Locale.getDefault(), "%+.2f", weightChange)} kg.",
                style = MaterialTheme.typography.bodySmall)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = offset > -103, onClick = { offset--; selected = null }) { Text("← Wcześniej") }
            if (offset < 0) TextButton(onClick = { offset++; selected = null }) { Text("Później →") }
        }
        TextButton(onClick = {
            showOptions = !showOptions
            if (!showOptions) metric = WeeklyMetric.ENERGY
        }, modifier = Modifier.testTag("weekly_options")) {
            Text(if (showOptions) "Ukryj ustawienia wykresu" else "Wskaźniki i źródło spalania")
        }
        if (showOptions) {
            listOf(listOf(WeeklyMetric.ENERGY, WeeklyMetric.PROTEIN), listOf(WeeklyMetric.WATER, WeeklyMetric.PRODUCE)).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { m -> FilterChip(selected = metric == m, onClick = { metric = m },
                        label = { Text(m.label) }, modifier = Modifier.weight(1f)) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = profileEnergy, onClick = { profileEnergy = true; preferences.edit().putBoolean("weeklyUseMaintenance", true).apply() }, label = { Text("Zapotrzebowanie") }, modifier = Modifier.weight(1f))
                FilterChip(selected = !profileEnergy, onClick = { profileEnergy = false; preferences.edit().putBoolean("weeklyUseMaintenance", false).apply() }, label = { Text("Health Connect") }, modifier = Modifier.weight(1f))
            }
            if (!profileEnergy) {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                syncMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                TextButton(enabled = !loading, onClick = { coordinator.loadWeeklyEnergy(start, end) }) { Text("Odśwież spalanie") }
            }
            if (detailed) {
                Text(if (profileEnergy) "Zapotrzebowanie wyliczamy z aktualnego profilu, bez odejmowania celu redukcji."
                    else "Health Connect może mieć niepełny odczyt. Brak odczytu nie oznacza zerowego wydatku.", style = MaterialTheme.typography.bodySmall)
                val analysis = coverage.analysis
                if (analysis.includedDates.isNotEmpty()) {
                    Text("Zjedzone: ${analysis.eatenKcal} kcal • $expenditureLabel: ${analysis.burnedKcal.roundToInt()} kcal",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Teoretyczny odpowiednik energii: ${String.format(Locale.getDefault(), "%+.2f", analysis.energyEquivalentKg)} kg. To nie jest prognoza zmiany wagi.",
                        style = MaterialTheme.typography.bodySmall)
                    if (coverage.estimatedDays > 0) Text("Wartości odżywcze są szacunkowe w ${coverage.estimatedDays} dniach bilansu.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        onOpenProgress?.let { go ->
            OutlinedButton(onClick = go, modifier = Modifier.testTag("weekly_full_analysis")) { Text("Pełna analiza w Postępach") }
        }
    }
}

@Composable
internal fun WeeklyBalanceOverview(coverage: WeeklyBalanceCoverage, profileEnergy: Boolean) {
    val analysis = coverage.analysis
    if (coverage.pausedDays > 0) Text("Przerwa od diety: ${coverage.pausedDays} dni poza bilansem.", style = MaterialTheme.typography.bodySmall)
    Text("Dni z zatwierdzonymi posiłkami: ${coverage.approvedDays}/${coverage.periodDays}",
        modifier = Modifier.testTag("weekly_food_coverage"))
    Text("Dni uwzględnione w bilansie: ${analysis.includedDates.size}/${coverage.periodDays}",
        modifier = Modifier.testTag("weekly_energy_coverage"))
    val reasons = listOfNotNull(
        coverage.unapprovedDays.takeIf { it > 0 }?.let { "$it bez zatwierdzenia posiłków" },
        coverage.missingEnergyDays.takeIf { it > 0 }?.let { if (profileEnergy) "$it bez szacowanego zapotrzebowania" else "$it bez pełnego odczytu spalania" },
    )
    if (analysis.includedDates.isEmpty()) Text("Brak danych do bilansu.", modifier = Modifier.testTag("weekly_energy_balance"))
    else {
        val def = analysis.deficitKcal
        val kcal = abs(def).roundToInt()
        val result = if (kcal == 0) "W przybliżeniu w równowadze" else
            "${if (def > 0) "Deficyt" else "Nadwyżka"}: $kcal kcal łącznie"
        Text(result, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag("weekly_energy_balance"))
    }
    if (reasons.isNotEmpty()) Text("Poza bilansem: ${reasons.joinToString(" • ")}.", style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun WeeklyBars(dates: List<LocalDate>, food: List<Float?>, burned: List<Float?>, paired: Boolean, goal: Float?, max: Float, unit: String, selected: String?, drinks: List<BeverageBalance?>? = null, onSelect: (String) -> Unit) {
    val currentSelect by rememberUpdatedState(onSelect)
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    // Finite transitions; follows the app's reduced-motion setting.
    val animatedFood = food.map { mangoFloat(it ?: 0f) }
    val animatedBurned = burned.map { mangoFloat(it ?: 0f) }
    val animatedDrinks = drinks?.map { parts ->
        val w = mangoFloat(parts?.waterMl?.toFloat() ?: 0f)
        val known = mangoFloat(parts?.let { (it.waterMl + it.otherMl).toFloat() } ?: 0f)
        val all = mangoFloat(parts?.totalMl?.toFloat() ?: 0f)
        Triple(w, known, all)
    }
    Canvas(Modifier.fillMaxWidth().height(180.dp).pointerInput(dates) {
        detectTapGestures { point ->
            val index = (point.x / (size.width / 7f)).toInt().coerceIn(0, 6)
            currentSelect(dates[index].toString())
        }
    }.testTag("weekly_summary_chart").semantics {
        contentDescription = dates.indices.joinToString("; ") { i ->
            val part = drinks?.getOrNull(i)
            if (part != null) "${dates[i]}: łącznie ${part.totalMl} ml, woda ${part.waterMl} ml, " +
                "inne napoje ${part.otherMl} ml" + if (part.unknownMl > 0) ", bez kategorii ${part.unknownMl} ml" else ""
            else "${dates[i]}: zapisane ${food[i]?.roundToInt() ?: "brak"} $unit" +
                if (paired) ", podstawa bilansu ${burned[i]?.roundToInt() ?: "brak danych"}" else ""
        }
    }) {
        val base = size.height - 8.dp.toPx()
        val top = 12.dp.toPx()
        val h = base - top
        drawLine(grid, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        goal?.let { drawLine(neutral.copy(alpha = 0.5f), Offset(0f, base - h * it / max), Offset(size.width, base - h * it / max), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))) }
        val cell = size.width / 7
        dates.indices.forEach { i ->
            val x = cell * i + cell * 0.18f
            val bw = cell * if (paired) 0.25f else 0.48f
            fun mark(value: Float?, animated: Float, left: Float, color: Color) {
                if (value == null) drawLine(neutral, Offset(left, base - 5.dp.toPx()), Offset(left + bw, base - 5.dp.toPx()), 2.dp.toPx())
                else if (value == 0f) drawCircle(color, 3.dp.toPx(), Offset(left + bw / 2, base - 4.dp.toPx()))
                else {
                    val height = h * (animated / max).coerceIn(0f, 1f)
                    drawRoundRect(color, Offset(left, base - height), Size(bw, height), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                }
            }
            if (animatedDrinks != null && drinks?.getOrNull(i) != null) {
                val (water, known, total) = animatedDrinks[i]
                val end = total.coerceIn(0f, max)
                val first = water.coerceIn(0f, end)
                val second = known.coerceIn(first, end)
                fun segment(lower: Float, upper: Float, color: Color) {
                    val height = h * (upper - lower) / max
                    if (height > 0f) drawRect(color, Offset(x, base - h * upper / max), Size(bw, height))
                }
                segment(0f, first, WaterAccent)
                segment(first, second, OtherBeverageColor)
                segment(second, end, neutral)
            } else {
                mark(food[i], animatedFood[i], x, WeeklyOrange)
                if (paired) mark(burned[i], animatedBurned[i], x + cell * 0.34f, WeeklyGreen)
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        val names = listOf("Pon", "Wt", "Śr", "Czw", "Pt", "Sob", "Ndz")
        dates.forEach { d ->
            TextButton(onClick = { onSelect(d.toString()) }, modifier = Modifier.weight(1f).testTag("weekly_day_$d"), contentPadding = PaddingValues(0.dp)) {
                Text("${names[d.dayOfWeek.value - 1]}\n${d.dayOfMonth}", style = MaterialTheme.typography.labelSmall,
                    color = if (selected == d.toString()) WeeklyGreen else MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
