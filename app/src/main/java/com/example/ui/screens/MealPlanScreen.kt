package com.example.ui.screens

import com.example.ui.components.FitMangoIcon as Icon

import com.example.ui.components.swipePlannerDays
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.*
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.viewmodel.MealConvenienceSupport
import com.example.viewmodel.MealDetailPresentation
import com.example.viewmodel.MealRepairPick
import com.example.viewmodel.MealRepairRow
import com.example.viewmodel.MealRepairSelection
import com.example.viewmodel.MealDraftDestination
import com.example.viewmodel.PlateWeightSupport
import com.example.viewmodel.ScaledMealNutrition
import com.example.viewmodel.SubstituteCandidate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.viewmodel.QuickUseSupport
import com.example.viewmodel.RecipeFilterSupport
import com.example.data.RecipeIngredientEntity
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.DayMealRebalance
import com.example.viewmodel.DayMealRebalanceWorkflow
import com.example.viewmodel.IngredientSubstitutionSupport
import com.example.viewmodel.ResolvedMealIngredientItem
import com.example.viewmodel.MealCategorySpec
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.MealSatietyClock
import com.example.viewmodel.MealSatietyEstimate
import com.example.viewmodel.estimateMealSatiety
import com.example.viewmodel.MealSatietyJournal
import com.example.viewmodel.MealSatietyNote
import com.example.viewmodel.MealSatietySupport
import com.example.viewmodel.SatietySummary
import kotlin.math.abs
import kotlin.math.roundToInt

