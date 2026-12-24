package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.*
import com.example.viewmodel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun ProduceDailyCard(viewModel: DietaViewModel) {
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val day = days.find { it.date == date }
    var details by rememberSaveable { mutableStateOf(false) }
    var showReviewed by rememberSaveable(date) { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<ProduceEntry?>(null) }
    var goals by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.mangoExpand().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MangoIncreaseMotion(day?.produceGrams ?: 0) { FitMangoAssetIcon(R.drawable.fit_icon_vegetable, modifier = Modifier.size(32.dp)) }
                Text("Warzywa i owoce", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text("${day?.produceGrams ?: 0} / ${day?.produceGoal ?: 400} g", modifier = Modifier.testTag("produce_total"), style = MaterialTheme.typography.headlineSmall)
            MangoProgressBar(((day?.produceGrams ?: 0) / (day?.produceGoal ?: 400).toFloat()).coerceIn(0f, 1f), color = LeafGreen)
            Text("Warzywa: ${day?.vegetableGrams ?: 0} g • Owoce: ${day?.fruitGrams ?: 0} g")
            Text("Liczymy składniki z posiłków oznaczonych jako zjedzone, proporcjonalnie do porcji.", style = MaterialTheme.typography.bodySmall)
            if (day?.produce?.any { it.category != "other" && it.grams == null } == true) {
                Text("Część produktów nie ma wagi w gramach. Uzupełnij ją w szczegółach.", color = OrangeInk)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { add = true }, Modifier.weight(1f).testTag("add_produce")) { Text("+ Dodaj wpis") }
                TextButton(onClick = { goals = true }) { Text("Mój cel") }
            }
            TextButton(onClick = { details = !details }, Modifier.fillMaxWidth()) {
                Text(if (details) "Zwiń składniki −" else "Sprawdź składniki i popraw +")
            }
            if (details) {
                if (day?.produce.isNullOrEmpty()) Text("Oznacz posiłek jako zjedzony lub dodaj ręczny wpis.")
                val reviewed = day?.produce.orEmpty().filter { it.automatic && it.reviewed }
                val pending = day?.produce.orEmpty().filter { it.automatic && !it.reviewed }
                if (pending.isEmpty() && day?.produce?.any { it.automatic } == true) Text("Wszystkie składniki sprawdzone ✓")
                if (reviewed.isNotEmpty()) TextButton(onClick = { showReviewed = !showReviewed }) {
                    Text(if (showReviewed) "Zwiń sprawdzone składniki −" else "Sprawdzone (${reviewed.size}) +")
                }
                day?.produce?.filter { !it.automatic || !it.reviewed || showReviewed }?.forEach { entry ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.name)
                            val category = when (entry.category) { "fruit" -> "Owoc"; "vegetable" -> "Warzywo"; else -> "Nie wliczono" }
                            Text("$category • ${entry.grams?.let { MealPlannerSupport.formatQuantityNumber(it) + " g" } ?: "brak wagi"}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (entry.automatic) TextButton(onClick = { edit = entry }) { Text("Popraw") }
                        else TextButton(onClick = { viewModel.habits.remove(date, entry.key) }) { Text("Usuń") }
                    }
                }
            }
        }
    }
    if (add || edit != null) {
        val selected = edit
        var name by remember(selected) { mutableStateOf(selected?.name.orEmpty()) }
        var amount by remember(selected) { mutableStateOf(selected?.grams?.let { MealPlannerSupport.formatQuantityNumber(it) }.orEmpty()) }
        var category by remember(selected) { mutableStateOf(selected?.category ?: "vegetable") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { add = false; edit = null }, title = { Text(if (selected == null) "Dodaj warzywo lub owoc" else "Popraw składnik licznika") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(80) }, label = { Text("Nazwa") }, enabled = selected == null, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(amount, { amount = it }, label = { Text("Zjedzona ilość w gramach") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    listOf("vegetable" to "Warzywo", "fruit" to "Owoc", "other" to "Nie wliczaj").filter { selected != null || it.first != "other" }.forEach { (key, label) ->
                        FilterChip(category == key, { category = key }, label = { Text(label) })
                    }
                    Text("To wpis licznika. Nie dodaje ponownie kalorii ani nie zmienia przepisu.", style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }, confirmButton = { TextButton(onClick = {
                val grams = amount.trim().replace(',', '.').toFloatOrNull()
                if (category != "other" && (grams == null || !grams.isFinite() || grams !in 1f..10000f) || name.isBlank()) {
                    error = "Podaj nazwę i wagę od 1 do 10000 g."
                } else {
                    if (selected == null) viewModel.habits.add(date, name, grams!!, category)
                    else viewModel.habits.correct(date, selected, if (category == "other") null else grams, category)
                    add = false; edit = null
                }
            }) { Text("Zapisz") } }, dismissButton = { TextButton(onClick = { add = false; edit = null }) { Text("Anuluj") } })
    }
    if (goals) {
        var produce by remember { mutableStateOf((day?.produceGoal ?: 400).toString()) }
        var water by remember { mutableStateOf((day?.waterGoal ?: 2500).toString()) }
        var error by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { goals = false }, title = { Text("Twoje cele dzienne") }, text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(produce, { produce = it }, label = { Text("Warzywa i owoce (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(water, { water = it }, label = { Text("Napoje (ml)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Text("Cel służy Twojemu planowaniu. Wyzwania nie zachęcają do przekraczania go.", style = MaterialTheme.typography.bodySmall)
                if (error) Text("Podaj 100–2000 g oraz 250–10000 ml.", color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = { TextButton(onClick = {
            val p = produce.toIntOrNull(); val w = water.toIntOrNull()
            if (p == null || p !in 100..2000 || w == null || w !in 250..10000) error = true
            else { viewModel.habits.setGoals(p, w); goals = false }
        }) { Text("Zapisz") } }, dismissButton = { TextButton(onClick = { goals = false }) { Text("Anuluj") } })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HabitsHistoryCard(viewModel: DietaViewModel, requestedDate: String? = null, openRequest: Int = 0) {
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val today = LocalDate.parse(date)
    var selectedText by rememberSaveable(date) { mutableStateOf(date) }
    val diary = viewModel.healthConnect.weeklyEnergy
    val confirmations by diary.confirmations.collectAsStateWithLifecycle()
    val bringHistory = remember { BringIntoViewRequester() }
    LaunchedEffect(openRequest, requestedDate) {
        if (openRequest > 0 && requestedDate != null) {
            selectedText = requestedDate
            withFrameNanos { }
            bringHistory.bringIntoView()
        }
    }
    val selected = LocalDate.parse(selectedText)
    val breaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val pausedDay = breaks.any { selected in it }
    val pausedNow = breaks.any { today in it }
    val day = days.firstOrNull { it.date == selectedText }
    val approved = day != null && WeeklyEnergySupport.isFoodConfirmed(day, confirmations.firstOrNull { it.date == selectedText })
    var confirmDate by rememberSaveable { mutableStateOf<String?>(null) }
    val approvalFeedback = rememberDayApprovalFeedback(viewModel)
    LaunchedEffect(selectedText) { approvalFeedback.clearError() }
    var portionSaved by remember(selectedText) { mutableIntStateOf(0) }
    CollapsibleMangoCard("Historia dni", "day_history", Modifier.bringIntoViewRequester(bringHistory), openRequest) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { selectedText = selected.minusDays(1).toString() }, enabled = selected > today.minusDays(729)) { Text("‹") }
            Text(selected.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")), Modifier.weight(1f).testTag("history_selected_date"), fontWeight = FontWeight.Bold)
            TextButton(onClick = { selectedText = selected.plusDays(1).toString() }, enabled = selected < today) { Text("›") }
        }
        if (selected != today) TextButton(onClick = { selectedText = date }) { Text("Wróć do dzisiaj") }
        if (day == null) Text("Brak zapisanych danych dla tego dnia. Historia zbiera dane od tej aktualizacji.")
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HistoricalTotalHighlight(day.calories, day.targetCalories, portionSaved)
            Text("B: ${day.protein} g • W: ${day.carbs} g • T: ${day.fat} g")
            Text("Napoje: ${day.drinksMl} / ${day.waterGoal} ml")
            // A water-level indicator follows real diary values and respects reduced motion.
            Box(Modifier.fillMaxWidth().height(24.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)) {
                val waterFraction = if (day.waterGoal > 0)
                    (day.drinksMl.toFloat() / day.waterGoal).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth(mangoFloat(waterFraction)).fillMaxHeight()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .background(androidx.compose.ui.graphics.Color(0xFF40B8E8))
                    .testTag("habits_water_fill"))
            }
            Text("Warzywa: ${day.vegetableGrams} g • Owoce: ${day.fruitGrams} g")
            if (day.meals.isEmpty()) Text("Nie zapisano zjedzonych posiłków.")
            day.meals.forEach { entry -> Text("• " + if (approved) entry.removeSuffix(" • niepełne dane") else entry) }
            if (selected < today && day.meals.isNotEmpty()) HistoricalPortionAction(viewModel.habits, day, approved) { portionSaved++ }
            if (pausedDay) Text("Przerwa od diety • bez zatwierdzania", style = MaterialTheme.typography.bodySmall)
            else if (pausedNow) Text("Podczas przerwy nie musisz zatwierdzać dni.", style = MaterialTheme.typography.bodySmall)
            else if (selected == today) Text("Dzisiaj • dzień w toku", style = MaterialTheme.typography.bodySmall)
            else if (approved) {
                Text(if (day.nutritionComplete) "Posiłki zatwierdzone ✓" else "Posiłki zatwierdzone ✓ • wartości szacunkowe")
                TextButton(onClick = { diary.reopen(selectedText) }) { Text("Cofnij zatwierdzenie") }
            } else if (day.meals.isNotEmpty()) {
                OutlinedButton(onClick = { confirmDate = selectedText }, enabled = !approvalFeedback.saving) { Text("Zatwierdź posiłki") }
            }
            approvalFeedback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    DayApprovalSummary(approvalFeedback)
    val pending = confirmDate
    if (pending != null && pending == selectedText && day != null && !pausedDay && !pausedNow) {
        AlertDialog(onDismissRequest = { confirmDate = null }, title = { Text("Zatwierdzić posiłki?") },
            text = { Text(if (day.nutritionComplete)
                "Potwierdź, że zapisałaś wszystkie zjedzone posiłki i kaloryczne napoje. Dane o spalaniu nie są potrzebne do zatwierdzenia."
                else "Potwierdź pełny zapis posiłków i kalorycznych napojów. Część wartości odżywczych jest szacunkowa.") },
            confirmButton = { TextButton(onClick = {
                approvalFeedback.approve(day)
                confirmDate = null
            }) { Text("Zatwierdź") } },
            dismissButton = { TextButton(onClick = { confirmDate = null }) { Text("Anuluj") } })
    }
}

@Composable
private fun HistoricalPortionAction(diary: HabitsDiary, day: HabitDay, approved: Boolean, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var open by rememberSaveable(day.date) { mutableStateOf(false) }
    var selectedId by rememberSaveable(day.date) { mutableStateOf<Long?>(null) }
    var servingsText by rememberSaveable(day.date) { mutableStateOf("") }
    var result by remember(day.date) { mutableStateOf<String?>(null) }
    var saving by remember(day.date) { mutableStateOf(false) }
    val entries by produceState<List<HistoricMealPortion>?>(null, day, open) {
        value = if (!open) null else try {
            diary.editableHistoricalPortions(day)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
    }
    OutlinedButton(onClick = { selectedId = null; result = null; open = true },
        modifier = Modifier.testTag("correct_historical_day")) { Text("Popraw ten dzień") }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("historical_portion_result")) }
    if (!open) return
    val available = entries?.filter { it.kcal != null }
    val meal = available?.firstOrNull { it.id == selectedId }
    val preview = remember(day, entries, meal, servingsText) {
        val servings = HistoricalPortionSupport.parseServings(servingsText)
        if (meal != null && servings != null) HistoricalPortionSupport.adjust(day, entries.orEmpty(), meal.id, servings)
        else null
    }
    AlertDialog(
        onDismissRequest = { if (!saving) open = false },
        title = { Text(if (meal == null) "Wybierz posiłek do poprawy" else "Popraw zjedzoną porcję") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    available == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    available.isEmpty() -> Text("Brak wiarygodnego zapisu porcji i kalorii dla tego dnia. Nie zmieniamy historii na podstawie obecnego przepisu.")
                    meal == null -> available.forEach { row ->
                        OutlinedButton(onClick = { selectedId = row.id; servingsText = row.servings.toString().replace('.', ',') },
                            modifier = Modifier.fillMaxWidth().testTag("historical_meal_${row.id}")) {
                            Text(row.label)
                        }
                    }
                    else -> {
                        Text(meal.label)
                        OutlinedTextField(servingsText, { servingsText = it },
                            modifier = Modifier.testTag("historical_portion_input"),
                            enabled = !saving, singleLine = true,
                            label = { Text("Zjedzona liczba porcji") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        preview?.let {
                            Text("Suma dnia: ${day.calories} → ${it.calories} kcal", Modifier.testTag("historical_portion_preview"))
                            Text("Po zmianie: B ${it.protein} g • W ${it.carbs} g • T ${it.fat} g",
                                style = MaterialTheme.typography.bodySmall)
                            if (approved && WeeklyEnergySupport.fingerprint(day) != WeeklyEnergySupport.fingerprint(it)) {
                                Text("Po zapisaniu ponownie zatwierdzisz tylko ten dzień.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text("Zmienia się tylko zapis w Historii dni, nie przepis ani plan.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (meal != null) TextButton(enabled = preview != null && !saving, onClick = {
                val servings = HistoricalPortionSupport.parseServings(servingsText) ?: return@TextButton
                saving = true
                scope.launch {
                    val saved = try {
                        diary.changeHistoricalPortion(day, meal.id, servings)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                    saving = false
                    open = false
                    if (saved != null) onSaved()
                    result = if (saved == null) "Nie zapisano korekty. Sprawdź aktualny stan tego dnia."
                        else "Zapisano porcję. Suma dnia: ${saved.calories} kcal."
                }
            }, modifier = Modifier.testTag("save_historical_portion")) { Text(if (saving) "Zapisywanie…" else "Zapisz porcję") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { open = false }) { Text("Anuluj") } },
    )
}

@Composable
fun HabitsChallengesCard(viewModel: DietaViewModel) {
    val date by viewModel.currentDate.collectAsStateWithLifecycle()
    val days by viewModel.habits.days.collectAsStateWithLifecycle()
    val today = LocalDate.parse(date)
    val week = days.filter { val d = LocalDate.parse(it.date); !d.isBefore(today.minusDays(6)) && !d.isAfter(today) }
    val waterDays = week.count { it.drinksMl >= it.waterGoal }
    val produceDays = week.count { it.produceGrams >= it.produceGoal }
    val activeDays = days.count { it.calories > 0 || it.drinksMl > 0 || it.produceGrams > 0 }
    CollapsibleMangoCard("Wyzwania i odznaki", "challenges") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Wyzwania z ostatnich 7 dni", fontWeight = FontWeight.Bold)
            Text("Regularne nawodnienie: ${waterDays.coerceAtMost(5)} / 5 dni")
            MangoProgressBar((waterDays / 5f).coerceIn(0f, 1f), color = LeafGreen)
            Text("Kolorowy talerz: ${produceDays.coerceAtMost(5)} / 5 dni")
            MangoProgressBar((produceDays / 5f).coerceIn(0f, 1f), color = JuicyOrange)
            Text("Twoje odznaki", fontWeight = FontWeight.Bold)
            listOf("Pierwszy krok" to (activeDays >= 1), "Pierwszy tydzień wpisów" to (activeDays >= 7),
                "Regularne nawodnienie" to (days.count { it.drinksMl >= it.waterGoal } >= 5),
                "Kolorowy talerz" to (days.count { it.produceGrams >= it.produceGoal } >= 5)).forEach { (name, earned) ->
                MangoBadge(name, earned)
            }
            Text("Nagradzamy regularność, bez kar za przerwę. Wpisy i ich poprawki są liczone tylko raz.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
