package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.viewmodel.*
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun NutritionAttentionCard(viewModel: DietaViewModel, openFirstMissing: Boolean = false) {
    if (openFirstMissing) {
        CompositionLocalProvider(LocalStandaloneProfileSection provides true) {
            CollapsibleMangoCard("Brakujące dane produktów", "nutrition_attention") {
                NutritionAttentionContent(viewModel, openFirstMissing = true)
            }
        }
    } else {
        // Do not start the whole-library scan while this optional tool is collapsed.
        CollapsibleMangoCard("Sprawdź składniki", "nutrition_attention") {
            NutritionAttentionContent(viewModel, openFirstMissing = false)
        }
    }
}

@Composable
private fun NutritionAttentionContent(viewModel: DietaViewModel, openFirstMissing: Boolean) {
    val repairState by viewModel.nutritionRepair.collectAsStateWithLifecycle()
    val meals by viewModel.mealPlans.collectAsStateWithLifecycle()
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val rows by viewModel.recipeIngredients.collectAsStateWithLifecycle()
    val revision by viewModel.usability.revision.collectAsStateWithLifecycle()
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf<List<NutritionRepairTarget>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var visibleLimit by remember(query) { mutableIntStateOf(10) }
    var target by remember { mutableStateOf<NutritionRepairTarget?>(null) }
    var chooseFromDatabase by remember { mutableStateOf(false) }
    var initialTargetOpened by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(meals, recipes, rows, revision, retry, repairState.running) {
        // A batch writes several times. Keep the list visible and refresh once at the end.
        if (repairState.running && queue != null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = false
        try {
            val found = withTimeoutOrNull(30_000L) { viewModel.scanMissingNutrition() }
            if (found == null) loadError = true
            else {
                queue = found
                if (openFirstMissing && !initialTargetOpened && found.isNotEmpty() && !repairState.running) {
                    target = found.first()
                    initialTargetOpened = true
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadError = true }
        finally { loading = false }
    }
    if (loading) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(if (queue == null) "Sprawdzanie przepisów i jadłospisu…" else "Odświeżanie listy braków…",
            modifier = Modifier.testTag("nutrition_scan_loading"))
    }
    if (loadError) {
        Text("Sprawdzanie składników nie zakończyło się. Nie zmieniono danych.", color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { retry++ }, modifier = Modifier.testTag("retry_nutrition_scan")) { Text("Sprawdź ponownie") }
    }
    queue?.let { targets ->
        UniversalNutritionRepairPanel(viewModel, targets, scanReady = !loading && !loadError)
        HorizontalDivider()
        Text("Pozostałe produkty możesz też uzupełnić pojedynczo z etykiety lub wybranej bazy. Brak kalorii nie jest zerem; przyprawy pomijamy zgodnie z Twoim ustawieniem.", style = MaterialTheme.typography.bodySmall)
        if (targets.isEmpty()) Text("Nie znaleziono braków kalorii ani makro. Brakujące ilości uzupełnij w szczegółach konkretnego posiłku.")
        else {
            val quantityGaps = targets.count { it.quantityMissing }
            val withBarcode = targets.count { it.barcode.isNotBlank() }
            Text("Do uzupełnienia: ${targets.size} produktów • brak ilości: $quantityGaps • z kodem kreskowym: $withBarcode",
                style = MaterialTheme.typography.bodySmall)
            Text("Automatyczne wyszukiwanie korzysta najpierw z zapisanych produktów, a po włączeniu opcji online z Open Food Facts. Niejednoznaczne dopasowania wymagają zatwierdzenia.",
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Szukaj brakującego produktu") }, modifier = Modifier.fillMaxWidth())
        val visible = remember(targets, query) {
            val search = ProduceSupport.normalize(query.trim())
            if (search.isEmpty()) targets else targets.filter { ProduceSupport.normalize(it.name).contains(search) }
        }
        visible.take(visibleLimit).forEach { item -> Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(item.name + if (item.barcode.isBlank()) "" else " • ${item.barcode}")
                Text("Wystąpienia: ${item.occurrences} • dane na 100 ${item.basis}" + if (item.quantityMissing) " • sprawdź także ilość w posiłku" else "", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(enabled = !busy && !repairState.running, onClick = { target = item; chooseFromDatabase = false; error = null }) { Text("Uzupełnij") }
        } }
        if (visible.size > visibleLimit) TextButton(onClick = { visibleLimit += 50 }) { Text("Pokaż kolejne (${visible.size - visibleLimit})") }
        if (visibleLimit > 10) TextButton(onClick = { visibleLimit = 10 }) { Text("Pokaż mniej") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    target?.let { item ->
        fun save(candidate: SubstituteCandidate, manual: Boolean) {
            if (busy) return
            busy = true
            error = null
            viewModel.applyNutritionRepairChoice(item, candidate, manuallyConfirmed = manual) { message ->
                busy = false
                error = message
                if (message == null) target = null
            }
        }
        if (!chooseFromDatabase) {
            key(item.key) {
                NutritionLabelRepairDialog(item, busy, error, onDismiss = { target = null; error = null },
                    onSearch = { chooseFromDatabase = true; error = null }, onSave = { save(it, manual = true) })
            }
        } else {
            IngredientReplacementDialog(originalIngredientLine = "${item.name} — 100 ${item.basis}",
                recipeTitle = "Dane produktu na 100 g/ml", isForPlannedMeal = false, viewModel = viewModel,
                isNutritionRepair = true, allowPartialNutritionRepair = true, saving = busy, saveError = error,
                onDismiss = { if (!busy) { chooseFromDatabase = false; error = null } },
                onConfirmReplacement = { candidate, _, unit, _ ->
                    // This picker must not silently treat values from another product/basis as this one.
                    if (candidate.defaultUnit != item.basis || unit != item.basis ||
                        !UniversalNutritionRepair.matches(item, candidate)) {
                        error = "Wybierz ten sam produkt z danymi na 100 ${item.basis} albo wróć i wpisz dane z jego etykiety."
                    } else save(candidate, manual = false)
                })
        }
    }
}

@Composable
private fun NutritionLabelRepairDialog(
    target: NutritionRepairTarget, saving: Boolean, error: String?, onDismiss: () -> Unit,
    onSearch: () -> Unit, onSave: (SubstituteCandidate) -> Unit
) {
    var calories by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    fun number(text: String) = text.trim().replace(',', '.').toFloatOrNull()
    val candidate = SubstituteCandidate(target.name, barcode = target.barcode, caloriesPer100g = number(calories),
        proteinPer100g = number(protein), carbsPer100g = number(carbs), fatPer100g = number(fat),
        defaultUnit = target.basis, source = SubstituteOptionMode.LOCAL_DATABASE)
    val valid = UniversalNutritionRepair.usable(candidate) &&
        listOf(protein, carbs, fat).all { it.isBlank() || number(it) != null }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        modifier = Modifier.testTag("nutrition_label_repair"),
        title = { Text(target.name) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Wpisz wartości z etykiety na 100 ${target.basis}. Ilość w posiłku się nie zmieni.")
                if (target.barcode.isNotBlank()) Text("Kod: ${target.barcode}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(calories, { calories = it.take(12) }, singleLine = true, enabled = !saving,
                    keyboardOptions = decimal, label = { Text("kcal / 100 ${target.basis}") }, modifier = Modifier.testTag("nutrition_label_calories"))
                OutlinedTextField(protein, { protein = it.take(12) }, singleLine = true, enabled = !saving,
                    keyboardOptions = decimal, label = { Text("Białko (g)") })
                OutlinedTextField(carbs, { carbs = it.take(12) }, singleLine = true, enabled = !saving,
                    keyboardOptions = decimal, label = { Text("Węglowodany (g)") })
                OutlinedTextField(fat, { fat = it.take(12) }, singleLine = true, enabled = !saving,
                    keyboardOptions = decimal, label = { Text("Tłuszcze (g)") })
                Text("Możesz zostawić nieznane makro puste.", style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !saving, onClick = onSearch) { Text("Szukaj produktu w bazie") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !saving, onClick = { onSave(candidate) },
                modifier = Modifier.testTag("save_nutrition_label")) { Text(if (saving) "Zapisywanie…" else "Zapisz dane") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Zamknij") } }
    )
}