private class PlannerRecipeCatalog(val entries: List<RecipeFilterSupport.Indexed>, val unknownTimes: Int)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MealPlanScreen(viewModel: DietaViewModel, openQuickAdd: Boolean = false,
    onQuickAddOpened: () -> Unit = {}, onShopping: (() -> Unit)? = null,
    onLightenRecipe: ((String) -> Unit)? = null, onEffects: (() -> Unit)? = null,
    auditDate: String? = null, onAuditDateOpened: () -> Unit = {}) {
    val sportPlanner: com.example.viewmodel.SportsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    MealPlanScreen(viewModel, sportPlanner, onShopping, openQuickAdd, onQuickAddOpened, onLightenRecipe, onEffects,
        auditDate, onAuditDateOpened)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun MealPlanScreen(
    viewModel: DietaViewModel,
    sportPlanner: com.example.viewmodel.SportsViewModel,
    onShopping: (() -> Unit)? = null,
    openQuickAdd: Boolean = false,
    onQuickAddOpened: () -> Unit = {},
    onLightenRecipe: ((String) -> Unit)? = null,
    onEffects: (() -> Unit)? = null,
    auditDate: String? = null,
    onAuditDateOpened: () -> Unit = {},
) {
    val mealPlans by viewModel.mealPlans.collectAsStateWithLifecycle()
    val shoppingItems by viewModel.shoppingItems.collectAsStateWithLifecycle()
    val sportData by sportPlanner.data.collectAsStateWithLifecycle()
    val sportWorkouts by sportPlanner.workouts.collectAsStateWithLifecycle()
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val confirmations by viewModel.healthConnect.weeklyEnergy.confirmations.collectAsStateWithLifecycle()
    val closedDates = remember(confirmations) { confirmations.map { it.date }.toSet() }
    val finishedWorkouts = remember(sportWorkouts) {
        sportWorkouts.filter { it.ended > 0L }.groupingBy { it.date }.eachCount()
    }
    val recipeIngredients by viewModel.recipeIngredients.collectAsStateWithLifecycle()
    val isLoading by viewModel.isGeneratingMealPlan.collectAsStateWithLifecycle()
    val isSavingPlan by viewModel.isSavingGeneratedPlan.collectAsStateWithLifecycle()
    val mealPlanError by viewModel.mealPlanError.collectAsStateWithLifecycle()
    val mealPlanNotice by viewModel.mealPlanNotice.collectAsStateWithLifecycle()
    val refreshing by viewModel.healthConnect.isSyncing.collectAsStateWithLifecycle()
    var showMealRepairBatch by remember { mutableStateOf(false) }
    if (showMealRepairBatch) MealRepairBatchSheet(viewModel) { showMealRepairBatch = false }
    var showAiPlanOptions by remember { mutableStateOf(false) }
    val motion = progressMotionEnabled()

    val currentDate by viewModel.currentDate.collectAsStateWithLifecycle()
    val today = java.time.LocalDate.parse(currentDate)
    var selectedDayName by rememberSaveable(currentDate) { mutableStateOf(today.toString()) }
    LaunchedEffect(auditDate) {
        if (auditDate != null) {
            runCatching { java.time.LocalDate.parse(auditDate) }.getOrNull()?.let { day ->
                if (day <= today) selectedDayName = day.toString()
            }
            onAuditDateOpened()
        }
    }
    val selectedDate = MealPlannerSupport.dateForDay(selectedDayName, today) ?: today
    val dietBreaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val reductionPhases by viewModel.reductionPhases.phases.collectAsStateWithLifecycle(initialValue = emptyList())
    val selectedBreak = dietBreaks.firstOrNull { selectedDate in it }
    val upcomingBreak = dietBreaks.firstOrNull { it.through >= today }
    var managingBreak by rememberSaveable { mutableStateOf(false) }
    if (managingBreak) {
        com.example.ui.components.DietBreakDialog(viewModel.dietBreaks, today, upcomingBreak) { managingBreak = false }
    }
    var showRegenerateOptions by remember(selectedDate) { mutableStateOf(false) }
    var allowReplacementRepeats by remember(selectedDate) { mutableStateOf(true) }
    val replaceable = remember(selectedDate, mealPlans, recipeIngredients) {
        val edited = recipeIngredients.asSequence().filter { it.recipeId < 0 }.map { -it.recipeId }.toSet()
        com.example.viewmodel.LocalFourMealPlanner.replaceableMeals(selectedDate, mealPlans, edited)
    }
    if (showAiPlanOptions) {
        var allowRepeats by remember(selectedDate) {
            mutableStateOf(com.example.viewmodel.LocalFourMealPlanner.DEFAULT_ALLOW_REPEATS)
        }
        val missing = remember(selectedDate, mealPlans, recipes) {
            val slots = com.example.viewmodel.LocalFourMealPlanner.planningSlots(recipes)
            com.example.viewmodel.LocalFourMealPlanner.missingSlots(selectedDate, mealPlans, slots)
        }
        // A small catalogue can be counted immediately. Keep larger ingredient
        // libraries off the UI thread and capture their immutable snapshots.
        val recipeSnapshot = recipes
        val ingredientSnapshot = recipeIngredients
        val smallCatalogue = recipeSnapshot.size <= 64 && ingredientSnapshot.size <= 1000 &&
            recipeSnapshot.all { it.ingredients.length + it.instructions.length + it.description.length <= 12000 }
        val savedDishCount = if (smallCatalogue) {
            remember(recipeSnapshot, ingredientSnapshot) {
                val required = recipeSnapshot.asSequence().filter(com.example.viewmodel.LocalFourMealPlanner::needsStructuredIngredients)
                    .map { it.id }.toSet()
                val rows = ingredientSnapshot.asSequence().filter { it.recipeId in required }.groupBy { it.recipeId }
                com.example.viewmodel.LocalFourMealPlanner.savedDishCount(recipeSnapshot, rows)
            }
        } else {
            val count by produceState<Int?>(initialValue = null, key1 = recipeSnapshot, key2 = ingredientSnapshot) {
                value = null
                value = withContext(Dispatchers.Default) {
                    val job = currentCoroutineContext()
                    val required = recipeSnapshot.asSequence().filter(com.example.viewmodel.LocalFourMealPlanner::needsStructuredIngredients)
                        .map { it.id }.toSet()
                    val rows = ingredientSnapshot.asSequence().filter { it.recipeId in required }.groupBy { it.recipeId }
                    com.example.viewmodel.LocalFourMealPlanner.savedDishCount(recipeSnapshot, rows) { job.ensureActive() }
                }
            }
            count
        }
        // One scrollable surface: even large font sizes cannot cause the
        // dismiss action and regenerate action to occupy the same row.
        androidx.compose.ui.window.Dialog(onDismissRequest = { showAiPlanOptions = false }) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("planner_generation_dialog"),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Generuj z moich przepisów", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (selectedBreak != null) {
                        Text("W wybranym dniu trwa przerwa od diety.")
                    } else if (missing.isEmpty()) {
                        Text("Na ten dzień wszystkie pory są już uzupełnione.")
                    } else {
                        Text("Brakuje: ${missing.joinToString(", ")}.", fontWeight = FontWeight.SemiBold)
                    }
                    Text("Uzupełnimy tylko puste miejsca, daniami z odpowiedniej kategorii. Dobór uwzględni cele kalorii i makro.")
                    Text(savedDishCount?.let { "Potrawy z zapisanymi kaloriami: $it. Dobór z całej pasującej bazy." }
                        ?: "Sprawdzam liczbę potraw z zapisanymi kaloriami…",
                        modifier = Modifier.testTag("planner_saved_dish_count"),
                        style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowRepeats, onCheckedChange = { allowRepeats = it },
                            modifier = Modifier.testTag("planner_allow_repeats"))
                        Text("Zezwól na powtórki, gdy zabraknie innych dań",
                            Modifier.clickable { allowRepeats = !allowRepeats }, style = MaterialTheme.typography.bodySmall)
                    }
                    if (com.example.viewmodel.DietBreak.pausedDays(dietBreaks, selectedDate, 7).isNotEmpty()) {
                        Text("Przy planowaniu kilku dni pominiemy dni przerwy.")
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton(modifier = Modifier.fillMaxWidth(), enabled = !isLoading && selectedBreak == null && missing.isNotEmpty(), onClick = {
                            showAiPlanOptions = false
                            viewModel.generateAiMealPlan(selectedDate.toString(), allowRepeats)
                        }) { Text("Uzupełnij ten dzień") }
                        if (replaceable.isNotEmpty() && selectedBreak == null && selectedDate.toString() !in closedDates) {
                            TextButton(enabled = !isLoading, onClick = {
                                allowReplacementRepeats = allowRepeats
                                showAiPlanOptions = false
                                showRegenerateOptions = true
                            }, modifier = Modifier.fillMaxWidth().testTag("planner_regenerate")) { Text("Wygeneruj ponownie") }
                        }
                        TextButton(modifier = Modifier.fillMaxWidth(), enabled = !isLoading, onClick = {
                            showAiPlanOptions = false
                            viewModel.generateAiMultiDayPlan(selectedDate.toString(), 3, allowRepeats)
                        }) { Text("Uzupełnij 3 dni") }
                        TextButton(modifier = Modifier.fillMaxWidth(), enabled = !isLoading, onClick = {
                            showAiPlanOptions = false
                            viewModel.generateAiMultiDayPlan(selectedDate.toString(), 7, allowRepeats)
                        }) { Text("Uzupełnij 7 dni") }
                        TextButton(modifier = Modifier.fillMaxWidth(), onClick = { showAiPlanOptions = false }) { Text("Anuluj") }
                    }
                }
            }
        }
    }

    if (showRegenerateOptions) {
        var selectedIds by remember(selectedDate) { mutableStateOf(emptySet<Long>()) }
        val marked = replaceable.filter { it.id in selectedIds }
        AlertDialog(
            onDismissRequest = { showRegenerateOptions = false },
            title = { Text("Wybierz dania do wymiany") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Wymienimy tylko zaznaczone dania i tylko wtedy, gdy znajdziemy inne przepisy w ich kategoriach. Zjedzone i zmienione składnikowo posiłki zostają bez zmian.")
                    replaceable.forEach { meal ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val checked = meal.id in selectedIds
                            val toggle = { selectedIds = if (checked) selectedIds - meal.id else selectedIds + meal.id }
                            Checkbox(checked = checked, onCheckedChange = { toggle() },
                                modifier = Modifier.testTag("planner_replace_${meal.id}"))
                            Text("${com.example.viewmodel.LocalFourMealPlanner.mealSlot(meal)}: ${meal.recipeTitle}",
                                modifier = Modifier.clickable { toggle() })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = marked.isNotEmpty() && !isLoading &&
                    selectedBreak == null && selectedDate.toString() !in closedDates, onClick = {
                    showRegenerateOptions = false
                    viewModel.regenerateMeals(selectedDate.toString(), marked, allowReplacementRepeats)
                }, modifier = Modifier.testTag("planner_confirm_regenerate")) { Text("Wymień zaznaczone") }
            },
            dismissButton = { TextButton(onClick = { showRegenerateOptions = false }) { Text("Anuluj") } }
        )
    }

    val weekDays = MealPlannerSupport.weekDays(selectedDate)
    val mealCategories = MealPlannerSupport.MEAL_CATEGORIES

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        viewModel.refreshCurrentDate()
    }
    val selectedDaySpec = weekDays[selectedDate.dayOfWeek.value - 1]

    val dayMeals = remember(mealPlans, selectedDayName) {
        mealPlans.filter { MealPlannerSupport.matchesDay(it.dayOfWeek, selectedDayName) }
    }

    val eatenMeals = com.example.viewmodel.MealQueueSupport.eaten(dayMeals, selectedDayName)
    val remainingMeals = com.example.viewmodel.MealQueueSupport.remaining(dayMeals, selectedDayName)
    var showEatenHistory by remember(selectedDayName) { mutableStateOf(false) }
    val satietyContext = LocalContext.current.applicationContext
    val satietyJournal = remember(satietyContext) { MealSatietyJournal(satietyContext) }
    val satietyScope = rememberCoroutineScope()
    var satietyNotes by remember { mutableStateOf<List<MealSatietyNote>?>(null) }
    var satietyLoadError by remember { mutableStateOf(false) }
    LaunchedEffect(satietyJournal) {
        try {
            satietyNotes = satietyJournal.read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            satietyLoadError = true
        }
    }
    var satietyMealId by rememberSaveable(selectedDayName) { mutableStateOf<Long?>(null) }
    var mealToConfirmEatenId by rememberSaveable(selectedDayName) { mutableStateOf<Long?>(null) }
    remainingMeals.firstOrNull { it.id == mealToConfirmEatenId }?.let { meal ->
        key(meal.id) {
            MealFinishConfirmation(
                mealTitle = meal.recipeTitle, date = selectedDate, today = today,
                onDismiss = { mealToConfirmEatenId = null },
                onSave = { time, done -> viewModel.markMealPlanCompletedAt(meal, selectedDate.toString(), time, done) }
            )
        }
    }

    var wholeCategoryToConfirm by rememberSaveable(selectedDayName) { mutableStateOf<String?>(null) }
    wholeCategoryToConfirm?.let { category ->
        val components = remainingMeals.filter { MealPlannerSupport.matchesMealCategory(it.mealType, category) }
        if (components.isNotEmpty()) {
            MealFinishConfirmation(
                mealTitle = "$category • cały posiłek", date = selectedDate, today = today,
                onDismiss = { wholeCategoryToConfirm = null },
                onSave = { time, done ->
                    viewModel.markWholeMealCompletedAt(components, selectedDayName, category, time, done)
                }
            )
        }
    }

    var savingSatiety by remember { mutableStateOf(false) }
    var satietySaveError by remember { mutableStateOf<String?>(null) }
    val eatenSatiety = remember(showEatenHistory, eatenMeals, recipes, recipeIngredients, selectedDayName, mealPlans, satietyNotes) {
        mutableStateOf<Map<Long, Triple<MealSatietyEstimate?, com.example.viewmodel.MealGlycemicContext.Result, SatietySummary>>>(emptyMap())
    }
    LaunchedEffect(eatenSatiety) {
        if (!showEatenHistory) return@LaunchedEffect
        eatenSatiety.value = withContext(Dispatchers.Default) {
            eatenMeals.associate { meal ->
                val recipe = recipes.firstOrNull { it.id == meal.recipeId }
                val rows = recipeIngredients.filter { it.recipeId == recipe?.id || it.recipeId == -meal.id }
                val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, rows)
                val ingredients = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, meal, rows)
                val personal = MealSatietySupport.priorSummary(meal, recipe, rows, mealPlans, satietyNotes.orEmpty())
                meal.id to Triple(estimateMealSatiety(nutrition), com.example.viewmodel.MealGlycemicContext.estimateForMeal(
                    ingredients, nutrition.carbs.takeUnless { nutrition.isPartial }, recipe, meal, rows), personal)
            }
        }
    }
    val eatenWholeEstimates = remember(showEatenHistory, dayMeals, eatenMeals, recipes, recipeIngredients, selectedDayName) {
        mutableStateOf<Map<Long, MealSatietyEstimate?>>(emptyMap())
    }
    LaunchedEffect(eatenWholeEstimates) {
        if (!showEatenHistory) return@LaunchedEffect
        eatenWholeEstimates.value = withContext(Dispatchers.Default) {
            eatenMeals.mapNotNull { meal ->
                val whole = MealSatietyClock.wholeMeal(meal, dayMeals, selectedDayName, System.currentTimeMillis())
                    ?: return@mapNotNull null
                if (whole.components.size <= 1 || whole.last.id != meal.id) return@mapNotNull null
                whole.last.id to estimateMealSatiety(whole.nutrition(recipes, recipeIngredients))
            }.toMap()
        }
    }
    var satietyNow by remember(showEatenHistory) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(showEatenHistory) {
        if (showEatenHistory) while (true) {
            satietyNow = System.currentTimeMillis()
            delay(60_000L - satietyNow % 60_000L)
        }
    }
    val clockForToday = selectedDate == today
    val lastWholeMeal = remember(clockForToday, today, mealPlans) {
        if (clockForToday) MealSatietyClock.wholeMealForToday(mealPlans, today, System.currentTimeMillis()) else null
    }
    val lastFinishedMeal = lastWholeMeal?.last
    val finishedClock = remember(lastWholeMeal, recipes, recipeIngredients) {
        mutableStateOf<Pair<MealPlanEntity, MealSatietyEstimate?>?>(null)
    }
    LaunchedEffect(finishedClock) {
        val whole = lastWholeMeal ?: return@LaunchedEffect
        finishedClock.value = withContext(Dispatchers.Default) {
            whole.last to estimateMealSatiety(whole.nutrition(recipes, recipeIngredients))
        }
    }
    val nextSatietyMeal = remainingMeals.firstOrNull()
    val nextSatietyState = remember(nextSatietyMeal, recipes, recipeIngredients, mealPlans, satietyNotes) {
        mutableStateOf(SatietySummary(0, null))
    }
    LaunchedEffect(nextSatietyState) {
        val meal = nextSatietyMeal ?: return@LaunchedEffect
        val notes = satietyNotes?.takeIf { it.any { note -> note.comparable != null } } ?: return@LaunchedEffect
        nextSatietyState.value = withContext(Dispatchers.Default) {
            MealSatietySupport.priorSummary(meal, recipes.firstOrNull { it.id == meal.recipeId },
                recipeIngredients, mealPlans, notes)
        }
    }

    var showEmptySlots by remember(selectedDayName) { mutableStateOf(false) }
    var actionFeedback by remember { mutableIntStateOf(0) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var cookingRecipe by remember { mutableStateOf<RecipeEntity?>(null) }
    var cookingMeal by remember { mutableStateOf<MealPlanEntity?>(null) }
    val dragController = remember(viewModel, currentDate) {
        MealDragController { meal, date ->
            viewModel.moveMealPlan(meal, date, onResult = { saved, error ->
                actionError = error
                if (saved) selectedDayName = date
            })
        }
    }
    DisposableEffect(dragController) { onDispose { dragController.cancel() } }
    val plannerListState = rememberLazyListState()
    val reducedMotion = com.example.ui.components.LocalReducedMangoMotion.current
    val clockEstimate = finishedClock.value?.second
    val clockFinishedAt = lastFinishedMeal?.completedAtMillis
    val personalDay = remember(lastFinishedMeal, recipes, recipeIngredients, mealPlans, satietyNotes) {
        mutableStateOf<SatietySummary?>(null)
    }
    LaunchedEffect(personalDay) {
        val source = lastFinishedMeal ?: return@LaunchedEffect
        if (lastWholeMeal?.components?.size != 1) return@LaunchedEffect
        val notes = satietyNotes?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        personalDay.value = withContext(Dispatchers.Default) {
            MealSatietySupport.priorSummary(source, recipes.firstOrNull { it.id == source.recipeId },
                recipeIngredients, mealPlans, notes)
        }
    }
    val clockNow = if (clockFinishedAt != null && clockEstimate != null) {
        rememberMealSatietyNow(clockFinishedAt, clockEstimate)
    } else null
    val renderSatietyClock: @Composable (Boolean) -> Unit = { inHeader ->
        val source = lastFinishedMeal
        val hintTag = if (inHeader) "meal_satiety_day_hint" else "meal_satiety_inline_hint"
        when {
            source != null && clockFinishedAt != null && clockEstimate != null && clockNow != null ->
                key(source.id) {
                    MealSatietyClockBadgeFace(lastWholeMeal?.title ?: source.mealType, clockFinishedAt, clockEstimate, clockNow,
                        java.time.ZoneId.systemDefault(), reducedMotion,
                        testTag = if (inHeader) "meal_satiety_day_clock" else "meal_satiety_inline_clock",
                        showNextMealTime = !inHeader && nextSatietyMeal != null)
                }
            source != null && finishedClock.value == null ->
                MealSatietyClockHint("Obliczam szacunek sytości…", hintTag)
            source != null ->
                MealSatietyClockHint("Sytość: brak danych o porcji", hintTag)
            eatenMeals.isNotEmpty() ->
                MealSatietyClockHint("Sytość: czeka na zakończenie całego posiłku lub jego godzinę", hintTag)
            else ->
                MealSatietyClockHint("Zegar ruszy po zapisaniu posiłku jako zjedzony", hintTag)
        }
    }
    val inlineSatietyClock: @Composable () -> Unit = { renderSatietyClock(false) }
    val renderedMeals = rememberMealQueueMotion(remainingMeals, selectedDayName)
    var motionFeedback by remember(selectedDayName) { mutableIntStateOf(0) }
    var motionMessage by remember(selectedDayName) { mutableStateOf("Zapisano posiłek") }
    LaunchedEffect(viewModel, selectedDayName, reducedMotion) {
        viewModel.mealMotionEvents.collect { event ->
            if (event.undo || event.date == selectedDayName) {
                motionMessage = if (event.undo) "Cofnięto zmianę" else if (event.completed == true) "Zapisano jako zjedzone" else "Posiłek wrócił do zaplanowanych"
                motionFeedback++
            }
        }
    }
    val displayedCategories = mealCategories.filter { category ->
        category.canonicalName in com.example.viewmodel.LocalFourMealPlanner.SLOTS ||
            showEmptySlots || dayMeals.any { MealPlannerSupport.matchesMealCategory(it.mealType, category.canonicalName) }
    }
    var lastPlannerDay by rememberSaveable { mutableStateOf(selectedDayName) }
    LaunchedEffect(selectedDayName) {
        if (lastPlannerDay != selectedDayName) {
            lastPlannerDay = selectedDayName
            plannerListState.scrollToItem(0)
        }
    }
    // Room loads the diary asynchronously. Existing completed entries must not
    // scroll the balance card offscreen merely because the first emission arrives.
    // Advance only when an already visible planned row becomes eaten.
    val remainingMealIds = remember(remainingMeals) { remainingMeals.map { it.id }.toSet() }
    val eatenMealIds = remember(eatenMeals) { eatenMeals.map { it.id }.toSet() }
    var previousRemainingMealIds by remember(selectedDayName) { mutableStateOf(remainingMealIds) }
    LaunchedEffect(selectedDayName, remainingMealIds, eatenMealIds) {
        val advance = com.example.viewmodel.MealQueueSupport.shouldAdvanceAfterCompletion(
            previousRemainingMealIds, eatenMealIds)
        previousRemainingMealIds = remainingMealIds
        if (advance) {
            if (!reducedMotion) androidx.compose.animation.core.Animatable(0f).animateTo(1f, androidx.compose.animation.core.tween(230))
            androidx.compose.runtime.withFrameNanos { }
            val nextCategory = remainingMeals.firstOrNull()?.mealType
            val categoryIndex = displayedCategories.indexOfFirst {
                MealPlannerSupport.matchesMealCategory(nextCategory.orEmpty(), it.canonicalName)
            }
            // The countdown is in the next meal's header; use the queue header only with no next meal.
            val target = if (categoryIndex < 0) 1
                else 2 + categoryIndex
            val index = target.coerceAtMost((plannerListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            if (reducedMotion) plannerListState.scrollToItem(index) else plannerListState.animateScrollToItem(index)
        }
    }

    // Dialog states
    var mealToChangeRecipe by remember { mutableStateOf<MealPlanEntity?>(null) }
    var slotToAddRecipe by remember { mutableStateOf<MealCategorySpec?>(null) }
    var slotToAddProduct by remember { mutableStateOf<MealCategorySpec?>(null) }

    var mealToMove by remember { mutableStateOf<MealPlanEntity?>(null) }
    var targetMoveDay by remember { mutableStateOf("Poniedziałek") }
    var targetMoveCategory by remember { mutableStateOf("Obiad") }

    var mealForInstructions by remember { mutableStateOf<MealPlanEntity?>(null) }

    var mealToEditServings by remember { mutableStateOf<MealPlanEntity?>(null) }
    var customServingsText by remember { mutableStateOf("1") }

    // Ingredient swap dialog state
    var showSwapDialog by remember { mutableStateOf(false) }
    var ingredientToSwap by remember { mutableStateOf("") }
    var mealForIngredientSwap by remember { mutableStateOf<MealPlanEntity?>(null) }
    var swapSaving by remember { mutableStateOf(false) }
    var swapError by remember { mutableStateOf<String?>(null) }
    var returnFromQuickRepair by remember { mutableStateOf<((MealRepairSelection?) -> Unit)?>(null) }
    fun openIngredientSwap(meal: MealPlanEntity, line: String, onReturn: ((MealRepairSelection?) -> Unit)? = null) {
        mealForIngredientSwap = meal
        ingredientToSwap = line
        returnFromQuickRepair = onReturn
        swapError = null
        showSwapDialog = true
    }
    fun closeIngredientSwap(selection: MealRepairSelection? = null) {
        showSwapDialog = false
        val onReturn = returnFromQuickRepair
        returnFromQuickRepair = null
        onReturn?.invoke(selection)
    }

    var showOwnMeal by remember(selectedDate) { mutableStateOf(false) }
    var showDayRebalance by remember(selectedDate) { mutableStateOf(false) }
    var rebalanceRevision by remember(selectedDate) { mutableIntStateOf(0) }
    val ownMealAllowed = selectedDate <= today && selectedDate.toString() !in closedDates
    val canRebalanceDay = selectedDate == today && selectedBreak == null && selectedDate.toString() !in closedDates
    if (showOwnMeal) {
        OutsidePlanMealSheet(
            categories = MealPlannerSupport.MEAL_CATEGORIES,
            onDismiss = { showOwnMeal = false },
            onSave = { slot, title, kcal, protein, carbs, fat, done ->
                viewModel.addEatenOutsidePlan(selectedDate, slot, title, kcal, protein, carbs, fat) { error ->
                    done(error)
                    if (error == null) {
                        showOwnMeal = false
                        if (canRebalanceDay) showDayRebalance = true
                    }
                }
            },
        )
    }
    if (showDayRebalance) {
        val scope = rememberCoroutineScope()
        var snapshot by remember { mutableStateOf<DayMealRebalanceWorkflow.Day?>(null) }
        var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
        var preview by remember { mutableStateOf<DayMealRebalance.Preview?>(null) }
        var loading by remember { mutableStateOf(true) }
        var saving by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(selectedDate, rebalanceRevision) {
            loading = true
            try {
                val data = viewModel.loadDayRebalance(selectedDate)
                snapshot = data
                selectedIds = data.eligible.map { it.meal.id }.toSet()
                message = when {
                    data.goal == null -> "Najpierw ustaw dzienny cel kalorii w profilu."
                    !data.before.kcal.isFinite() -> "Brakuje danych o kaloriach. Uzupełnij je przed dopasowaniem porcji."
                    data.eligible.isEmpty() -> "Nie ma już zaplanowanych posiłków do dopasowania."
                    else -> message
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { snapshot = null; message = e.message ?: "Nie udało się odczytać jadłospisu." }
            finally { loading = false }
        }
        val data = snapshot
        val invalid = data == null || data.goal == null || !data.before.kcal.isFinite()
        DayMealRebalanceSheet(
            meals = if (invalid) emptyList() else data?.eligible.orEmpty().map {
                DayMealRebalanceUiMeal(it.meal.id, it.meal.mealType, it.meal.recipeTitle, it.meal.servings, it.nutrition, it.ingredients)
            },
            before = data?.before?.takeIf { it.kcal.isFinite() }, goal = data?.goal,
            preview = preview, selectedIds = selectedIds,
            onSelectionChange = { selectedIds = it; preview = null; message = null },
            onPreview = {
                if (!loading && data != null) {
                    val selection = selectedIds
                    loading = true
                    message = null
                    scope.launch {
                        try {
                            preview = withContext(Dispatchers.Default) { data.preview(selection) }
                            if (preview == null) message = "Nie ma sensownej zmiany dla tego wyboru. Porcje zostają bez zmian."
                        } finally { loading = false }
                    }
                }
            },
            onSave = {
                val proposed = preview
                if (!saving && data != null && proposed != null) {
                    saving = true
                    viewModel.saveDayRebalance(data, selectedIds, proposed) { error ->
                        saving = false
                        if (error == null) showDayRebalance = false
                        else { preview = null; message = error; rebalanceRevision++ }
                    }
                }
            },
            onDismiss = { showDayRebalance = false },
            loading = loading, saving = saving, message = message,
        )
    }
    var showQuickAdd by rememberSaveable { mutableStateOf(false) }
    var quickAddProduct by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openQuickAdd) {
        if (openQuickAdd) {
            selectedDayName = currentDate
            quickAddProduct = false
            showQuickAdd = true
            onQuickAddOpened()
        }
    }
    if (showQuickAdd) {
        AlertDialog(
            onDismissRequest = { showQuickAdd = false },
            title = { Text("Dodaj posiłek", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Wybierz porę dnia i sposób dodawania.")
                    if (ownMealAllowed) TextButton(onClick = { showQuickAdd = false; showOwnMeal = true },
                        modifier = Modifier.testTag("planner_add_eaten_outside_plan")) { Text("Dodaj zjedzony posiłek spoza planu") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !quickAddProduct, onClick = { quickAddProduct = false }, label = { Text("Przepis") })
                        FilterChip(selected = quickAddProduct, onClick = { quickAddProduct = true }, label = { Text("Produkt") })
                    }
                    mealCategories.forEach { category ->
                        OutlinedButton(onClick = {
                            if (quickAddProduct) slotToAddProduct = category else slotToAddRecipe = category
                            showQuickAdd = false
                        }, modifier = Modifier.fillMaxWidth().testTag("quick_add_slot_${category.canonicalName}")) {
                            Text(category.canonicalName)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showQuickAdd = false }) { Text("Anuluj") } }
        )
    }
    Scaffold(
        floatingActionButton = {
            SmallFloatingActionButton(
                onClick = { showQuickAdd = true },
                containerColor = JuicyOrange,
                contentColor = MangoButtonInk,
                modifier = Modifier.testTag("fresh_mango_quick_add")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Szybko dodaj posiłek")
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FitMangoAssetIcon(com.example.R.drawable.fit_mango_3d_meals, modifier = Modifier.size(36.dp).testTag("mango_meals_art"))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Jadłospis", fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                            Text(selectedDaySpec.displayWithDate, fontSize = 11.sp,
                                color = GoldAccent)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showAiPlanOptions = true }) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = "Uzupełnij brakujące posiłki z moich przepisów",
                            tint = GoldAccent
                        )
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
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = refreshing,
            onRefresh = { viewModel.refreshCurrentDate(); viewModel.healthConnect.sync(force = true) }, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SuccessFeedback(actionFeedback)
            SuccessFeedback(motionFeedback, motionMessage, tag = "meal_status_feedback")
            actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            com.example.ui.components.LegacyPlanRepairCard(mealPlans, viewModel) { selectedDayName = it }

            Column(Modifier.swipePlannerDays(selectedDayName) { selectedDayName = it }.testTag("planner_day_gesture")) {
                com.example.ui.components.PlanDateSelector(selectedDayName, { selectedDayName = it }, "planner_date", showDays = false)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                weekDays.forEach { daySpec ->
                    val dayDate = MealPlannerSupport.dateForDay(daySpec.canonicalName, selectedDate)!!.toString()
                    val isSelected = selectedDayName == dayDate
                    val mealsForDate = mealPlans.filter { MealPlannerSupport.matchesDay(it.dayOfWeek, dayDate) }
                    val plannedCount = com.example.viewmodel.MealQueueSupport.remaining(mealsForDate, dayDate).size
                    val eatenCount = com.example.viewmodel.MealQueueSupport.eaten(mealsForDate, dayDate).size
                    val progress = (eatenCount.toFloat() / mealsForDate.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val isToday = dayDate == currentDate
                    val dropTarget = dragController.target() == dayDate
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .border(if (isToday || dropTarget) 1.5.dp else 0.dp,
                                if (dropTarget) LeafGreen else if (isToday) MangoYellow else Color.Transparent, RoundedCornerShape(18.dp))
                            .background(if (dropTarget) LeafGreen.copy(alpha = .2f) else if (isSelected) MutedSurface2 else Color.Transparent)
                            .onGloballyPositioned { dragController.register(dayDate, it.boundsInRoot(),
                                selectedDate.minusDays(selectedDate.dayOfWeek.value - 1L).toString()) }
                            .semantics {
                                selected = isSelected
                                contentDescription = "$dayDate, zaplanowane: $plannedCount, zjedzone: $eatenCount"
                            }
                            .clickable { selectedDayName = dayDate }
                            .testTag("planner_day_${daySpec.canonicalName}")
                            .padding(horizontal = 5.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = daySpec.shortLetter,
                            fontSize = 11.sp,
                            color = if (isSelected) MangoYellow else Color.Gray,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) JuicyOrange else Color.Transparent)
                                .border(2.dp, if (progress >= 1f && mealsForDate.isNotEmpty()) LeafGreen else if (eatenCount > 0) LeafGreen.copy(alpha = .55f) else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = daySpec.dayNumber.toString(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (isSelected) MangoButtonInk else GoldAccent
                            )
                        }
                        Row(Modifier.height(12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (plannedCount > 0) Box(Modifier.size(5.dp).clip(CircleShape).background(JuicyOrange))
                            if (eatenCount > 0) androidx.compose.material3.Icon(Icons.Default.CheckCircle, null, tint = LeafGreen, modifier = Modifier.size(11.dp))
                        }
                    }
                }
            }

            // The day clock stays above the scrollable meal list, even when there is no next card.
            if (clockForToday && (eatenMeals.isNotEmpty() || lastFinishedMeal != null)) {
                Row(Modifier.fillMaxWidth().testTag("meal_satiety_day_status"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        renderSatietyClock(true)
                        val summary = personalDay.value
                        val observed = summary?.observedRange
                        if (clockFinishedAt != null && summary != null && observed != null) {
                            Text("Z Twoich zapisów (${summary.exactCount}): ok. ${MealSatietyClock.window(clockFinishedAt, observed, java.time.ZoneId.systemDefault())}",
                                modifier = Modifier.testTag("meal_satiety_personal_day_window"),
                                style = MaterialTheme.typography.bodySmall)
                        } else if (clockFinishedAt != null && clockEstimate != null && clockNow != null &&
                            (MealSatietyClock.upperLimitMinutesLeft(clockFinishedAt, clockEstimate, clockNow) ?: 0) > 0) {
                            Text("Głód może wrócić ok. ${MealSatietyClock.window(clockFinishedAt, clockEstimate, java.time.ZoneId.systemDefault())}",
                                modifier = Modifier.testTag("meal_satiety_day_hunger_window"),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (eatenMeals.isNotEmpty()) {
                        TextButton(onClick = { showEatenHistory = true }, modifier = Modifier.testTag("meal_satiety_day_details")) {
                            Text(if (lastFinishedMeal == null) "Ustaw godzinę" else "Szczegóły")
                        }
                    }
                }
            }

            // Daily summary header + AI generate button
            val dailyNutrition by key(selectedDayName) {
                produceState<ScaledMealNutrition?>(null, dayMeals, recipes, recipeIngredients) {
                    value = withContext(Dispatchers.Default) {
                        IngredientSubstitutionSupport.totalMealNutrition(dayMeals, recipes, recipeIngredients)
                    }
                }
            }


            val eatenNutrition by key(selectedDayName) {
                produceState<ScaledMealNutrition?>(null, eatenMeals, recipes, recipeIngredients) {
                    value = withContext(Dispatchers.Default) {
                        IngredientSubstitutionSupport.totalMealNutrition(eatenMeals, recipes, recipeIngredients)
                    }
                }
            }

            if (isLoading) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("planner_generation_progress"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (isSavingPlan) "Zapisuję jadłospis…" else "Dobieram potrawy…",
                            style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = OrangeInk, trackColor = WarmBrown)
                    }
                    if (!isSavingPlan) TextButton(onClick = viewModel::cancelMealPlanGeneration) { Text("Anuluj") }
                }
            }

            // Keep the result visible even if the balance card has scrolled out of view.
            (mealPlanError ?: mealPlanNotice)?.takeUnless { isLoading }?.let { notice ->
                Card(Modifier.fillMaxWidth().testTag("planner_rotation_notice"),
                    colors = CardDefaults.cardColors(containerColor = MutedSurface1)) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(notice, Modifier.weight(1f).heightIn(max = 96.dp).verticalScroll(rememberScrollState())
                            .semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (mealPlanError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton(onClick = viewModel::dismissMealPlanNotice) {
                            Icon(Icons.Outlined.Close, contentDescription = "Zamknij informację o generowaniu")
                        }
                    }
                }
            }

            // All 5 meal categories (Śniadanie, II śniadanie, Obiad, Przekąska, Kolacja)
            var dragPreview by remember { mutableFloatStateOf(0f) }
            val previewOffset by animateFloatAsState(
                targetValue = if (reducedMotion) 0f else dragPreview,
                animationSpec = tween(durationMillis = if (reducedMotion) 0 else 170),
                label = "meal_day_drag_preview"
            )
            LazyColumn(
                state = plannerListState,
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .mangoDayChange(selectedDate.toEpochDay())
                    .graphicsLayer { translationX = previewOffset }
                    .pointerInput(selectedDate, reducedMotion) {
                        var horizontalDistance = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { horizontalDistance = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                horizontalDistance += dragAmount
                                if (!reducedMotion) dragPreview = (horizontalDistance * 0.22f).coerceIn(-48f, 48f)
                                change.consume()
                            },
                            onDragEnd = {
                                if (abs(horizontalDistance) > 75.dp.toPx()) {
                                    val nextDate = selectedDate.plusDays(
                                        if (horizontalDistance < 0f) 1 else -1
                                    )
                                    selectedDayName = nextDate.toString()
                                }
                                horizontalDistance = 0f
                                dragPreview = 0f
                            },
                            onDragCancel = {
                                horizontalDistance = 0f
                                dragPreview = 0f
                            }
                        )
                    }
                    .testTag("meal_plan_lazy_column"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 104.dp)
            ) {
                item("daily_balance") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("planner_compact_daily_balance"),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MutedSurface1)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Bilans dnia", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${eatenMeals.size} zjedzone • ${remainingMeals.size} do zjedzenia",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(onClick = { showAiPlanOptions = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = JuicyOrange, contentColor = MangoButtonInk),
                                        shape = RoundedCornerShape(14.dp), modifier = Modifier.testTag("planner_generate_local")) {
                                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Generuj", fontWeight = FontWeight.Bold)
                                    }
                                }
                                val target = (profile?.targetCalories ?: 2000).coerceAtLeast(1)
                                val consumed = if (eatenMeals.isEmpty()) 0 else eatenNutrition?.calories
                                if (selectedBreak != null) {
                                    com.example.ui.components.DietBreakStatus(selectedBreak, selectedDate)
                                    Text("Posiłki możesz nadal zapisywać. Cel kalorii i makro są wstrzymane.",
                                        style = MaterialTheme.typography.bodySmall)
                                } else {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column { Text(consumed?.let { "$it kcal" } ?: "…", fontWeight = FontWeight.Bold, color = LeafGreen)
                                        Text("Zjedzone", style = MaterialTheme.typography.labelSmall) }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("${target} kcal", fontWeight = FontWeight.Bold)
                                        Text("Cel", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(consumed?.let { "${(target - it).coerceAtLeast(0)} kcal" } ?: "…", fontWeight = FontWeight.Bold, color = JuicyOrange)
                                        Text("Pozostało", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                LinearProgressIndicator(progress = { ((consumed ?: 0).toFloat() / target).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                                    color = LeafGreen, trackColor = MaterialTheme.colorScheme.surface)
                                }
                                if (canRebalanceDay && remainingMeals.isNotEmpty()) {
                                    TextButton(onClick = { showDayRebalance = true },
                                        modifier = Modifier.testTag("planner_rebalance_day")) { Text("Przelicz dzień") }
                                }
                                if (dayMeals.isNotEmpty()) {
                                    dailyNutrition?.let { AnimatedMealNutrition(it, "daily_nutrition_summary", prefix = "W planie: ") }
                                        ?: Text("Przeliczam bilans…", modifier = Modifier.testTag("daily_nutrition_summary"),
                                            style = MaterialTheme.typography.bodySmall)
                                } else Text("Wybierz przepisy z bazy lub wygeneruj plan na dzień.", modifier = Modifier.testTag("daily_nutrition_summary"),
                                    style = MaterialTheme.typography.bodySmall)
                                // Read current saved meal/ingredient data only; historical diary
                                // snapshots must not be recalculated from later recipe edits.
                                if (selectedDate == today && selectedBreak == null) {
                                    com.example.ui.components.DailyDietQualityAssistant(
                                        date = today, meals = dayMeals, recipes = recipes,
                                        ingredients = recipeIngredients, targetProtein = profile?.targetProtein,
                                        paused = false)
                                }
                            }
                        }

                        if (upcomingBreak != null && selectedBreak == null) {
                            com.example.ui.components.DietBreakStatus(upcomingBreak, today)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { managingBreak = true },
                                modifier = Modifier.weight(1f).testTag("diet_break_manage"),
                                contentPadding = PaddingValues(horizontal = 4.dp)) {
                                Text(if (upcomingBreak == null) "Zaplanuj przerwę od diety" else "Zarządzaj przerwą od diety",
                                    fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                            if (onShopping != null) TextButton(onClick = onShopping,
                                modifier = Modifier.weight(1f).testTag("meal_plan_shopping"),
                                contentPadding = PaddingValues(horizontal = 4.dp)) {
                                Text("🛒 Lista zakupów", fontSize = 12.sp)
                            }
                        }
                        if (selectedDate == today && onEffects != null &&
                            com.example.viewmodel.ReductionPhaseSupport.eligibleBreak(reductionPhases, dietBreaks, today) != null) {
                            OutlinedButton(onClick = onEffects, modifier = Modifier.fillMaxWidth().testTag("meal_plan_new_reduction")) {
                                Text(if (profile?.goal == "Rekompozycja") "Rozpocznij nowy etap rekompozycji" else "Rozpocznij nowy etap redukcji")
                            }
                        }
                    }
                }
                item("meal_queue_heading") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (clockForToday && nextSatietyMeal == null && (eatenMeals.isNotEmpty() || lastFinishedMeal != null)) {
                            val clock = finishedClock.value
                            val finishedAt = clock?.first?.completedAtMillis
                            val estimate = clock?.second
                            if (clock != null && finishedAt != null && estimate != null) {
                                MealSatietyClockFace(lastWholeMeal?.title ?: clock.first.mealType, finishedAt, estimate,
                                    clockNow ?: System.currentTimeMillis(), java.time.ZoneId.systemDefault(), reducedMotion)
                            } else inlineSatietyClock()
                        }
                        if (remainingMeals.isEmpty() && eatenMeals.isNotEmpty()) {
                            Card(Modifier.fillMaxWidth().testTag("meal_completed_day_summary"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = LeafGreen)
                                        Text("Wszystkie zaplanowane posiłki zjedzone",
                                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    }
                                    dailyNutrition?.let { AnimatedMealNutrition(it, "completed_day_nutrition", prefix = "Bilans dnia: ") }
                                        ?: Text("Przeliczam bilans…", modifier = Modifier.testTag("completed_day_nutrition"),
                                            style = MaterialTheme.typography.bodySmall)
                                    Text("Zjedzone posiłki: ${eatenMeals.size} • możesz dodać kolejny posiłek.",
                                        style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { showEatenHistory = true }, modifier = Modifier.testTag("show_eaten_history")) {
                                        Text("Zobacz zjedzone (${eatenMeals.size})")
                                    }
                                }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Do zjedzenia: ${remainingMeals.size}", modifier = Modifier.weight(1f))
                                if (eatenMeals.isNotEmpty()) TextButton(onClick = { showEatenHistory = true },
                                    modifier = Modifier.testTag("show_eaten_history")) { Text("Zjedzone (${eatenMeals.size})") }
                            }
                        }
                    }
                }
                items(displayedCategories, key = { it.canonicalName }) { categorySpec ->
                    val mealsInCategory = renderedMeals.filter {
                        MealPlannerSupport.matchesMealCategory(it.mealType, categorySpec.canonicalName)
                    }

                    MealCategorySection(
                        categorySpec = categorySpec,
                        meals = mealsInCategory,
                        activeMealIds = remainingMeals.map { it.id }.toSet(),
                        nextMealId = nextSatietyMeal?.id,
                        nextMealSatiety = nextSatietyState.value,
                        satietyClock = if (clockForToday &&
                            (nextSatietyMeal?.let { MealPlannerSupport.matchesMealCategory(it.mealType, categorySpec.canonicalName) }
                                ?: (eatenMeals.isEmpty() && categorySpec.canonicalName == "Śniadanie")))
                            inlineSatietyClock else null,
                        recipes = recipes,
                        recipeIngredients = recipeIngredients,
                        onAddRecipeToSlot = {
                            slotToAddRecipe = categorySpec
                        },
                        onAddProductToSlot = { slotToAddProduct = categorySpec },
                        onFinishWholeSlot = { wholeCategoryToConfirm = categorySpec.canonicalName },
                        onDecreaseServings = { meal ->
                            val current = meal.servings
                            val next = if (abs(current - current.roundToInt()) < 0.01f && current >= 2f) {
                                current - 1f
                            } else {
                                (current - 0.5f).coerceAtLeast(0.5f)
                            }
                            viewModel.updateMealPlanServings(meal, next)
                        },
                        onIncreaseServings = { meal ->
                            val current = meal.servings
                            val next = if (abs(current - current.roundToInt()) < 0.01f) {
                                current + 1f
                            } else {
                                current + 0.5f
                            }
                            viewModel.updateMealPlanServings(meal, next)
                        },
                        onEditServingsClick = { meal ->
                            customServingsText = MealPlannerSupport.formatServingInput(meal.servings)
                            mealToEditServings = meal
                        },
                        onLightenRecipe = onLightenRecipe,
                        onSwapIngredientClick = { meal, line -> openIngredientSwap(meal, line) },
                        onQuickRepairDatabase = { meal, line, onReturn -> openIngredientSwap(meal, line, onReturn) },
                        onViewInstructionsClick = { meal ->
                            mealForInstructions = meal
                        },
                        onChangeRecipeClick = { meal ->
                            mealToChangeRecipe = meal
                        },
                        onMoveMealClick = { meal ->
                            targetMoveDay = MealPlannerSupport.normalizeDayOfWeek(meal.dayOfWeek)
                            targetMoveCategory = MealPlannerSupport.normalizeMealType(meal.mealType)
                            mealToMove = meal
                        },
                        onRemoveMealClick = { meal ->
                            viewModel.deleteMealPlan(meal)
                        },
                        onToggleEatenClick = { meal ->
                            // Animated rows can lag behind Room. Only the active queue may open
                            // confirmation; history owns undoing completion.
                            if (remainingMeals.any { it.id == meal.id }) mealToConfirmEatenId = meal.id
                        },
                        onIngredientQuantityChange = { meal, ingredient, quantity -> viewModel.editMealIngredientQuantity(meal, ingredient, quantity) },
                        viewModel = viewModel,
                        dragController = dragController
                    )
                }
                item { TextButton(onClick = { showEmptySlots = !showEmptySlots }, modifier = Modifier.testTag("show_other_meal_slots")) { Text(if (showEmptySlots) "Ukryj dodatkowe pory" else "Pokaż dodatkowe pory posiłków") } }
                item("training_week_meals") {
                    TrainingWeekMealsCard(
                        selectedDate = selectedDate, today = today, plans = sportData.plans,
                        recipes = recipes, meals = mealPlans, shopping = shoppingItems,
                        finishedByDate = finishedWorkouts, targetCalories = profile?.targetCalories,
                        closedDates = closedDates + com.example.viewmodel.DietBreak.pausedDays(
                            dietBreaks, com.example.viewmodel.TrainingWeekMeals.monday(selectedDate), 7).map { it.toString() },
                        onSave = viewModel::saveTrainingWeekMeals,
                    )
                }
                item("planner_tools") {
                    var toolsExpanded by rememberSaveable { mutableStateOf(false) }
                    Surface(color = MutedSurface1, shape = RoundedCornerShape(14.dp), tonalElevation = 0.dp) {
                        Column(Modifier.fillMaxWidth().mangoExpand()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { toolsExpanded = !toolsExpanded }.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = JuicyOrange)
                                Spacer(Modifier.width(10.dp))
                                Text("Narzędzia", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(if (toolsExpanded) "Zwiń" else "Rozwiń", color = LeafGreen)
                            }
                            AnimatedVisibility(
                                visible = toolsExpanded,
                                enter = fadeIn(tween(180)) + expandVertically(tween(240)),
                                exit = fadeOut(tween(120)) + shrinkVertically(tween(200))
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    com.example.ui.components.ChangeHistoryCard(viewModel)
                                    OutlinedButton(onClick = { showMealRepairBatch = true },
                                        modifier = Modifier.fillMaxWidth().testTag("open_meal_repair_batch")) { Text("Uzupełnij cały jadłospis") }
                                    com.example.ui.components.NutritionAttentionCard(viewModel)
                                    com.example.ui.components.SavedMealSetsCard(viewModel, selectedDayName)
                                    com.example.ui.components.QuickMealsCard(viewModel, selectedDayName)
                                }
                            }
                        }
                    }
                }
            }
        }
        MealDragOverlay(dragController)
        // Feedback overlays the bottom instead of moving the date bar and ingredient list.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 70.dp)) {
            MealUndoCard(viewModel)
        }
        }
    }
    cookingRecipe?.let { recipe ->
        // Read the latest persisted meal so the cooking screen reflects edits immediately.
        val meal = cookingMeal?.let { selected -> mealPlans.find { it.id == selected.id } ?: selected }
        val resolved = if (meal != null)
            IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, meal, recipeIngredients)
            else emptyList()
        val cookingIngredients = if (meal != null)
            com.example.viewmodel.CookingIngredientsSupport.fromMeal(resolved)
            else com.example.viewmodel.CookingIngredientsSupport.fromRecipe(recipe, recipeIngredients)
        CookingDialog(
            recipe = recipe,
            ingredients = cookingIngredients,
            initialServings = meal?.servings ?: 1f,
            sessionKey = "meal_${meal?.id ?: recipe.id}",
            portionLabel = if (meal != null) "Ilości łącznie: ${MealPlannerSupport.formatQuantityNumber(meal.servings)} porcji"
                else "Ilości dla całego przepisu",
            syncWithMealPlan = meal != null,
            onServingsChange = { value ->
                if (meal != null && kotlin.math.abs(value - meal.servings) > 0.001f)
                    viewModel.updateMealPlanServings(meal, value)
            },
            onIngredientQuantityChange = { ingredientId, quantity ->
                if (meal != null) {
                    val index = ingredientId.toIntOrNull()
                    val ingredient = index?.let { resolved.getOrNull(it) }
                    if (ingredient != null) {
                        val unit = ingredient.unit.lowercase()
                        val amount = when (unit) {
                            "kg", "l" -> quantity * 1000f
                            else -> quantity
                        }
                        viewModel.editMealIngredientQuantity(meal, ingredient, amount)
                    }
                }
            },
            replacementPicker = { ingredient, dismiss, apply ->
                com.example.ui.components.CookingReplacementEditor(
                    viewModel, recipe.title, ingredient, dismiss, apply,
                    persistInMeal = if (meal == null) null else { product, amount, unit, done ->
                        val target = ingredient.id.toIntOrNull()?.let { resolved.getOrNull(it) }
                        val currentMeal = mealPlans.find { it.id == meal.id && it.recipeId == meal.recipeId }
                        val targetKey = target?.let { IngredientSubstitutionSupport.normalizeIngredientKey(it.originalIngredientName) }
                        if (currentMeal == null || target == null || targetKey == null) {
                            done(false, "Składnik lub posiłek nie jest już dostępny.")
                        } else if (resolved.count {
                            IngredientSubstitutionSupport.normalizeIngredientKey(it.originalIngredientName) == targetKey
                        } > 1) {
                            done(false, "W posiłku są składniki o tej samej nazwie. Sprawdź je w jadłospisie.")
                        } else viewModel.replaceIngredientInMealPlan(
                            meal = currentMeal,
                            originalIngredientRaw = target.originalIngredientName,
                            candidate = product,
                            enteredQuantity = amount,
                            enteredUnit = unit,
                            alsoSaveToOriginalRecipe = false,
                            onResult = done,
                        )
                    },
                )
            },
            onDismiss = { cookingRecipe = null; cookingMeal = null }
        )
    }

    if (showEatenHistory) com.example.ui.components.MangoEditSheet(onDismissRequest = { showEatenHistory = false },
        title = { Text("Zjedzone posiłki") }, text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (satietyLoadError) Text("Nie udało się odczytać obserwacji sytości.")
                eatenMeals.forEach { meal ->
                    val components = MealSatietyClock.componentsOf(meal, dayMeals, selectedDayName)
                    val grouped = components.size > 1
                    val whole = if (grouped) MealSatietyClock.wholeMeal(meal, dayMeals, selectedDayName, satietyNow) else null
                    val isWholeEnd = whole?.last?.id == meal.id
                    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                        Text("${meal.mealType} • ${meal.recipeTitle}")
                        Text("${MealPlannerSupport.formatServingsLabel(meal.servings)} • ${meal.calories} kcal")
                        TextButton(onClick = { viewModel.toggleMealPlanCompleted(meal) }, modifier = Modifier.testTag("restore_eaten_${meal.id}")) { Text("Cofnij zjedzenie") }
                        val satiety = eatenSatiety.value[meal.id].takeUnless { grouped }
                        if (isWholeEnd) {
                            Text("Sytość całego posiłku: ${whole?.title}", fontWeight = FontWeight.Bold)
                            MealSatietyEstimateLine(eatenWholeEstimates.value[meal.id], Modifier.padding(top = 4.dp))
                        } else if (grouped && whole == null) {
                            Text("Sytość po zakończeniu wszystkich części posiłku.", style = MaterialTheme.typography.bodySmall)
                        }
                        if (satiety != null) {
                            val finished = meal.completedAtMillis
                            val observed = satiety.third.observedRange
                            if (finished != null && observed != null) {
                                Text("Z Twoich zapisów (${satiety.third.exactCount}): głód może wrócić ok. ${MealSatietyClock.window(finished, observed, java.time.ZoneId.systemDefault())}",
                                    modifier = Modifier.testTag("meal_satiety_personal_eaten_window"),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                            MealSatietyEstimateLine(satiety.first, Modifier.padding(top = 4.dp), satiety.second)
                        }
                        androidx.compose.runtime.key(meal.id) {
                            com.example.ui.components.MealSatietyCountdown(
                                meal.completedAtMillis, if (isWholeEnd) eatenWholeEstimates.value[meal.id] else satiety?.first, satietyNow,
                                onSaveTime = { h, m, done -> viewModel.saveMealFinishTime(meal, h, m, done) },
                                endLabel = if (grouped && !isWholeEnd) "Koniec tej części" else "Koniec posiłku",
                            )
                        }
                        val occurrence = remember(meal) { MealSatietySupport.occurrence(meal) }
                        if (!grouped && occurrence != null && satietyNotes != null) {
                            val note = satietyNotes?.firstOrNull { it.occurrence == occurrence }
                            TextButton(
                                onClick = { satietyMealId = meal.id; satietySaveError = null },
                                modifier = Modifier.testTag("meal_satiety_${meal.id}"),
                            ) { Text(if (note == null) "Zapisz, kiedy wrócił głód" else "Twój zapis: ${note.durationLabel} · edytuj") }
                        }
                        com.example.ui.components.CopyMealButton(viewModel, meal)
                    } }
                }
                if (eatenMeals.isEmpty()) Text("Brak zjedzonych posiłków w tym dniu.")
            }
        }, confirmButton = { TextButton(onClick = { showEatenHistory = false }) { Text("Zamknij") } })

    val satietyMeal = if (showEatenHistory) eatenMeals.firstOrNull { it.id == satietyMealId } else null
    if (satietyMeal != null) {
        val occurrence = remember(satietyMeal) { MealSatietySupport.occurrence(satietyMeal) }
        val current = satietyNotes?.firstOrNull { it.occurrence == occurrence }
        if (occurrence != null) MealSatietyDialog(
            mealTitle = satietyMeal.recipeTitle,
            current = current,
            saving = savingSatiety,
            error = satietySaveError,
            onDismiss = { satietyMealId = null },
            onSave = { band, minutes ->
                if (!savingSatiety) {
                    savingSatiety = true
                    satietySaveError = null
                    satietyScope.launch {
                        try {
                            val comparable = withContext(Dispatchers.Default) {
                                MealSatietySupport.comparable(
                                    satietyMeal, recipes.firstOrNull { it.id == satietyMeal.recipeId }, recipeIngredients)
                            }
                            satietyNotes = satietyJournal.record(occurrence, comparable, band, minutes)
                            satietyMealId = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            satietySaveError = "Nie udało się zapisać obserwacji. Spróbuj ponownie."
                        } finally {
                            savingSatiety = false
                        }
                    }
                }
            },
        )
    }

    // 1. Change Recipe or Add Recipe to Category Dialog
    if (mealToChangeRecipe != null || slotToAddRecipe != null) {
        val editingMeal = mealToChangeRecipe
        val smartAlternatives = remember(recipes, editingMeal?.recipeId) { mutableStateOf(emptyList<RecipeEntity>()) }
        LaunchedEffect(smartAlternatives) {
            val recipeId = editingMeal?.recipeId ?: return@LaunchedEffect
            smartAlternatives.value = withContext(Dispatchers.Default) {
                val original = recipes.firstOrNull { it.id == recipeId }
                original?.let { com.example.viewmodel.MangoDailyTools.mealAlternatives(it, recipes) }.orEmpty()
            }
        }
        var suggestedSwap by remember(editingMeal?.id) { mutableStateOf<com.example.data.RecipeEntity?>(null) }
        if (editingMeal != null && suggestedSwap != null) {
            val replacement = suggestedSwap!!
            AlertDialog(
                onDismissRequest = { suggestedSwap = null },
                title = { Text("Zastosować zamiennik?") },
                text = { Text("Zamienić „${editingMeal.recipeTitle}” na „${replacement.title}”? " +
                    "Zachowamy dzień, rodzaj posiłku i liczbę porcji. Zmianę można cofnąć w historii.") },
                confirmButton = { Button(onClick = {
                    viewModel.changeMealPlanRecipe(editingMeal, replacement)
                    suggestedSwap = null
                    mealToChangeRecipe = null
                    slotToAddRecipe = null
                }, modifier = Modifier.testTag("confirm_smart_meal_swap")) { Text("Zamień posiłek") } },
                dismissButton = { TextButton(onClick = { suggestedSwap = null }) { Text("Anuluj") } }
            )
        }
        val targetSlot = slotToAddRecipe
        com.example.ui.components.MangoEditSheet(
            onDismissRequest = {
                mealToChangeRecipe = null
                slotToAddRecipe = null
            },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = if (editingMeal != null) "Zmień przepis (${editingMeal.mealType})"
                    else "Dodaj przepis do: ${targetSlot?.canonicalName.orEmpty()}",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                val editingId = editingMeal?.id
                val slotName = targetSlot?.canonicalName
                var recipePickerSearch by remember(editingId, slotName) { mutableStateOf("") }
                var pickerCategory by remember(editingId, slotName) { mutableStateOf("Wszystkie") }
                var pickerPreparation by remember(editingId, slotName) { mutableStateOf("Wszystkie czasy") }
                val revision by viewModel.usability.revision.collectAsStateWithLifecycle()
                val catalog = remember(recipes, revision) { mutableStateOf<PlannerRecipeCatalog?>(null) }
                LaunchedEffect(catalog) {
                    catalog.value = withContext(Dispatchers.Default) {
                        val job = currentCoroutineContext()
                        val entries = recipes.map { recipe ->
                            job.ensureActive()
                            RecipeFilterSupport.index(recipe, viewModel.usability.minutes(recipe),
                                viewModel.usability.tag(recipe.id, "nocook"), viewModel.usability.tag(recipe.id, "work"))
                        }
                        PlannerRecipeCatalog(entries, entries.count { it.minutes == null })
                    }
                }
                val index = catalog.value
                val query = recipePickerSearch
                val category = pickerCategory
                val preparation = pickerPreparation
                val results = remember(index, query, category, preparation) {
                    mutableStateOf<List<RecipeFilterSupport.Indexed>?>(null)
                }
                LaunchedEffect(results) {
                    val entries = index?.entries ?: return@LaunchedEffect
                    if (query.isNotBlank()) delay(140)
                    results.value = withContext(Dispatchers.Default) {
                        RecipeFilterSupport.filterPlannerPicker(entries, query, category, preparation)
                    }
                }
                val filteredRecipes = results.value
                val unknownTimes = index?.unknownTimes ?: 0
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(440.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = recipePickerSearch,
                        onValueChange = { recipePickerSearch = it },
                        modifier = Modifier.fillMaxWidth().testTag("planner_recipe_search"),
                        singleLine = true,
                        placeholder = { Text("Szukaj w zapisanych przepisach...", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JuicyOrange,
                            unfocusedBorderColor = WarmBrown,
                            focusedTextColor = Cream,
                            unfocusedTextColor = Cream
                        )
                    )

                    if (smartAlternatives.value.isNotEmpty()) {
                        Text("🥗 Podobne kalorie i białko", style = MaterialTheme.typography.titleSmall)
                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(smartAlternatives.value, key = { it.id }) { alternative ->
                                AssistChip(onClick = { suggestedSwap = alternative },
                                    modifier = Modifier.testTag("smart_swap_${alternative.id}"),
                                    label = { Text("Zamień: " + alternative.title + " • " + alternative.calories + " kcal") })
                            }
                        }
                    }
                    RecipeFilterChips(pickerCategory, { pickerCategory = it }, pickerPreparation, { pickerPreparation = it })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (filteredRecipes == null) "Szukam przepisów…" else "Wyniki: ${filteredRecipes.size} • Brak czasu: $unknownTimes",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, color = GoldAccent)
                        if (recipePickerSearch.isNotBlank() || pickerCategory != "Wszystkie" || pickerPreparation != "Wszystkie czasy") {
                            TextButton(onClick = { recipePickerSearch = ""; pickerCategory = "Wszystkie"; pickerPreparation = "Wszystkie czasy" },
                                modifier = Modifier.testTag("clear_planner_recipe_filters")) { Text("Wyczyść") }
                        }
                    }
                    if (pickerPreparation != "Wszystkie czasy" && unknownTimes > 0) Text(
                        "Brakujący czas wpiszesz w przepisie: Czas i sposób przygotowania.", style = MaterialTheme.typography.bodySmall)
                    if (filteredRecipes == null) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                        }
                    } else if (filteredRecipes.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Brak pasujących przepisów.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f).testTag("planner_recipe_results"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredRecipes, key = { it.recipe.id }) { entry ->
                                val candidate = entry.recipe
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (editingMeal != null) {
                                                viewModel.changeMealPlanRecipe(editingMeal, candidate)
                                            } else if (targetSlot != null) {
                                                viewModel.addMealPlan(
                                                    dayOfWeek = selectedDayName,
                                                    mealType = targetSlot.canonicalName,
                                                    recipe = candidate,
                                                    servings = 1f,
                                                    onResult = { saved, error -> actionError = error; if (saved) actionFeedback++ }
                                                )
                                            }
                                            mealToChangeRecipe = null
                                            slotToAddRecipe = null
                                        }
                                        .testTag("pick_recipe_${candidate.id}")
                                        .border(1.dp, WarmBrown.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MutedSurface2)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = candidate.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val minutes = entry.minutes
                                        Text(entry.categories.joinToString(" / ") {
                                            com.example.viewmodel.RecipeCategories.label(it)
                                        } + " • " + (minutes?.let { "$it min" } ?: "Brak czasu"),
                                            color = GoldAccent, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            text = "Źródło: ${candidate.source} • ${candidate.calories} kcal (B: ${candidate.protein}g W: ${candidate.carbs}g T: ${candidate.fat}g)",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        mealToChangeRecipe = null
                        slotToAddRecipe = null
                    }
                ) {
                    Text("Anuluj", color = Color.Gray)
                }
            }
        )
    }

    // 2. Move Meal to Another Day / Category Dialog
    mealToMove?.let { meal ->
        com.example.ui.components.MangoEditSheet(
            onDismissRequest = { mealToMove = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Przenieś posiłek", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = meal.recipeTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary
                    )

                    com.example.ui.components.PlanDateSelector(targetMoveDay, { targetMoveDay = it }, "move_to_day")

                    Text("Wybierz kategorię posiłku:", fontSize = 12.sp, color = GoldAccent, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(mealCategories) { cat ->
                            FilterChip(
                                selected = targetMoveCategory == cat.canonicalName,
                                onClick = { targetMoveCategory = cat.canonicalName },
                                label = { Text(cat.canonicalName, fontSize = 11.sp) },
                                modifier = Modifier.testTag("move_to_category_${cat.canonicalName}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = JuicyOrange,
                                    selectedLabelColor = DarkBackground
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                MangoPrimaryButton(
                    text = "Przenieś",
                    modifier = Modifier.testTag("confirm_move_meal_button"),
                    onClick = {
                        viewModel.moveMealPlan(meal, targetMoveDay, targetMoveCategory)
                        mealToMove = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { mealToMove = null }) {
                    Text("Anuluj", color = Color.Gray)
                }
            }
        )
    }

    // 3. Edit Servings Dialog
    mealToEditServings?.let { meal ->
        val parsedServings = MealPlannerSupport.parseServingInput(customServingsText)
        com.example.ui.components.MangoEditSheet(
            onDismissRequest = { mealToEditServings = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Zmień liczbę porcji", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(meal.recipeTitle, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                    val recipe = recipes.find { it.id == meal.recipeId }
                        ?: recipes.find { it.title.equals(meal.recipeTitle, ignoreCase = true) }
                    com.example.viewmodel.RecipePortionSupport.cookidooYield(recipe)?.takeIf { it > 1f }?.let { batch ->
                        Text("Cały przepis: ${MealPlannerSupport.formatServingsLabel(batch)}. Wybierz 1, jeśli zjadłaś jedną porcję.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("0.5", "1", "1.5", "2", "3", "4")) { preset ->
                            FilterChip(
                                selected = customServingsText.trim() == preset,
                                onClick = { customServingsText = preset },
                                label = { Text("$preset por.", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = JuicyOrange,
                                    selectedLabelColor = DarkBackground
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customServingsText,
                        onValueChange = { customServingsText = it },
                        label = { Text("Liczba pojedynczych porcji") },
                        supportingText = { Text("Np. 0,125 lub 1,5.") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("planner_edit_servings_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JuicyOrange,
                            unfocusedBorderColor = WarmBrown,
                            focusedTextColor = Cream,
                            unfocusedTextColor = Cream
                        )
                    )
                }
            },
            confirmButton = {
                MangoPrimaryButton(
                    text = "Zapisz",
                    enabled = parsedServings != null,
                    onClick = {
                        val newServings = parsedServings ?: return@MangoPrimaryButton
                        viewModel.updateMealPlanServings(meal, newServings)
                        mealToEditServings = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { mealToEditServings = null }) {
                    Text("Anuluj", color = Color.Gray)
                }
            }
        )
    }

    // 4. Complete Recipe Instructions Dialog
    mealForInstructions?.let { initialMeal ->
        val meal = mealPlans.find { it.id == initialMeal.id } ?: initialMeal
        val matchedRecipe = recipes.find { it.id == meal.recipeId }
            ?: recipes.find { it.title.equals(meal.recipeTitle, ignoreCase = true) }
        val resolvedIngredients = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(
            recipe = matchedRecipe,
            meal = meal,
            allIngredientEntities = recipeIngredients
        )
        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
            meal = meal,
            recipe = matchedRecipe,
            allIngredientEntities = recipeIngredients
        )

        AlertDialog(
            onDismissRequest = { mealForInstructions = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = MealPlannerSupport.formatMealHeader(meal.recipeTitle, meal.servings),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (matchedRecipe != null && matchedRecipe.source.isNotBlank()) item {
                        Text("Źródło: ${matchedRecipe.source}", color = GoldAccent, fontSize = 11.sp)
                    }
                    item { Text(buildNutritionDisplayLine(nutrition), color = MaterialTheme.colorScheme.primary) }
                    item { Text("Składniki (${MealPlannerSupport.formatServingsLabel(meal.servings)}):", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) }
                    items(resolvedIngredients) { ingredient ->
                        Column {
                            Text("- ${ingredient.displayLine}", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
                            Text(IngredientSubstitutionSupport.ingredientEnergyLabel(ingredient.ingredientName, ingredient.quantityForMeal,
                                ingredient.unit, recipeIngredients.filter { it.recipeId == matchedRecipe?.id }, ingredient.substitution),
                                color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                        }
                    }
                    if (matchedRecipe != null) item {
                        Button(onClick = { cookingRecipe = matchedRecipe; cookingMeal = meal; mealForInstructions = null }, modifier = Modifier.testTag("meal_start_cooking")) { Text("Gotuj krok po kroku") }
                    }
                    item { Text("Pełna instrukcja przygotowania:", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) }
                    item { Text(matchedRecipe?.instructions?.takeIf { it.isNotBlank() }
                        ?: "Brak zapisanej instrukcji przygotowania dla tego posiłku.", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                MangoPrimaryButton(
                    text = "Zamknij",
                    modifier = Modifier.testTag("close_meal_recipe_dialog"),
                    onClick = { mealForInstructions = null }
                )
            }
        )
    }

    slotToAddProduct?.let { slot ->
        val draftDay = remember(slot) { selectedDayName }
        MealProductAdditionDialog(viewModel, slot.canonicalName,
            onDismiss = { slotToAddProduct = null },
            draftDestination = MealDraftDestination.slot(draftDay, slot.canonicalName),
            onSave = { candidate, quantity, unit, done ->
                viewModel.addScannedProductToMeal(candidate, quantity, unit, draftDay, slot.canonicalName) { error ->
                    done(error)
                }
            })
    }

    // 5. Ingredient Swap/Replacement Dialog (Connected to Open Food Facts, Barcode Scanner, Local DB & AI)
    val targetMealForSwap = mealForIngredientSwap?.let { m -> mealPlans.find { it.id == m.id } ?: m }
    if (showSwapDialog && targetMealForSwap != null) {
        val originalSwapLine = ingredientToSwap
        val swapRecipe = recipes.find { it.id == targetMealForSwap.recipeId }
            ?: recipes.find { it.title.equals(targetMealForSwap.recipeTitle, ignoreCase = true) }
        val swapNutrition = remember(targetMealForSwap, swapRecipe, recipeIngredients, originalSwapLine) {
            mutableStateOf<Triple<Boolean, List<RecipeIngredientEntity>, ScaledMealNutrition>?>(null)
        }
        val stagingRepair = returnFromQuickRepair != null
        LaunchedEffect(swapNutrition, stagingRepair) {
            if (stagingRepair) return@LaunchedEffect
            swapNutrition.value = withContext(Dispatchers.Default) {
                val rows = recipeIngredients.filter { it.recipeId == swapRecipe?.id || it.recipeId == -targetMealForSwap.id }
                val missing = MealConvenienceSupport.missingIngredients(
                    IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(swapRecipe, targetMealForSwap, rows),
                    rows.filter { it.recipeId == swapRecipe?.id })
                val target = MealPlannerSupport.parseSingleIngredientLine(originalSwapLine).name.ifBlank { originalSwapLine }
                val key = IngredientSubstitutionSupport.normalizeIngredientKey(target)
                Triple(missing.any { IngredientSubstitutionSupport.normalizeIngredientKey(it.originalIngredientName) == key }, rows,
                    IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(targetMealForSwap, swapRecipe, rows))
            }
        }
        val snapshot = swapNutrition.value
        val preview = remember(targetMealForSwap, swapRecipe, originalSwapLine, snapshot) {
            snapshot?.let { (_, rows, before) ->
                { candidate: SubstituteCandidate, amount: Float, unit: String, saveToRecipe: Boolean ->
                    com.example.viewmodel.IngredientSwapNutritionPreview(before, com.example.viewmodel.MealChangePreview.calculate(
                        targetMealForSwap, swapRecipe, rows, originalSwapLine, candidate, amount, unit, saveToRecipe))
                }
            }
        }
        IngredientReplacementDialog(
            originalIngredientLine = ingredientToSwap,
            recipeTitle = targetMealForSwap.recipeTitle,
            isForPlannedMeal = true,
            viewModel = viewModel,
            onDismiss = { if (!swapSaving) closeIngredientSwap() },
            saving = swapSaving,
            preparingMeal = snapshot == null && !stagingRepair,
            stageMealRepair = stagingRepair,
            saveError = swapError,
            mealPreview = preview,
            plannedServingLabel = MealPlannerSupport.formatServingsLabel(targetMealForSwap.servings),
            hasOriginalRecipe = swapRecipe != null && returnFromQuickRepair == null,
            isNutritionRepair = returnFromQuickRepair != null || snapshot?.first == true,
            onConfirmReplacement = { candidate, enteredQuantity, enteredUnit, alsoSaveToOriginalRecipe ->
                if (stagingRepair) {
                    closeIngredientSwap(MealRepairSelection(candidate, enteredQuantity, enteredUnit))
                    return@IngredientReplacementDialog
                }
                if (swapSaving || snapshot == null) return@IngredientReplacementDialog
                swapSaving = true; swapError = null
                viewModel.replaceIngredientInMealPlan(
                    meal = targetMealForSwap,
                    originalIngredientRaw = ingredientToSwap,
                    candidate = candidate,
                    enteredQuantity = enteredQuantity,
                    enteredUnit = enteredUnit,
                    alsoSaveToOriginalRecipe = alsoSaveToOriginalRecipe,
                    onResult = { saved, error -> swapSaving = false; swapError = error; if (saved) closeIngredientSwap() }
                )
            }
        )
    }
}

@Composable
private fun MealCategorySection(
    categorySpec: MealCategorySpec,
    meals: List<MealPlanEntity>,
    activeMealIds: Set<Long>,
    nextMealId: Long?,
    nextMealSatiety: SatietySummary,
    satietyClock: (@Composable () -> Unit)?,
    recipes: List<RecipeEntity>,
    recipeIngredients: List<RecipeIngredientEntity>,
    onAddRecipeToSlot: () -> Unit,
    onAddProductToSlot: () -> Unit,
    onFinishWholeSlot: () -> Unit,
    onDecreaseServings: (MealPlanEntity) -> Unit,
    onIncreaseServings: (MealPlanEntity) -> Unit,
    onEditServingsClick: (MealPlanEntity) -> Unit,
    onLightenRecipe: ((String) -> Unit)?,
    onSwapIngredientClick: (MealPlanEntity, String) -> Unit,
    onQuickRepairDatabase: (MealPlanEntity, String, (MealRepairSelection?) -> Unit) -> Unit,
    onViewInstructionsClick: (MealPlanEntity) -> Unit,
    onChangeRecipeClick: (MealPlanEntity) -> Unit,
    onMoveMealClick: (MealPlanEntity) -> Unit,
    onRemoveMealClick: (MealPlanEntity) -> Unit,
    onToggleEatenClick: (MealPlanEntity) -> Unit,
    onIngredientQuantityChange: (MealPlanEntity, ResolvedMealIngredientItem, Float) -> Unit,
    viewModel: DietaViewModel,
    dragController: MealDragController
) {
    var addMenuOpen by remember(categorySpec.canonicalName) { mutableStateOf(false) }
    var expanded by rememberSaveable(categorySpec.canonicalName) { mutableStateOf(meals.isNotEmpty() && meals.any { !MealPlannerSupport.completedInCurrentWeek(it) }) }
    // Room can deliver meals after the first composition. Open newly populated slots once,
    // without overriding subsequent manual collapse/expand choices.
    var hadMeals by rememberSaveable(categorySpec.canonicalName) { mutableStateOf(meals.isNotEmpty()) }
    LaunchedEffect(meals.isNotEmpty()) {
        if (meals.isNotEmpty() && !hadMeals) {
            expanded = true
            hadMeals = true
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (meals.isNotEmpty() && meals.all { MealPlannerSupport.completedInCurrentWeek(it) }) LeafGreen.copy(alpha = .07f) else MutedSurface1)
            .border(1.dp, if (meals.isNotEmpty() && meals.all { MealPlannerSupport.completedInCurrentWeek(it) }) LeafGreen.copy(alpha = .55f) else WarmBrown.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
            .padding(6.dp)
            .testTag("meal_category_section_${categorySpec.canonicalName}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = mealCategoryColor(categorySpec.canonicalName).copy(alpha = .12f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = mealCategoryIcon(categorySpec.canonicalName),
                        contentDescription = null,
                        tint = mealCategoryColor(categorySpec.canonicalName),
                        modifier = Modifier.padding(6.dp).size(18.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(categorySpec.canonicalName, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        color = mealCategoryColor(categorySpec.canonicalName))
                    Text(categorySpec.timeRange, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (meals.isNotEmpty() && meals.all { MealPlannerSupport.completedInCurrentWeek(it) }) {
                        Text("Zjedzone ✓", color = LeafGreen, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (meals.isNotEmpty()) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("meal_slot_expand_" + categorySpec.canonicalName)) {
                    Text(if (expanded) "Zwiń" else "Pokaż (" + meals.size + ")", fontSize = 12.sp)
                }
            }
            Box {
                TextButton(onClick = { addMenuOpen = true }, modifier = Modifier.testTag("add_to_slot_${categorySpec.canonicalName}")) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Dodaj", color = JuicyOrange, fontSize = 12.sp)
                }
                DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Dodaj przepis") }, onClick = { addMenuOpen = false; onAddRecipeToSlot() })
                    DropdownMenuItem(text = { Text("Dodaj składnik do posiłku") }, onClick = { addMenuOpen = false; onAddProductToSlot() },
                        modifier = Modifier.testTag("add_product_to_slot_${categorySpec.canonicalName}"))
                }
            }
        }

        if (meals.count { it.id in activeMealIds } > 1) {
            TextButton(onClick = onFinishWholeSlot, modifier = Modifier.fillMaxWidth().testTag("finish_whole_meal_${categorySpec.canonicalName}")) {
                Text("Zjedzone • cały posiłek")
            }
        }
        if (meals.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, WarmBrown.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                color = MutedSurface1.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Zaplanuj ${categorySpec.canonicalName.lowercase()} na ten dzień",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                    Text(
                        text = "Wybierz →",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = LeafGreen,
                        modifier = Modifier.clickable { onAddRecipeToSlot() }
                    )
                }
            }
        } else if (expanded) {
            meals.forEach { meal ->
                val matchedRecipe = recipes.find { it.id == meal.recipeId }
                    ?: recipes.find { it.title.equals(meal.recipeTitle, ignoreCase = true) }

                key(meal.id) {
                MealQueueMotionItem(visible = meal.id in activeMealIds) {
                PlannedMealDetailCard(
                    meal = meal,
                    interactionsEnabled = meal.id in activeMealIds,
                    isUpcoming = meal.id == nextMealId,
                    satietyClock = if (meal.id == nextMealId) satietyClock else null,
                    personalSatiety = nextMealSatiety.takeIf { meal.id == nextMealId && it.count > 0 },
                    recipe = matchedRecipe,
                    recipeIngredients = recipeIngredients,
                    timeRange = categorySpec.timeRange,
                    onDecreaseServings = { onDecreaseServings(meal) },
                    onIncreaseServings = { onIncreaseServings(meal) },
                    onEditServingsClick = { onEditServingsClick(meal) },
                    onLightenRecipe = onLightenRecipe,
                    onSwapIngredientClick = { ingLine -> onSwapIngredientClick(meal, ingLine) },
                    onQuickRepairDatabase = { line, onReturn -> onQuickRepairDatabase(meal, line, onReturn) },
                    onViewInstructionsClick = { onViewInstructionsClick(meal) },
                    onChangeRecipeClick = { onChangeRecipeClick(meal) },
                    onMoveMealClick = { onMoveMealClick(meal) },
                    onRemoveMealClick = { onRemoveMealClick(meal) },
                    onToggleEatenClick = { onToggleEatenClick(meal) },
                    onIngredientQuantityChange = { ingredient, quantity -> onIngredientQuantityChange(meal, ingredient, quantity) },
                    viewModel = viewModel,
                    dragController = dragController
                )
                }
                }
            }
        }
    }
}

@Composable
internal fun PlannedMealDetailCard(
    meal: MealPlanEntity,
    recipe: RecipeEntity?,
    recipeIngredients: List<RecipeIngredientEntity>,
    timeRange: String,
    onDecreaseServings: () -> Unit,
    onIncreaseServings: () -> Unit,
    onEditServingsClick: () -> Unit,
    onSwapIngredientClick: (String) -> Unit,
    onViewInstructionsClick: () -> Unit,
    onChangeRecipeClick: () -> Unit,
    onMoveMealClick: () -> Unit,
    onRemoveMealClick: () -> Unit,
    onToggleEatenClick: () -> Unit,
    onIngredientQuantityChange: ((ResolvedMealIngredientItem, Float) -> Unit)? = null,
    viewModel: DietaViewModel? = null,
    dragController: MealDragController? = null,
    interactionsEnabled: Boolean = true,
    isUpcoming: Boolean = false,
    detailDispatcher: CoroutineDispatcher = Dispatchers.Default,
    onQuickRepairDatabase: ((String, (MealRepairSelection?) -> Unit) -> Unit)? = null,
    satietyClock: (@Composable () -> Unit)? = null,
    personalSatiety: SatietySummary? = null,
    onLightenRecipe: ((String) -> Unit)? = null,
) {
    val statusBusy = if (viewModel != null) meal.id in viewModel.mealStatusBusy.collectAsStateWithLifecycle().value else false
    var expanded by remember(meal.id) { mutableStateOf(false) }
    var showNutritionDetails by rememberSaveable(meal.id, meal.recipeId) { mutableStateOf(false) }
    var quickActionsExpanded by remember(meal.id) { mutableStateOf(false) }
    val motion = progressMotionEnabled()
    var actionsOpen by remember(meal.id) { mutableStateOf(false) }
    // Title-only fallback in the card can display old recipes but must never edit a different one.
    val photoRecipe = recipe?.takeIf { viewModel != null && meal.recipeId > 0L && it.id == meal.recipeId }
    var showPhotoPicker by remember(meal.id, photoRecipe?.id) { mutableStateOf(false) }
    var showSkipConfirmation by remember(meal.id) { mutableStateOf(false) }
    if (showSkipConfirmation) AlertDialog(onDismissRequest = { showSkipConfirmation = false },
        title = { Text("Pominąć ten posiłek?") },
        text = { Text("Posiłek zostanie usunięty tylko z jadłospisu. Przepis pozostanie w Twojej bazie.") },
        confirmButton = { TextButton(onClick = { showSkipConfirmation = false; onRemoveMealClick() }) { Text("Pomiń posiłek") } },
        dismissButton = { TextButton(onClick = { showSkipConfirmation = false }) { Text("Anuluj") } })
    var copying by remember(meal.id) { mutableStateOf(false) }
    var batching by remember(meal.id) { mutableStateOf(false) }
    val quantityGuard = remember(meal.id) { com.example.ui.components.QuantityReviewGuard() }
    // Keep the last result for this meal while Room publishes the edit and the worker recalculates.
    // Changes elsewhere in the library do not restart this meal's calculation.
    val relevantRows = remember(meal.id, recipe?.id, recipeIngredients) {
        recipeIngredients.filter { it.recipeId == recipe?.id || (meal.id > 0L && it.recipeId == -meal.id) }
    }
    val input = remember(meal, recipe, relevantRows) { Triple(meal, recipe, relevantRows) }
    var projection by remember(meal.id, meal.recipeId, recipe?.id) {
        mutableStateOf<Pair<Triple<MealPlanEntity, RecipeEntity?, List<RecipeIngredientEntity>>, MealDetailPresentation>?>(null)
    }
    LaunchedEffect(input, detailDispatcher) {
        val built = withContext(detailDispatcher) { MealDetailPresentation.build(meal, recipe, relevantRows) }
        projection = input to built
    }
    val detail = projection?.second
    val hasCurrentProjection = projection?.first == input
    val ingredientActionsEnabled = interactionsEnabled && hasCurrentProjection
    val shownServings = projection?.first?.first?.servings ?: meal.servings
    val resolvedIngredients = detail?.ingredients.orEmpty()
    val nutrition = detail?.nutrition
    val missingIngredients = detail?.missing.orEmpty()
    val missingMacros = detail?.missingMacros.orEmpty()
    var quickRepairSession by remember(meal.id, meal.recipeId, recipe?.id) {
        mutableStateOf<Pair<Triple<MealPlanEntity, RecipeEntity?, List<RecipeIngredientEntity>>, MealDetailPresentation>?>(null)
    }
    val stagedRepair = remember(meal.id, meal.recipeId) { mutableStateMapOf<String, MealRepairPick>() }
    var quickRepairInDatabase by remember(meal.id, meal.recipeId) { mutableStateOf(false) }
    var repairLabelRow by remember(meal.id, meal.recipeId) { mutableStateOf<MealRepairRow?>(null) }
    var stagingError by remember(meal.id, meal.recipeId) { mutableStateOf<String?>(null) }
    fun stageRepair(row: MealRepairRow, selection: MealRepairSelection): Boolean {
        val pick = row.proposedManual(selection) ?: run {
            stagingError = "Sprawdź ilość, jednostkę oraz kalorie składnika."
            return false
        }
        stagedRepair[row.ingredient.originalIngredientName] = pick
        return true
    }
    fun closeQuickRepair() {
        quickRepairSession = null
        stagedRepair.clear()
        stagingError = null
    }
    var repairIngredientName by rememberSaveable(meal.id) { mutableStateOf<String?>(null) }
    val macroMissing = missingIngredients.count { it in missingMacros }
    val quantityOnlyMissing = missingIngredients.size - macroMissing
    var showMissing by rememberSaveable(meal.id) { mutableStateOf(false) }
    var repairQuantity by rememberSaveable(meal.id) { mutableStateOf("") }
    var repairSaving by remember { mutableStateOf(false) }
    var repairError by remember { mutableStateOf<String?>(null) }
    val repairViewModel = viewModel
    if (repairViewModel != null) quickRepairSession?.let { (snapshot, detailSnapshot) ->
        MealQuickRepairSheet(
            detail = detailSnapshot, catalog = recipeIngredients, isCurrent = snapshot == input && ingredientActionsEnabled,
            savePicks = { picks, done ->
                repairViewModel.saveQuickMealRepair(snapshot.first, snapshot.second, detailSnapshot.scopedRows, picks, done)
            },
            visible = !quickRepairInDatabase && repairIngredientName == null,
            staged = stagedRepair.values.toList(), stageError = stagingError,
            onDatabase = onQuickRepairDatabase?.let { openDatabase ->
                { row ->
                    val name = row.ingredient.originalIngredientName
                    val line = "$name — ${MealPlannerSupport.formatQuantityNumber(row.amount ?: 0f)} ${row.unit}"
                    stagingError = null
                    quickRepairInDatabase = true
                    openDatabase(line) { selection ->
                        if (selection != null) stageRepair(row, selection)
                        quickRepairInDatabase = false
                    }
                }
            },
            onLabel = { row ->
                stagingError = null
                repairLabelRow = row
                repairIngredientName = row.ingredient.originalIngredientName
                repairError = null
                repairQuantity = row.amount?.let { MealPlannerSupport.formatQuantityNumber(it) }.orEmpty()
            },
            onRemoveStaged = { stagedRepair.remove(it.ingredient.originalIngredientName); stagingError = null },
            onSaved = { closeQuickRepair() },
            onClose = { closeQuickRepair() },
        )
    }
    fun closeLabel() {
        repairIngredientName = null
        repairLabelRow = null
    }
    val repairIngredient = resolvedIngredients.find { it.originalIngredientName == repairIngredientName }
    if (repairIngredient != null && viewModel != null) {
        com.example.ui.components.MangoEditSheet(dismissEnabled = !repairSaving, onDismissRequest = { if (!repairSaving) closeLabel() }, title = { Text("Uzupełnij: ${repairIngredient.ingredientName}") }, text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("Podaj ilość tego składnika w całym widocznym posiłku, a następnie odczytaj lub wpisz wartości z etykiety.")
                OutlinedTextField(repairQuantity, { repairQuantity = it }, label = { Text("Ilość składnika (g lub ml)") }, singleLine = true)
                repairError?.let { Text(it) }
                val quantity = repairQuantity.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it > 0 && it <= 10000 }
                Box(Modifier.fillMaxWidth().height(360.dp)) {
                NutritionLabelScreen(initialName = repairIngredient.ingredientName, onBack = { if (!repairSaving) repairIngredientName = null }, onProduct = { product ->
                    if (quantity != null && !repairSaving) {
                        val row = repairLabelRow
                        if (row != null) {
                            if (stageRepair(row, MealRepairSelection(product, quantity, product.defaultUnit))) closeLabel()
                            return@NutritionLabelScreen
                        }
                        repairSaving = true; repairError = null
                        viewModel.replaceIngredientInMealPlan(meal,
                            "${repairIngredient.originalIngredientName} — ${MealPlannerSupport.formatQuantityNumber((repairIngredient.originalBaseQuantity ?: 1f) * meal.servings)} ${repairIngredient.originalUnit}",
                            product, quantity, product.defaultUnit,
                            onResult = { saved, error ->
                                repairSaving = false; repairError = error
                                if (saved) {
                                    closeLabel()
                                }
                            })
                    }
                }, canSubmit = ingredientActionsEnabled && quantity != null && !repairSaving,
                    submitLabel = if (repairLabelRow != null) "Dodaj do uzupełnienia" else null,
                    saveMessage = if (repairSaving) "Zapisywanie…" else if (quantity == null) "Podaj poprawną ilość składnika u góry." else stagingError)
                }
            }
        }, confirmButton = {})
    }
    var showAddProduct by remember { mutableStateOf(false) }
    if (showAddProduct && viewModel != null) {
        MealProductAdditionDialog(viewModel, meal.recipeTitle,
            onDismiss = { showAddProduct = false },
            draftDestination = MealDraftDestination.meal(meal),
            onSave = { candidate, quantity, unit, done ->
                viewModel.addMealIngredient(meal, candidate, quantity, unit) { saved, error ->
                    done(if (saved) null else error ?: "Nie udało się zapisać produktu.")
                }
            })
    }
    var showGramsDialog by remember { mutableStateOf(false) }
    var showCookedWeight by remember { mutableStateOf(false) }
    var eatenGramsText by rememberSaveable(meal.id) { mutableStateOf("") }
    var gramsError by remember { mutableStateOf<String?>(null) }
    var savingGrams by remember { mutableStateOf(false) }
    val plateEntry = detail?.let { PlateWeightSupport.entry(meal, it.scopedRows) }
    fun openPlateWeight() {
        eatenGramsText = plateEntry?.grams?.let(MealPlannerSupport::formatQuantityNumber).orEmpty()
        gramsError = null
        showGramsDialog = true
    }
    if (showCookedWeight && recipe != null && viewModel != null) {
        com.example.ui.components.CookedWeightDialog(recipe, viewModel, mealId = meal.id,
            onDismiss = { showCookedWeight = false }, onSaved = { showCookedWeight = false })
    }
    if (showGramsDialog && viewModel != null) {
        val currentDetail = detail.takeIf { hasCurrentProjection }
        val reference = remember(meal, recipe, currentDetail) { mutableStateOf<PlateWeightSupport.Reference?>(null) }
        var checkingReference by remember(reference) { mutableStateOf(currentDetail != null) }
        LaunchedEffect(reference) {
            if (currentDetail != null) {
                reference.value = withContext(Dispatchers.Default) {
                    PlateWeightSupport.reference(meal, recipe, currentDetail.ingredients, currentDetail.scopedRows, currentDetail.batchWeight)
                }
                checkingReference = false
            }
        }
        var manualWeight by remember(meal.id) { mutableStateOf(false) }
        var manualPortionText by remember(meal.id) { mutableStateOf("") }
        val selectedReference = if (manualWeight) manualPortionText.replace(',', '.').toFloatOrNull()
            ?.takeIf { it.isFinite() && it in 1f..100000f }?.let { PlateWeightSupport.Reference(it, false) }
        else reference.value
        val eaten = eatenGramsText.replace(',', '.').toFloatOrNull()
        val portion = selectedReference?.gramsPerPortion
        val servings = if (eaten != null && portion != null) {
            runCatching { MealPlannerSupport.servingsFromGrams(eaten, portion) }.getOrNull()
        } else null
        val gramsPreview = remember(meal, recipe, detail, servings) { mutableStateOf<String?>(null) }
        LaunchedEffect(gramsPreview) {
            if (detail != null && servings != null) {
                delay(160)
                gramsPreview.value = withContext(Dispatchers.Default) {
                    val next = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                        meal.copy(servings = servings), recipe, detail.scopedRows
                    )
                    com.example.viewmodel.MealChangePreview.line(detail.nutrition, next)
                }
            }
        }
        com.example.ui.components.MangoEditSheet(dismissEnabled = !savingGrams, onDismissRequest = { if (!savingGrams) showGramsDialog = false },
            title = { Text("Zważ na talerzu") },
            text = {
                com.example.ui.components.MealGramsContent(
                    portionText = if (manualWeight) manualPortionText else portion?.toString().orEmpty(),
                    eatenText = eatenGramsText,
                    onPortionChange = { manualPortionText = it; gramsError = null },
                    plateOnly = !manualWeight,
                    onManualPortion = if (reference.value == null && currentDetail != null && !checkingReference && !manualWeight) {
                        { manualWeight = true }
                    } else null,
                    portionExplanation = when {
                        manualWeight -> null
                        currentDetail == null || checkingReference -> "Sprawdzam dane przepisu…"
                        selectedReference == null -> "Nie da się wiarygodnie przeliczyć tego przepisu z gramów. Możesz nadal podać liczbę porcji."
                        selectedReference.estimated -> "Szacunek z wagi składników przed gotowaniem. Po gotowaniu rzeczywista waga, kalorie i makro tej porcji mogą się różnić."
                        else -> "Przeliczono z zapisanej wagi gotowej porcji."
                    },
                    onEatenChange = { eatenGramsText = it; gramsError = null },
                    caloriesPerServing = (nutrition?.calories ?: meal.calories) / MealPlannerSupport.safeServings(meal.servings),
                    saving = savingGrams, error = gramsError,
                    nutritionPreview = { gramsPreview.value ?: "Przeliczam wartości odżywcze…" },
                    onSave = { eaten, portion ->
                        savingGrams = true
                        viewModel.recordMealGrams(meal, eaten, portion, estimated = selectedReference?.estimated == true) { success, error ->
                            savingGrams = false
                            if (success) showGramsDialog = false else gramsError = error
                        }
                    })
            },
            confirmButton = {},
            dismissButton = { TextButton(enabled = !savingGrams, onClick = { showGramsDialog = false }) { Text("Anuluj") } })
    }
    var removingIngredient by remember { mutableStateOf<ResolvedMealIngredientItem?>(null) }
    var ingredientError by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    removingIngredient?.let { target ->
        AlertDialog(onDismissRequest = { if (!removing) removingIngredient = null },
            title = { Text("Usunąć składnik?") },
            text = { Text("${target.ingredientName} zostanie usunięty z tego posiłku. Przepis w bazie pozostanie bez zmian.") },
            confirmButton = { TextButton(enabled = !removing && ingredientActionsEnabled, onClick = {
                removing = true
                viewModel?.removeMealIngredient(meal, target) { success, error ->
                    removing = false
                    if (success) removingIngredient = null else ingredientError = error
                }
            }) { Text("Usuń") } },
            dismissButton = { TextButton(enabled = !removing, onClick = { removingIngredient = null }) { Text("Anuluj") } })
    }
    var quantityTarget by remember { mutableStateOf<ResolvedMealIngredientItem?>(null) }
    var quantityText by remember { mutableStateOf("") }
    quantityTarget?.let { ingredient -> com.example.ui.components.MangoEditSheet(onDismissRequest = { quantityTarget = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), modifier = Modifier.fillMaxWidth(0.95f),
        title = { Text(ingredient.ingredientName) }, text = { Column {
            OutlinedTextField(quantityText, { quantityText = it }, label = { Text("Ilość w tym posiłku (${if (ingredient.unit in listOf("ml", "l")) "ml" else "g"})") }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth().testTag("meal_ingredient_quantity_input"))
            val amount = quantityText.replace(',', '.').toFloatOrNull()
                ?.takeIf { it.isFinite() && it > 0 && it <= 100000 }
            val unit = if (ingredient.unit in listOf("ml", "l")) "ml" else "g"
            val preview = remember(meal, recipe, detail, ingredient, amount, unit) { mutableStateOf<String?>(null) }
            LaunchedEffect(preview) {
                if (detail != null && amount != null) {
                    delay(160)
                    preview.value = withContext(Dispatchers.Default) {
                        val profile = IngredientSubstitutionSupport.lookupKnownIngredientNutrition(ingredient.ingredientName, detail.recipeRows)
                        val sub = ingredient.substitution
                        val candidate = com.example.viewmodel.SubstituteCandidate(name = ingredient.ingredientName,
                            caloriesPer100g = sub?.caloriesPer100g ?: profile?.caloriesPer100g,
                            proteinPer100g = sub?.proteinPer100g ?: profile?.proteinPer100g,
                            carbsPer100g = sub?.carbsPer100g ?: profile?.carbsPer100g,
                            fatPer100g = sub?.fatPer100g ?: profile?.fatPer100g)
                        com.example.viewmodel.MealChangePreview.line(detail.nutrition,
                            com.example.viewmodel.MealChangePreview.calculate(meal, recipe, detail.scopedRows,
                                ingredient.originalIngredientName, candidate, amount, unit))
                    }
                }
            }
            preview.value?.let { Text(it) }
        } }, confirmButton = { TextButton(modifier = Modifier.testTag("save_meal_ingredient_quantity"), enabled = ingredientActionsEnabled && quantityText.replace(',', '.').toFloatOrNull()?.let { it.isFinite() && it > 0 && it <= 100000 } == true,
            onClick = {
                val amount = quantityText.replace(',', '.').toFloat()
                val unit = if (ingredient.unit in listOf("ml", "l")) "ml" else "g"
                val oldAmount = detail?.quantityInBaseUnit?.get(ingredient)
                quantityGuard.run(com.example.viewmodel.SubstituteCandidate(ingredient.ingredientName), amount, unit, oldAmount) {
                    onIngredientQuantityChange?.invoke(ingredient, amount); quantityTarget = null
                }
            }) { Text("Zapisz") } },
        dismissButton = { TextButton(onClick = { quantityTarget = null }) { Text("Anuluj") } }) }
    val headerText = MealPlannerSupport.formatMealHeader(meal.recipeTitle, meal.servings)
    val mealEaten = MealPlannerSupport.completedInCurrentWeek(meal)
    val mealAccent by androidx.compose.animation.animateColorAsState(
        targetValue = if (mealEaten) LeafGreen else mealCategoryColor(meal.mealType),
        animationSpec = tween(if (motion) 240 else 0),
        label = "meal_accent"
    )


    MangoCard(
        isSelected = mealEaten,
        modifier = Modifier
            .mangoExpand()
            .animateContentSize(animationSpec = tween(if (motion) 240 else 0))
            .clip(RoundedCornerShape(16.dp))
            .testTag("planned_meal_card_${meal.id}")
    ) {
        Column(
            modifier = Modifier
                .background(mealAccent.copy(alpha = .055f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Title + Image + Macros + Serving Stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RecipePhoto(showIllustrationLabel = false,
                    imageUrl = recipe?.imageUrl.orEmpty(),
                    title = meal.recipeTitle,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(if (photoRecipe != null) Modifier.clickable(
                            enabled = interactionsEnabled, onClickLabel = "Dopasuj zdjęcie potrawy",
                            onClick = { showPhotoPicker = true }
                        ).testTag("match_meal_photo_${meal.id}") else Modifier)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    if (isUpcoming) Text("Następny", Modifier.testTag("upcoming_meal_${meal.id}"),
                        color = mealAccent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = headerText,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    nutrition?.let { AnimatedMealNutrition(it, "animated_meal_nutrition_${meal.id}") }
                        ?: Text("Przeliczam składniki…", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("animated_meal_nutrition_${meal.id}"))
                }
            }

            if (showPhotoPicker && photoRecipe != null && viewModel != null) {
                RecipePhotoDialog(photoRecipe, viewModel, fromMealPlan = true) { showPhotoPicker = false }
            }

            // Common actions stay visible without expanding nutrition or editing controls.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(enabled = interactionsEnabled, onClick = {
                    expanded = !expanded
                    if (!expanded) showNutritionDetails = false
                }, modifier = Modifier.weight(1f).testTag("toggle_meal_details_${meal.id}"),
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(if (expanded) "Zwiń" else "Szczegóły", fontSize = 12.sp)
                    Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Button(enabled = interactionsEnabled && !statusBusy, onClick = onToggleEatenClick,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.weight(1f).testTag("toggle_eaten_${meal.id}"),
                    colors = ButtonDefaults.buttonColors(containerColor = if (mealEaten) LeafGreen else JuicyOrange, contentColor = MangoButtonInk)) {
                    Text(if (statusBusy) "…" else if (mealEaten) "Cofnij" else "Zjedzone", fontSize = 12.sp)
                }
                IconButton(enabled = interactionsEnabled, onClick = { quickActionsExpanded = !quickActionsExpanded },
                    modifier = Modifier.testTag("expand_meal_actions_${meal.id}")) {
                    Icon(Icons.Default.MoreVert, contentDescription = if (quickActionsExpanded) "Zwiń działania" else "Więcej działań")
                }
                dragController?.let { controller ->
                    IconButton(enabled = interactionsEnabled, onClick = onMoveMealClick,
                        modifier = Modifier.mealDragHandle(controller, meal).testTag("drag_meal_${meal.id}")) {
                        Icon(Icons.Default.DragIndicator, "Przytrzymaj i przeciągnij posiłek na dzień kalendarza", tint = GoldAccent)
                    }
                }
            }
            if (quickActionsExpanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onChangeRecipeClick, enabled = interactionsEnabled,
                    contentPadding = PaddingValues(horizontal = 5.dp),
                    modifier = Modifier.weight(1f).testTag("quick_change_recipe_${meal.id}")) {
                    Text("Zmień", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = { showSkipConfirmation = true }, enabled = interactionsEnabled && !mealEaten,
                    contentPadding = PaddingValues(horizontal = 5.dp),
                    modifier = Modifier.weight(1f).testTag("skip_meal_${meal.id}")) {
                    Text("Pomiń", fontSize = 12.sp, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (viewModel != null) TextButton(onClick = ::openPlateWeight, enabled = interactionsEnabled,
                    modifier = Modifier.testTag("quick_weigh_plate_${meal.id}")) { Text("Zważ na talerzu", maxLines = 1) }
                TextButton(onClick = onViewInstructionsClick, enabled = interactionsEnabled,
                    modifier = Modifier.testTag("quick_cook_recipe_${meal.id}")) { Text("Przepis") }
                Box {
                    TextButton(enabled = interactionsEnabled, onClick = { actionsOpen = true },
                        modifier = Modifier.testTag("meal_options_${meal.id}")) { Text("Więcej ⋮") }
                    MangoActionsMenu(expanded = actionsOpen, onDismiss = { actionsOpen = false }) {
                        DropdownMenuItem(text = { Text("Przepis / gotowanie") }, onClick = { actionsOpen = false; onViewInstructionsClick() }, modifier = Modifier.testTag("view_instructions_${meal.id}"))
                        if (photoRecipe != null) DropdownMenuItem(
                            text = { Text("Dopasuj zdjęcie potrawy") },
                            onClick = { actionsOpen = false; showPhotoPicker = true }
                        )
                        if (viewModel != null) {
                            DropdownMenuItem(text = { Text("Dodaj składnik do posiłku") }, onClick = { actionsOpen = false; showAddProduct = true }, modifier = Modifier.testTag("add_product_to_meal_${meal.id}"))
                            DropdownMenuItem(text = { Text("Zważ na talerzu") }, onClick = {
                                actionsOpen = false; openPlateWeight()
                            }, modifier = Modifier.testTag("enter_meal_grams_${meal.id}"))
                            if (recipe != null) DropdownMenuItem(text = { Text("Waga gotowego dania") }, onClick = { actionsOpen = false; showCookedWeight = true })
                            DropdownMenuItem(text = { Text("Kopiuj na inny dzień") }, onClick = { actionsOpen = false; copying = true }, modifier = Modifier.testTag("copy_meal_${meal.id}"))
                            if (recipe != null) DropdownMenuItem(text = { Text("Gotowanie na kilka dni") }, onClick = { actionsOpen = false; batching = true }, modifier = Modifier.testTag("cooked_batch_${meal.id}"))
                        }
                        DropdownMenuItem(text = { Text("Edytuj porcje") }, onClick = { actionsOpen = false; onEditServingsClick() })
                        DropdownMenuItem(text = { Text("Zmień przepis") }, onClick = { actionsOpen = false; onChangeRecipeClick() }, modifier = Modifier.testTag("change_recipe_${meal.id}"))
                        DropdownMenuItem(text = { Text("Przenieś") }, onClick = { actionsOpen = false; onMoveMealClick() }, modifier = Modifier.testTag("move_meal_${meal.id}"))
                        DropdownMenuItem(text = { Text("Usuń posiłek") }, onClick = { actionsOpen = false; onRemoveMealClick() }, modifier = Modifier.testTag("remove_meal_${meal.id}"))
                    }
                }
            }
            }
            if (expanded) {
                satietyClock?.invoke()
                personalSatiety?.let { MealSatietyHint(it) }
                    plateEntry?.let {
                        Text("Zjedzono ${MealPlannerSupport.formatQuantityNumber(it.grams)} g" +
                            if (it.estimated) " • wartości szacunkowe" else "",
                            style = MaterialTheme.typography.bodySmall)
                    }

            detail?.let { current ->
                val satiety = estimateMealSatiety(current.nutrition)
                com.example.ui.components.PlannedMealSatietySummary(satiety, timeRange, meal.completedAtMillis,
                    completed = meal.isCompleted, modifier = Modifier.padding(vertical = 2.dp))
                com.example.ui.components.MealGlycemicEstimateLine(current.glycemic,
                    Modifier.padding(vertical = 2.dp), compact = true)
                TextButton(enabled = interactionsEnabled, onClick = { showNutritionDetails = true },
                    modifier = Modifier.testTag("open_meal_nutrition_details_${meal.id}")) {
                    Text("Szczegóły odżywcze")
                }
                if (showNutritionDetails) {
                    AlertDialog(
                        onDismissRequest = { showNutritionDetails = false },
                        title = { Text("Szczegóły odżywcze") },
                        text = {
                            Column(Modifier.testTag("meal_nutrition_details_${meal.id}")
                                .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.example.ui.components.MealGlycemicEstimateLine(current.glycemic, showDetails = true)
                                if (current.glycemic.index != null) {
                                    Text("IG nie wyznacza czasu sytości.", style = MaterialTheme.typography.bodySmall)
                                }
                                if (current.nutrition.isPartial) {
                                    Text("Kalorie i makro nie obejmują składników bez danych.",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showNutritionDetails = false }) { Text("Zamknij") }
                        }
                    )
                }
            }

            detail?.batchWeight?.let { weight ->
                Text("Gotowe danie: ${MealPlannerSupport.formatQuantityNumber(weight * MealPlannerSupport.safeServings(meal.servings))} g w tej porcji", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
            }
            if (nutrition != null && (missingIngredients.isNotEmpty() || nutrition.isPartial)) {
                NutritionStatusBadge(NutritionStatus.MISSING,
                    if (missingIngredients.isNotEmpty()) listOfNotNull(if (macroMissing > 0) "Brak kalorii lub makro: $macroMissing" else null, if (quantityOnlyMissing > 0) "Brak ilości: $quantityOnlyMissing" else null).joinToString(" • ") else "Część wartości odżywczych jest szacowana",
                    Modifier.testTag("nutrition_completeness_${meal.id}"))
            }
            if (viewModel != null && missingIngredients.isNotEmpty()) {
                OutlinedButton(enabled = ingredientActionsEnabled, onClick = { quickRepairSession = projection },
                    modifier = Modifier.fillMaxWidth().testTag("meal_quick_repair_${meal.id}")) { Text("Uzupełnij ten posiłek") }
            }
            if (missingIngredients.isNotEmpty()) {
                TextButton(onClick = { showMissing = !showMissing; expanded = true }, modifier = Modifier.testTag("repair_nutrition_${meal.id}")) { Text(if (showMissing) "Zwiń brakujące dane" else "Sprawdź składniki (${missingIngredients.size})") }
                if (showMissing) missingIngredients.forEach { item ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(item.ingredientName + if (item in missingMacros) " • kalorie/makro" else " • ilość", Modifier.weight(1f).padding(top = 12.dp), fontSize = 12.sp)
                        TextButton(enabled = ingredientActionsEnabled, onClick = { onSwapIngredientClick("${item.originalIngredientName} — ${MealPlannerSupport.formatQuantityNumber((item.originalBaseQuantity ?: 1f) * meal.servings)} ${item.originalUnit}") }) { Text("Baza") }
                        if (viewModel != null) TextButton(enabled = ingredientActionsEnabled, onClick = {
                            repairIngredientName = item.originalIngredientName
                            repairError = null
                            repairQuantity = detail?.quantityInBaseUnit?.get(item)?.let { MealPlannerSupport.formatQuantityNumber(it) }.orEmpty()
                        }) { Text("Etykieta") }
                    }
                }
            }
            if (onLightenRecipe != null && recipe != null && meal.recipeId > 0L && recipe.id == meal.recipeId &&
                recipe.ingredients.isNotBlank() && recipe.source != com.example.viewmodel.DayMealRebalanceWorkflow.DIARY_SOURCE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val enabled = ingredientActionsEnabled && resolvedIngredients.isNotEmpty()
                    val known = nutrition?.takeUnless { it.isPartial }
                    TextButton(enabled = enabled, onClick = {
                        onLightenRecipe(com.example.viewmodel.RecipeLighteningPrompt.planned(
                            recipe, meal.servings, resolvedIngredients, known?.calories))
                    }, modifier = Modifier.weight(1f).testTag("lighten_planned_recipe_${meal.id}")) {
                        Text("Odchudź przepis", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    TextButton(enabled = enabled, onClick = {
                        onLightenRecipe(com.example.viewmodel.RecipeLighteningPrompt.addProtein(
                            recipe, meal.servings, resolvedIngredients, known?.calories, known?.protein))
                    }, modifier = Modifier.weight(1f).testTag("protein_planned_recipe_${meal.id}")) {
                        Text("Dodaj białko", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            if (viewModel != null) com.example.ui.components.SaveSingleMealSetButton(viewModel, meal)
            // Serving adjustment bar
            Surface(
                color = MutedSurface2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Porcje posiłku:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedIconButton(
                            onClick = onDecreaseServings,
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("decrease_servings_${meal.id}"),
                            border = BorderStroke(1.dp, WarmBrown)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = "Zmniejsz porcje",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Text(
                            text = MealPlannerSupport.formatServingsLabel(meal.servings),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .clickable { onEditServingsClick() }
                                .testTag("servings_badge_${meal.id}")
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )

                        OutlinedIconButton(
                            onClick = onIncreaseServings,
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("increase_servings_${meal.id}"),
                            border = BorderStroke(1.dp, JuicyOrange)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Zwiększ porcje",
                                tint = OrangeInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            ingredientError?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            // Individual Ingredients with Scaled Quantities & Units + "Zamień" Button
            if (resolvedIngredients.isNotEmpty()) {
                Surface(
                    color = MutedSurface2.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Składniki (${MealPlannerSupport.formatServingsLabel(shownServings)}):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = GoldAccent
                        )
                        resolvedIngredients.forEach { ing ->
                            val formattedLine = ing.displayLine
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("- $formattedLine", fontSize = 12.sp,
                                            color = if (ing.substitution != null) MangoYellow else Cream,
                                            fontWeight = if (ing.substitution != null) FontWeight.Bold else FontWeight.Normal)
                                        detail?.energyLabels?.get(ing)?.let { label ->
                                            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    if (viewModel != null) IconButton(enabled = ingredientActionsEnabled, modifier = Modifier.testTag("remove_meal_ingredient_${meal.id}_${ing.originalIngredientName}"),
                                        onClick = { removingIngredient = ing; ingredientError = null }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Usuń składnik ${ing.ingredientName}", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    if (onIngredientQuantityChange != null) IconButton(enabled = ingredientActionsEnabled, modifier = Modifier.testTag("edit_ingredient_quantity_${meal.id}_${ing.originalIngredientName}"), onClick = { quantityTarget = ing; quantityText = detail?.quantityInBaseUnit?.get(ing)?.toString().orEmpty() }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Zmień gramaturę", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    TextButton(
                                        enabled = ingredientActionsEnabled,
                                        onClick = { onSwapIngredientClick("${ing.originalIngredientName} — ${MealPlannerSupport.formatQuantityNumber((ing.originalBaseQuantity ?: 1f) * meal.servings)} ${ing.originalUnit}") },
                                        modifier = Modifier
                                            .height(26.dp)
                                            .testTag("swap_ingredient_${meal.id}_${ing.originalIngredientName}"),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SwapHoriz,
                                            contentDescription = "Zamień",
                                            modifier = Modifier.size(13.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text("Zamień", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (ing.substitution != null && !IngredientSubstitutionSupport.isExtra(ing.substitution)) {
                                    Text(
                                        text = "Oryginał: ${ing.substitution.formatOriginalForServings(shownServings)}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(start = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = WarmBrown.copy(alpha = 0.3f))

            }


        }
    }
    if (copying && viewModel != null) com.example.ui.components.CopyMealButton(viewModel, meal, showButton = false, onClosed = { copying = false })
    if (batching && viewModel != null && recipe != null) com.example.ui.components.CookedBatchButton(viewModel, meal, recipe, showButton = false, onClosed = { batching = false })
    com.example.ui.components.QuantityReviewPrompt(quantityGuard)
}

private fun buildNutritionDisplayLine(nutrition: com.example.viewmodel.ScaledMealNutrition): String {
    val parts = mutableListOf<String>()
    nutrition.calories?.let { parts.add("$it kcal") }
    if (nutrition.hasMacros) {
        nutrition.protein?.let { parts.add("B: ${it}g") }
        nutrition.carbs?.let { parts.add("W: ${it}g") }
        nutrition.fat?.let { parts.add("T: ${it}g") }
    }
    return if (parts.isEmpty()) {
        "Brak danych o wartościach odżywczych"
    } else {
        parts.joinToString(" • ") + if (nutrition.isPartial) " • część wartości szacowana" else ""
    }
}

@Composable
private fun FreshMangoPlannerStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))) {
        Column(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black, color = JuicyOrange)
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                color = GoldAccent, maxLines = 1)
        }
    }
}
