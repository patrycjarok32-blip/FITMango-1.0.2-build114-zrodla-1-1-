package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.RecipeEntity
import com.example.viewmodel.*
import com.example.ui.theme.*

typealias CookingReplacementPicker = @Composable (
    CookingIngredient, () -> Unit, (SubstituteCandidate, Float, String) -> Unit
) -> Unit

private val cookingSwapSaver = listSaver<Map<String, CookingIngredient>, Any>(
    save = { swaps ->
        swaps.values.flatMap { row ->
            listOf(row.id, row.name, row.display, row.originalName, row.quantity ?: -1f,
                row.unit, row.replacementCaloriesPer100 ?: -1f)
        }
    },
    restore = { values ->
        values.chunked(7).associate { row ->
            val item = CookingIngredient(row[0] as String, row[1] as String, row[2] as String,
                row[3] as String, (row[4] as Float).takeIf { it > 0f }, row[5] as String,
                substituted = true, replacementCaloriesPer100 = (row[6] as Float).takeIf { it >= 0f })
            item.id to item
        }
    },
)

@Composable
@OptIn(ExperimentalAnimationApi::class)
fun CookingDialog(recipe: RecipeEntity,
    ingredients: List<CookingIngredient> = CookingIngredientsSupport.fromRecipe(recipe),
    sessionKey: String = "recipe_${recipe.id}", portionLabel: String = "Ilości dla całego przepisu", initialServings: Float = 1f, onServingsChange: (Float) -> Unit = {}, onIngredientQuantityChange: (String, Float) -> Unit = { _, _ -> }, syncWithMealPlan: Boolean = false,
    replacementPicker: CookingReplacementPicker? = null, onDismiss: () -> Unit) {
    var servingsInput by rememberSaveable(sessionKey) { mutableStateOf(MealPlannerSupport.formatQuantityNumber(initialServings)) }
    val servings = servingsInput.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it in 0.1f..100f }
    var cookingReplacements by rememberSaveable(sessionKey, stateSaver = cookingSwapSaver) {
        mutableStateOf(emptyMap<String, CookingIngredient>())
    }
    var replacingIngredientId by rememberSaveable(sessionKey) { mutableStateOf<String?>(null) }
    val cookingScale = (servings ?: initialServings) / MealPlannerSupport.safeServings(initialServings)
    val cookingItems = CookingIngredientsSupport.scaled(
        ingredients.map { cookingReplacements[it.id] ?: it }, cookingScale,
    )
    val steps = remember(recipe.instructions) { CookingSupport.steps(recipe.instructions) }
    var finished by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var step by rememberSaveable(sessionKey) { mutableIntStateOf(0) }
    var checkedIds by rememberSaveable(sessionKey) { mutableStateOf("") }
    var showAll by rememberSaveable(sessionKey) { mutableStateOf(false) }
    val reducedMotion = LocalReducedMangoMotion.current
    var swapStamp by remember(sessionKey) { mutableStateOf<Pair<Int, String>?>(null) }
    var voiceStatus by remember(sessionKey) { mutableStateOf<String?>(null) }
    var pageTurn by remember(sessionKey, recipe.instructions) { mutableStateOf<Pair<Int, Int>?>(null) }
    fun goToStep(target: Int) {
        if (target in steps.indices && target != step) {
            swapStamp = null
            pageTurn = step to target
            step = target
        }
    }
    val checked = checkedIds.split('|').filter { it.isNotEmpty() }.toSet()
    val view = LocalView.current
    DisposableEffect(view) { val old = view.keepScreenOn; view.keepScreenOn = true; onDispose { view.keepScreenOn = old } }
    LaunchedEffect(servings) { checkedIds = "" }
    LaunchedEffect(recipe.instructions) { step = step.coerceIn(0, (steps.size - 1).coerceAtLeast(0)) }
    LaunchedEffect(step) { showAll = false }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = DarkBackground) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tryb gotowania", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (steps.isNotEmpty() && !finished && replacingIngredientId == null) {
                        key(sessionKey) {
                            CookingVoiceButton(
                                onCommand = { intent ->
                                    when (intent) {
                                        CookingVoiceCommand.NEXT -> {
                                            if (servings != null) cookingVoiceNextIndex(step, steps.size)?.let(::goToStep)
                                            null
                                        }
                                        CookingVoiceCommand.REPEAT -> steps.getOrNull(step)
                                        CookingVoiceCommand.INGREDIENTS -> { showAll = true; null }
                                    }
                                },
                                onStatus = { voiceStatus = it },
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("Zamknij") }
                }
                Text(recipe.title, style = MaterialTheme.typography.titleMedium)
                if (!finished && replacingIngredientId == null) {
                    voiceStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("cooking_voice_status")) }
                }
                if (finished) {
                    Spacer(Modifier.weight(1f))
                    MangoGuide("Gotowe. Smacznego!", event = 1, size = 72.dp)
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().testTag("cooking_finished_close")) { Text("Zamknij gotowanie") }
                    Spacer(Modifier.weight(1f))
                } else {
                OutlinedTextField(servingsInput, { input ->
                    servingsInput = input.take(8)
                    val parsed = servingsInput.replace(',', '.').toFloatOrNull()
                    if (syncWithMealPlan && parsed != null && parsed.isFinite() && parsed in 0.1f..100f &&
                        kotlin.math.abs(parsed - initialServings) > 0.001f) onServingsChange(parsed)
                }, label = { Text("Gotuję porcji") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    isError = servings == null, modifier = Modifier.fillMaxWidth().testTag("cooking_servings"))
                Text(if (syncWithMealPlan) "Zmiany porcji i gramatury zapisują się w jadłospisie." else "Zmiany dotyczą tylko tego gotowania.", style = MaterialTheme.typography.bodySmall)
                val verifiedIngredientCalories = remember(cookingItems) {
                    CookingIngredientsSupport.verifiedCalories(cookingItems)
                }
                if (verifiedIngredientCalories != null) {
                    Text("✓ Kalorie z gramatur i znanych składników: $verifiedIngredientCalories kcal",
                        color = LeafGreen, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Nie można dokładnie przeliczyć wszystkich składników: brakuje gramatury lub wartości kcal/100 g.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (servings != null && initialServings > 0f && recipe.calories > 0 && cookingItems.none { it.substituted }) {
                    val estimated = (recipe.calories.toDouble() * servings / initialServings)
                        .toInt().coerceAtLeast(0)
                    Text("🔥 Szacunkowa energia całej przygotowywanej ilości: $estimated kcal",
                        color = MangoYellow, style = MaterialTheme.typography.bodyMedium)
                    Text("Wartość skaluje kalorie przepisu według liczby porcji. Zmiana pojedynczych składników wymaga ponownego przeliczenia pełnego składu.",
                        style = MaterialTheme.typography.bodySmall)
                }

                if (steps.isEmpty()) Text("Ten przepis nie ma zapisanych kroków. Uzupełnij instrukcję w szczegółach przepisu.")
                else {
                    Text("Krok ${step + 1}/${steps.size}", color = MangoYellow,
                        modifier = Modifier.testTag("cooking_step_count"))
                    val remainingSteps = steps.size - step - 1
                    Text(if (remainingSteps == 0) "Ostatni krok — po zakończeniu wybierz Gotowe"
                        else "Pozostało kroków: $remainingSteps",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { showAll = !showAll },
                        modifier = Modifier.testTag("cooking_ingredients_quick_toggle")) {
                        Text(if (showAll) "Ukryj pełną listę składników" else "🧺 Wszystkie składniki")
                    }
                    MangoProgressBar((step + 1f) / steps.size, color = ActivityAccent, modifier = Modifier.testTag("cooking_step_progress"))
                    AnimatedContent(targetState = step,
                        modifier = Modifier.weight(1f).clipToBounds(),
                        label = "cooking_step_transition",
                        transitionSpec = {
                            if (reducedMotion || pageTurn != (initialState to targetState)) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                val direction = if (targetState > initialState) 1 else -1
                                (fadeIn(tween(220), initialAlpha = 0.72f) +
                                    slideInHorizontally(tween(220)) { direction * it / 5 }) togetherWith
                                    (fadeOut(tween(160)) + slideOutHorizontally(tween(180)) { -direction * it / 8 })
                            }
                        }) { displayedStep ->
                    val stepScroll = rememberScrollState()
                    val instruction = steps[displayedStep.coerceIn(0, steps.lastIndex)]
                    val matched = CookingIngredientsSupport.forStep(instruction, cookingItems)
                    Column(Modifier.fillMaxSize().verticalScroll(stepScroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(instruction, fontSize = 24.sp, lineHeight = 34.sp, modifier = Modifier.testTag("cooking_step"))
                        HorizontalDivider()
                        Text("Składniki do tego kroku", style = MaterialTheme.typography.titleMedium)
                        Text("${portionLabel} • przygotowujesz: ${servingsInput} porcji", style = MaterialTheme.typography.bodySmall, color = GoldAccent)
                        if (ingredients.isEmpty()) Text("Brak zapisanej listy składników w przepisie.")
                        else if (matched.isEmpty() && !showAll) Text("Krok nie wymienia składników po nazwie. Otwórz pełną listę poniżej.")
                        (if (showAll) cookingItems else matched).forEach { ingredient ->
                            val key = "$displayedStep:${ingredient.id}"; val done = key in checked
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(done, { value -> checkedIds = (if (value) checked + key else checked - key).joinToString("|") }, enabled = displayedStep == step, modifier = Modifier.testTag("cooking_check_${ingredient.id}"))
                                Column(Modifier.weight(1f)) {
                                    Text(CookingIngredientsSupport.displayForStep(instruction, ingredient),
                                        color = if (done) GoldAccent else MaterialTheme.colorScheme.onSurface,
                                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None)
                                    if (ingredient.substituted && ingredient.name != ingredient.originalName &&
                                        !ingredient.originalName.startsWith(IngredientSubstitutionSupport.EXTRA_PREFIX)) {
                                        Text("Zamiast: ${ingredient.originalName}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (swapStamp == (displayedStep to ingredient.id)) {
                                        CookingSwapStamp { swapStamp = null }
                                    }
                                    if (replacementPicker != null) {
                                        TextButton(
                                            onClick = { swapStamp = null; replacingIngredientId = ingredient.id },
                                            enabled = displayedStep == step && servings != null,
                                            modifier = Modifier.testTag("cooking_swap_${ingredient.id}"),
                                        ) { Text("Zeskanuj zamiennik") }
                                    }
                                    if (syncWithMealPlan && ingredient.quantity != null &&
                                        ingredient.unit.lowercase() in setOf("g", "kg", "ml", "l")) {
                                        var quantityInput by remember(sessionKey, ingredient.id) {
                                            mutableStateOf(MealPlannerSupport.formatQuantityNumber(ingredient.quantity))
                                        }
                                        var editing by remember(sessionKey, ingredient.id) { mutableStateOf(false) }
                                        LaunchedEffect(ingredient.quantity, editing) {
                                            if (!editing) quantityInput = MealPlannerSupport.formatQuantityNumber(ingredient.quantity)
                                        }
                                        fun saveQuantity() {
                                            val value = quantityInput.replace(',', '.').toFloatOrNull()
                                            if (displayedStep == step && value != null && value.isFinite() && value > 0f && value <= 100000f) {
                                                onIngredientQuantityChange(ingredient.id, value)
                                                editing = false
                                            }
                                        }
                                        OutlinedTextField(
                                            value = quantityInput,
                                            onValueChange = { quantityInput = it.take(10); editing = true },
                                            label = { Text("Ilość (" + ingredient.unit + ")") },
                                            singleLine = true,
                                            enabled = displayedStep == step,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                            keyboardActions = KeyboardActions(onDone = { saveQuantity() }),
                                            trailingIcon = { TextButton(onClick = { saveQuantity() }) { Text("Zapisz") } },
                                            modifier = Modifier.fillMaxWidth().testTag("cooking_quantity_" + ingredient.id)
                                        )
                                    }
                                }
                            }
                        }
                        if (matched.isNotEmpty()) {
                            val keys = matched.map { "$displayedStep:${it.id}" }.toSet(); val allDone = checked.containsAll(keys)
                            OutlinedButton(enabled = displayedStep == step, onClick = { checkedIds = (if (allDone) checked - keys else checked + keys).joinToString("|") }, modifier = Modifier.testTag("cooking_complete_step")) {
                                Text(if (allDone) "Cofnij wykonanie kroku" else "Krok wykonany ✓")
                            }
                        }
                        if (ingredients.isNotEmpty()) TextButton(enabled = displayedStep == step, onClick = { showAll = !showAll }, modifier = Modifier.testTag("cooking_all_ingredients")) { Text(if (showAll) "Tylko składniki tego kroku" else "Pokaż wszystkie składniki") }
                    }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = step > 0, onClick = { goToStep(step - 1) }, modifier = Modifier.weight(1f).pressScaleEffect().testTag("cooking_previous")) { Text("Wstecz") }
                        Button(enabled = servings != null, onClick = { if (step < steps.lastIndex) goToStep(step + 1) else finished = true }, modifier = Modifier.weight(1f).pressScaleEffect().testTag("cooking_next")) { Text(if (step < steps.lastIndex) "Następny" else "Gotowe") }
                    }
                }
                }
            }
        }
    }
    val ingredientToReplace = cookingItems.firstOrNull { it.id == replacingIngredientId }
    if (replacementPicker != null && ingredientToReplace != null && !finished) {
        key(sessionKey, ingredientToReplace.id) {
            replacementPicker(ingredientToReplace, { replacingIngredientId = null }) { product, amount, unit ->
                if (!syncWithMealPlan) {
                    // Store a base quantity, so subsequent portion changes scale the approved amount exactly once.
                    cookingReplacements = cookingReplacements + (ingredientToReplace.id to
                        ingredientToReplace.replaceForCooking(product, amount / cookingScale, unit))
                }
                checkedIds = checkedIds.split('|').filter { it.substringAfter(':') != ingredientToReplace.id }.joinToString("|")
                swapStamp = step to ingredientToReplace.id
                replacingIngredientId = null
            }
        }
    }
}
