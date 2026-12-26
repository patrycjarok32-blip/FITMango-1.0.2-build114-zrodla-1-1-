package com.example.ui.screens

import com.example.ui.components.FitMangoIcon as Icon

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.HealthConnectSupport
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.IngredientSubstitutionSupport
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.viewmodel.HomeDashboardLayout
import com.example.viewmodel.HomeDashboardOption
import com.example.viewmodel.HomeDashboardPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DietaViewModel,
    onNavigateToAiCoach: () -> Unit,
    onNavigateToRecipes: () -> Unit,
    onNavigateToRecipeImport: () -> Unit = onNavigateToRecipes,
    onNavigateToMealPlan: () -> Unit,
    onNavigateToNutritionFix: () -> Unit = onNavigateToMealPlan,
    onNavigateToBarcodeScanner: () -> Unit,
    onNavigateToMeasurements: () -> Unit,
    onNavigateToDocuments: () -> Unit,
    onNavigateToProductPhoto: () -> Unit = onNavigateToBarcodeScanner,
    onNavigateToSport: () -> Unit = {},
    onNavigateToEffects: () -> Unit = {},
    onQuickAddMeal: () -> Unit = onNavigateToMealPlan,
) {
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val nutritionSnapshot by viewModel.dashboardNutrition.collectAsStateWithLifecycle()
    val mealPlans by viewModel.mealPlans.collectAsStateWithLifecycle()
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val recipeIngredients by viewModel.recipeIngredients.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingAi.collectAsStateWithLifecycle()
    val healthSync by viewModel.healthConnect.healthConnectSync.collectAsStateWithLifecycle()
    val mangoOnline = com.example.ui.components.rememberMangoOnline()
    val sportsModel: com.example.viewmodel.SportsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val sportsData by sportsModel.data.collectAsStateWithLifecycle()
    val refreshing by viewModel.healthConnect.isSyncing.collectAsStateWithLifecycle()
    val habitDays by viewModel.habits.days.collectAsStateWithLifecycle()
    val waterTotal by viewModel.waterDrankMl.collectAsStateWithLifecycle()
    val creatineTaken by viewModel.creatineTakenToday.collectAsStateWithLifecycle()
    val sleepReadMessage by viewModel.healthConnect.sleepReadMessage.collectAsStateWithLifecycle()
    val bodyMeasurements by viewModel.bodyMeasurements.collectAsStateWithLifecycle()

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        viewModel.refreshCurrentDate()
        viewModel.healthConnect.refreshDashboard()
    }

    val currentDate by viewModel.currentDate.collectAsStateWithLifecycle()
    val mangoTreeStage = remember(habitDays, currentDate) {
        com.example.viewmodel.MangoPremium6.treeStage(habitDays.count { it.date <= currentDate })
    }
    val today = java.time.LocalDate.parse(currentDate)
    val nextMeal = remember(mealPlans, currentDate) { nextDashboardMeal(mealPlans, currentDate) }
    val lastMeal = remember(mealPlans, today) {
        com.example.viewmodel.MealSatietyClock.sourceForToday(mealPlans, today, System.currentTimeMillis())
    }
    val finishedAt = lastMeal?.completedAtMillis
    val satiety = remember(lastMeal, recipes, recipeIngredients) {
        mutableStateOf<com.example.viewmodel.MealSatietyEstimate?>(null)
    }
    LaunchedEffect(satiety) {
        val meal = lastMeal ?: return@LaunchedEffect
        satiety.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val recipe = recipes.firstOrNull { it.id == meal.recipeId }
                ?: recipes.firstOrNull { it.title.equals(meal.recipeTitle, ignoreCase = true) }
            val rows = recipeIngredients.filter { it.recipeId == recipe?.id || it.recipeId == -meal.id }
            com.example.viewmodel.estimateMealSatiety(
                IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, rows))
        }
    }
    val dietBreaks by viewModel.dietBreaks.ranges.collectAsStateWithLifecycle(initialValue = emptyList())
    val dietBreak = dietBreaks.firstOrNull { today in it }
    val dietPaused = dietBreak != null
    var showShortcutRepeat by rememberSaveable { mutableStateOf(false) }
    var historyDateRequest by remember { mutableStateOf<String?>(null) }
    var historyOpenRequest by remember { mutableIntStateOf(0) }
    val targetCalories = (profile?.targetCalories ?: 2000).coerceAtLeast(1)
    val consumed = nutritionSnapshot?.takeIf { it.date == currentDate }?.nutrition
        ?: com.example.viewmodel.ScaledMealNutrition(0, 0, 0, 0)
    val consumedCalories = consumed.calories ?: 0
    val incompleteNutrition = consumed.isPartial || consumed.calories == null ||
        consumed.protein == null || consumed.carbs == null || consumed.fat == null
    val reducedMangoMotion = LocalReducedMangoMotion.current
    val targetProtein = (profile?.targetProtein ?: 100).coerceAtLeast(1)
    val targetCarbs = (profile?.targetCarbs ?: 250).coerceAtLeast(1)
    val targetFat = (profile?.targetFat ?: 67).coerceAtLeast(1)

    val activity = remember(healthSync, sportsData, today) { com.example.viewmodel.CurrentActivitySupport.resolve(healthSync, sportsData, today) }

    val latestWeightValue = healthSync?.latestWeightKg?.takeIf { it > 0 }?.toFloat()
        ?: bodyMeasurements.firstOrNull()?.weightKg
        ?: profile?.currentWeightKg


    val backgroundPulse = if (reducedMangoMotion) 0.12f else {
        val backgroundMotion = rememberInfiniteTransition(label = "premium_background")
        val pulse by backgroundMotion.animateFloat(
            initialValue = 0.12f, targetValue = 0.22f,
            animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
            label = "premium_background_pulse")
        pulse
    }
    val appearanceContext = LocalContext.current
    val homePreferences = remember(appearanceContext.applicationContext) {
        HomeDashboardPreferences(appearanceContext.applicationContext)
    }
    val initialHomeLayout = remember(homePreferences) { homePreferences.read() }
    val homeLayout by homePreferences.layouts.collectAsStateWithLifecycle(initialValue = initialHomeLayout)
    LaunchedEffect(homePreferences) { homePreferences.migrateLegacyDayColors() }
    val dayColors = homeLayout[HomeDashboardOption.DAY_COLORS]
    val mangoPhase = if (dayColors) rememberMangoClockPhase() else null
    val mangoBackground = mangoPhaseTint(mangoPhase ?: MangoDayPhase.DAY)
    val layoutSnackbar = remember { SnackbarHostState() }
    val layoutUiScope = rememberCoroutineScope()
    fun saveHomeOption(option: HomeDashboardOption, enabled: Boolean) {
        viewModel.viewModelScope.launch {
            val saved = try {
                homePreferences.save(option, enabled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!saved) layoutUiScope.launch {
                layoutSnackbar.showSnackbar("Nie udało się zapisać układu Pulpitu.")
            }
        }
    }
    var pane by rememberSaveable { mutableStateOf(HomePane.TODAY) }
    fun returnToToday() {
        showShortcutRepeat = false
        historyOpenRequest = 0
        historyDateRequest = null
        pane = HomePane.TODAY
    }
    androidx.activity.compose.BackHandler(enabled = pane != HomePane.TODAY, onBack = ::returnToToday)
    val paneScroll = key(pane) { rememberScrollState() }
    Scaffold(
        snackbarHost = { SnackbarHost(layoutSnackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MangoGuide(size = 34.dp)
                        Column {
                            Text(
                                text = "FITMango",
                                fontWeight = FontWeight.Black,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
 
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val nextLight = !MangoAppearance.light
                        appearanceContext.getSharedPreferences(MangoAppearance.PREFS, 0)
                            .edit().putBoolean(MangoAppearance.KEY, nextLight).apply()
                        MangoAppearance.light = nextLight
                    }) {
                        androidx.compose.material3.Icon(
                            if (MangoAppearance.light) Icons.Default.DarkMode else Icons.Default.LightMode,
                            if (MangoAppearance.light) "Włącz ciemny motyw" else "Włącz jasny motyw",
                            tint = LeafGreen
                        )
                    }
                    IconButton(onClick = { pane = HomePane.TOOLS }) {
                        androidx.compose.material3.Icon(Icons.Default.MoreVert, "Narzędzia pulpitu")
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
                .consumeWindowInsets(padding)
                .imePadding()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(MaterialTheme.colorScheme.background, mangoBackground.copy(alpha = if (dayColors) {
                            if (reducedMangoMotion) .20f else .16f + backgroundPulse * .42f
                        } else if (reducedMangoMotion) .07f else backgroundPulse * .55f).compositeOver(MaterialTheme.colorScheme.background), MaterialTheme.colorScheme.background)
                    )
                )
                .verticalScroll(paneScroll)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {

            when (pane) {
                HomePane.TODAY -> {
                    dietBreak?.let { com.example.ui.components.DietBreakStatus(it, today, onNavigateToMealPlan) }
                    Home3Dashboard(
                        calories = consumedCalories, calorieGoal = targetCalories,
                        protein = consumed.protein, proteinGoal = targetProtein,
                        fat = consumed.fat, fatGoal = targetFat,
                        carbs = consumed.carbs, carbsGoal = targetCarbs,
                        nutritionPartial = incompleteNutrition, dietPaused = dietPaused,
                        water = waterTotal, waterGoal = habitDays.find { it.date == currentDate }?.waterGoal ?: 2500,
                        trainingNames = sportsData.plans.filter { it.date == currentDate && !it.rest }.map { it.title },
                        today = MealPlannerSupport.weekDays(today)[today.dayOfWeek.value - 1].displayWithDate,
                        nextMeal = nextMeal, satietyFinishedAt = finishedAt, satietyEstimate = satiety.value,
                        onMeal = onNavigateToMealPlan, onQuickAdd = onQuickAddMeal, onSport = onNavigateToSport,
                        activity = activity, creatineTaken = creatineTaken, tree = mangoTreeStage,
                        onAddDrink = { type, ml, onError -> viewModel.addSpecificBeverage(type, ml, onError) },
                        onMarkCreatine = { onError -> viewModel.markCreatineTaken(onError) },
                        onIntakeDetails = { pane = HomePane.INTAKE },
                        onRecoveryDetails = { pane = HomePane.HEALTH },
                        onTreeDetails = { pane = HomePane.TREE },
                        layout = homeLayout, colorPhase = mangoPhase, onLayoutChange = ::saveHomeOption,
                        onSettings = { pane = HomePane.SETTINGS }, onNutritionFix = onNavigateToNutritionFix
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = { pane = HomePane.PROGRESS }, modifier = Modifier.weight(1f).testTag("home3_progress"),
                            contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Postępy", textAlign = TextAlign.Center) }
                        TextButton(onClick = { pane = HomePane.DETAILS }, modifier = Modifier.weight(1f).testTag("home3_open_details"),
                            contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Szczegóły", textAlign = TextAlign.Center) }
                        TextButton(onClick = { pane = HomePane.TOOLS }, modifier = Modifier.weight(1f).testTag("home3_more_actions"),
                            contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Narzędzia", textAlign = TextAlign.Center) }
                    }
                    ResumeMealDraftCard(viewModel)
                    DayClosureCard(viewModel)
                    com.example.ui.components.MealUndoCard(viewModel)
                }
                HomePane.SETTINGS -> {
                    HomePaneHeader("Dostosuj pulpit", onBack = ::returnToToday)
                    HomeDashboardVisibilitySettings(homeLayout, ::saveHomeOption) { pane = HomePane.DETAILS }
                    DashboardCustomization(viewModel)
                }
                HomePane.TOOLS -> {
                    HomePaneHeader("Narzędzia", onBack = ::returnToToday)
                    if (!mangoOnline) {
                        Text("Tryb offline. Zapisy zostają dostępne, ale AI i wyszukiwanie online wymagają internetu.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (homeLayout[HomeDashboardOption.AI]) HomeLink("Mango AI", onClick = onNavigateToAiCoach)
                    HomeLink("Skaner kodów", onClick = onNavigateToBarcodeScanner)
                    HomeLink("Zdjęcie produktu", onClick = onNavigateToProductPhoto)
                    HomeLink("Importuj przepis", tag = "dashboard_import_recipe", onClick = onNavigateToRecipeImport)
                    HomeLink("Dokumenty i import PDF", onClick = onNavigateToDocuments)
                    HomeShortcutBar(
                        onAddBeverage = { type, ml, onError -> viewModel.addSpecificBeverage(type, ml, onError) },
                        onRepeatMeal = { showShortcutRepeat = true },
                        onMeasurement = onNavigateToMeasurements, onRecipes = onNavigateToRecipes,
                        onScan = onNavigateToBarcodeScanner, onSport = onNavigateToSport
                    )
                    RecentMealRepeatCard(viewModel, mealPlans, recipes, today, onNavigateToMealPlan,
                        showPicker = showShortcutRepeat, onDismissPicker = { showShortcutRepeat = false })
                    val smartSuggestions = remember(
                        targetCalories, consumedCalories, incompleteNutrition,
                        consumed.protein, targetProtein, waterTotal
                    ) {
                        com.example.viewmodel.SmartDailyRecommendations.evaluate(
                            com.example.viewmodel.SmartDailyInput(
                                calorieTarget = targetCalories,
                                consumedCalories = if (incompleteNutrition) null else consumedCalories,
                                proteinTargetGrams = targetProtein,
                                consumedProteinGrams = if (incompleteNutrition) null else consumed.protein,
                                waterConsumedMl = waterTotal,
                                waterTargetMl = 2000,
                                nutritionIsPartial = incompleteNutrition
                            )
                        )
                    }
                    val mangoNextStep = remember(today, sportsData.plans, waterTotal, consumedCalories, targetCalories) {
                        com.example.viewmodel.MangoDailyTools.nextAction(
                            today, sportsData.plans, waterTotal,
                            (targetCalories - consumedCalories).coerceAtLeast(0))
                    }
                    if (!dietPaused && homeLayout[HomeDashboardOption.AI]) Card(modifier = Modifier.fillMaxWidth().testTag("mango_daily_coach"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("🥭 Mango Coach • następny krok",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold)
                            Text(mangoNextStep, style = MaterialTheme.typography.bodyMedium)
                            val plannedTraining = sportsData.plans.any {
                                it.date == today.toString() && !it.rest && it.exercises.isNotEmpty()
                            }
                            Text(
                                com.example.viewmodel.MangoDayAssistant.message(
                                    consumedCalories, targetCalories, waterTotal, plannedTraining),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onNavigateToMealPlan) { Text("Jadłospis") }
                                TextButton(onClick = onNavigateToAiCoach) { Text("Zapytaj Mango") }
                            }
                        }
                    }
                    if (!dietPaused && smartSuggestions.isNotEmpty()) {
                        var showSmartSuggestions by rememberSaveable { mutableStateOf(false) }
                        TextButton(onClick = { showSmartSuggestions = !showSmartSuggestions },
                            modifier = Modifier.fillMaxWidth().testTag("dashboard_suggestions_toggle")) {
                            Text(if (showSmartSuggestions) "Ukryj dodatkowe wskazówki Mango ▲"
                                else "Więcej wskazówek Mango ▼")
                        }
                        if (showSmartSuggestions) Card(
                            modifier = Modifier.fillMaxWidth().testTag("smart_daily_recommendations"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Inteligentne wskazówki • Mój dzień",
                                    style = MaterialTheme.typography.titleMedium)
                                smartSuggestions.take(3).forEach { suggestion ->
                                    Column {
                                        Text(suggestion.title, fontWeight = FontWeight.SemiBold)
                                        Text(suggestion.explanation, style = MaterialTheme.typography.bodySmall)
                                        if (suggestion.id == "check_nutrition") {
                                            TextButton(
                                                onClick = onNavigateToNutritionFix,
                                                modifier = Modifier.testTag("dashboard_fix_nutrition")
                                            ) { Text("Uzupełnij lub usuń posiłek →") }
                                        }
                                    }
                                }
                                if (smartSuggestions.none { it.id == "check_nutrition" }) {
                                    TextButton(onClick = onNavigateToMealPlan) {
                                        Text("Otwórz jadłospis")
                                    }
                                }
                            }
                        }
                    }
                    TextButton(enabled = !refreshing, onClick = { viewModel.healthConnect.sync(force = true) }) {
                        Text("Odśwież Health Connect")
                    }
                    com.example.ui.components.ReleaseNotesControl(autoShow = false)
                }
                HomePane.INTAKE -> {
                    HomePaneHeader("Nawodnienie i kreatyna", onBack = ::returnToToday)
                    DailyIntakeCard(viewModel)
                }
                HomePane.TREE -> {
                    HomePaneHeader("Drzewko Mango", onBack = ::returnToToday)
                    MangoTreeCard(mangoTreeStage)
                }
                HomePane.PROGRESS, HomePane.DETAILS, HomePane.HEALTH -> {
                    val progress = pane == HomePane.PROGRESS
                    val healthOnly = pane == HomePane.HEALTH
                    HomePaneHeader(when {
                        progress -> "Postępy"
                        healthOnly -> "Aktywność i regeneracja"
                        else -> "Szczegóły dnia"
                    }, onBack = ::returnToToday)
                    if (progress) {
                        HomeLink("Pomiary", onClick = onNavigateToMeasurements)
                        HomeLink("Analiza i raporty", onClick = onNavigateToEffects)
                        if (homeLayout[HomeDashboardOption.GOAL_REVIEW] && !dietPaused) {
                            CompactStartCard("Mój cel", "", "home_goal_review") {
                                DashboardGoalReview(viewModel, bodyMeasurements, sportsData, today, profile?.goal,
                                    onNavigateToMeasurements, onNavigateToEffects)
                            }
                        }
                        if (homeLayout[HomeDashboardOption.MASCOT]) {
                            CompactStartCard("Drzewko Mango",
                                "${mangoTreeStage.recordedDays} / ${mangoTreeStage.nextMilestone} dni · ${mangoTreeStage.nextTitle}",
                                "home_tree") { MangoTreeCard(mangoTreeStage) }
                        }
                    }
                    val layoutRevision by viewModel.usability.revision.collectAsState()
                    val sectionOrder = remember(layoutRevision) { viewModel.usability.order() }
                    val sections: Map<String, @Composable () -> Unit> = linkedMapOf(
                        "checkin" to { QuickCheckinCard(viewModel) },
                        "sport" to { SportsOverviewCard(onNavigateToSport, sports = sportsModel, today = today, current = activity) },
                        "calories" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!dietPaused) com.example.ui.components.EnergyExplanationButton(viewModel, currentDate)

                            }
                        },
                        "produce" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProduceDailyCard(viewModel)

                            }
                        },
                        "health" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Health Connect Live Metrics Card
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, WarmBrown.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
                            .testTag("dashboard_health_connect_card"),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = null,
                                        tint = OrangeInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Aktywność i zdrowie",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 14.sp
                                    )
                                }
                                if (healthSync?.isConnected == true) {
                                    Text(
                                        text = "Połączono",
                                        fontSize = 11.sp,
                                        color = LeafGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Steps
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MutedSurface2
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Outlined.DirectionsWalk, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                            Text("Kroki", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontWeight = FontWeight.Bold)
                                        }
                                        val stepsText = HealthConnectSupport.formatStepsDisplay(activity.steps)
                                        Text(
                                            text = stepsText,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dashboard_steps_text")
                                        )
                                    }
                                }

                                // Calories Burned
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MutedSurface2
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, tint = OrangeInk, modifier = Modifier.size(24.dp))
                                            Text("Spalone kcal", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontWeight = FontWeight.Bold)
                                        }
                                        val calBurnedText = com.example.viewmodel.CurrentActivitySupport.calories(activity.calories)?.let { "$it kcal" } ?: "Brak danych"
                                        Text(
                                            text = calBurnedText,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dashboard_calories_burned_text")
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Weight
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MutedSurface2
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Outlined.MonitorWeight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                            Text("Aktualna waga", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontWeight = FontWeight.Bold)
                                        }
                                        val weightText = if (latestWeightValue != null && latestWeightValue > 0f) {
                                            HealthConnectSupport.formatWeightDisplay(latestWeightValue)
                                        } else {
                                            "Brak danych"
                                        }
                                        Text(
                                            text = weightText,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dashboard_weight_text")
                                        )
                                    }
                                }

                                // Sleep
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MutedSurface2
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(24.dp))
                                            Text(activity.sleepLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontWeight = FontWeight.Bold)
                                        }
                                        val sleepText = HealthConnectSupport.formatSleepDurationDisplay(activity.sleepMinutes)
                                        Text(
                                            text = sleepText,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dashboard_sleep_text")
                                        )
                                        if (activity.sleepLabel == "Sen (ostatni odczyt)") {
                                            Text(sleepReadMessage.takeIf { it.startsWith("Sen z ") }?.substringBefore(" •") ?: "Data pomiaru snu niedostępna",
                                                style = MaterialTheme.typography.labelSmall)
                                            if (sleepReadMessage.isNotBlank())
                                                Text(sleepReadMessage, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                            if (!dietPaused) HealthConnectInsights(
                                sync = healthSync,
                                eatenCalories = consumedCalories,
                                calorieGoal = targetCalories,
                                sleepMinutes = activity.sleepMinutes,
                                onSync = { viewModel.healthConnect.sync(force = true) },
                                syncing = refreshing
                            )
                        }
                    }

                            }
                        },
                        "water" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DailyIntakeCard(viewModel)
                    // The detailed intake card already shows water progress and creatine.
                    // Avoid a second progress bar and an overlaid decorative glass on small screens.

                            }
                        },
                        "suggestions" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!dietPaused) WhatToEatCard(viewModel)
                            }
                        },
                        "badges" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HabitsChallengesCard(viewModel)
                            }
                        },
                        "history" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HabitsHistoryCard(viewModel, historyDateRequest, historyOpenRequest)
                            }
                        },
                        "week" to {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    WeeklySummaryCard(viewModel, onOpenDay = { day ->
                        historyDateRequest = day
                        historyOpenRequest++
                    }, onOpenProgress = onNavigateToEffects)
                            }
                        },
                    )
                    val allowed = if (progress) setOf("week", "history", "badges")
                        else setOf("checkin", "sport", "calories", "produce", "health", "water", "suggestions")
                    val visibleSections = sectionOrder.filter { it in allowed && !viewModel.usability.hidden(it) }
                    val routedSections = when {
                        healthOnly -> listOf("health")
                        progress && historyOpenRequest > 0 && "history" !in visibleSections -> visibleSections + "history"
                        else -> visibleSections
                    }
                    routedSections.forEach { id ->
                        key(id) {
                            val section = sections[id]
                            if (section != null) {
                                val summary = when (id) {
                                    "water" -> "$waterTotal ml • woda i kreatyna"
                                    "produce" -> habitDays.find { it.date == currentDate }?.let { "${it.produceGrams} / ${it.produceGoal} g" } ?: "Dzisiejsze porcje i cel"
                                    "health" -> "${HealthConnectSupport.formatStepsDisplay(activity.steps)} kroków • sen: ${HealthConnectSupport.formatSleepDurationDisplay(activity.sleepMinutes)}"
                                    else -> ""
                                }
                                if (id == "water") StudioHydrationCards(viewModel) { section() }
                                else if (!healthOnly && id in setOf("produce", "health"))
                                    CompactStartCard(viewModel.usability.cards[id].orEmpty(), summary, id) { section() }
                                else section()
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OrangeInk)
                }
            }
        }
        }
    }
}

@Composable
fun QuickActionCard(title: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier
            .height(96.dp)
            .pressScaleEffect()
            .clickable { onClick() }
            .border(1.dp, WarmBrown.copy(alpha = 0.3f), RoundedCornerShape(20.dp)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val artwork = fitMangoIconResource(icon.name)
            if (artwork != null) {
                FitMangoAssetIcon(artwork, modifier = Modifier.size(34.dp))
            } else {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FreshMangoDestinationCard(
    title: String,
    subtitle: String,
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val accent = if (imageVector == Icons.Outlined.FitnessCenter || imageVector == Icons.Default.TrendingUp) LeafGreen else JuicyOrange
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                val artwork = fitMangoIconResource(imageVector.name)
                if (artwork != null) FitMangoAssetIcon(artwork, modifier = Modifier.size(34.dp))
                else Icon(imageVector, contentDescription = null, tint = accent, modifier = Modifier.size(34.dp))
            }
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                maxLines = 1)
            Text(subtitle, color = GoldAccent, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun FreshMangoMacroTile(
    label: String,
    value: Int,
    target: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(22.dp), color = accent.copy(alpha = 0.10f), border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.24f))) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val fraction = if (target > 0) (value.toFloat() / target).coerceIn(0f, 1f) else 0f
            val animatedFraction = mangoFloat(fraction)
            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawArc(accent.copy(alpha = 0.2f), -90f, 360f, false, style = stroke)
                    drawArc(accent, -90f, 360f * animatedFraction, false, style = stroke)
                }
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            }
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1)
            Text("$value g", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
            Text("cel $target g", fontSize = 10.sp, color = GoldAccent)
        }
    }
}

@Composable
private fun MangoHalfGauge(
    label: String, value: Int?, goal: Int?, progress: Float,
    color: Color, modifier: Modifier = Modifier, subtitle: String
) {
    val animatedProgress = mangoFloat(progress.coerceIn(0f, 1f))
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Box(Modifier.fillMaxWidth().height(84.dp), contentAlignment = Alignment.BottomCenter) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(76.dp)) {
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 9.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val diameter = minOf(size.width - 12.dp.toPx(), size.height * 1.75f)
                val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
                val left = (size.width - diameter) / 2f
                val top = size.height - diameter / 2f - 4.dp.toPx()
                drawArc(color = Color.LightGray.copy(alpha = .32f), startAngle = 180f,
                    sweepAngle = 180f, useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(left, top), size = arcSize, style = stroke)
                drawArc(color = color, startAngle = 180f,
                    sweepAngle = 180f * animatedProgress, useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(left, top), size = arcSize, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value?.toString() ?: "—", fontSize = 23.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface)
                if (goal != null) Text("z $goal", fontSize = 11.sp, color = GoldAccent)
            }
        }
        Text(subtitle, fontSize = 10.sp, color = GoldAccent, maxLines = 2,
            textAlign = TextAlign.Center, lineHeight = 12.sp)
    }
}

/** Home 3.0 is a presentation-only layer; all writes still use the existing ViewModel. */

@Composable
internal fun HomeDashboardVisibilitySettings(
    layout: HomeDashboardLayout,
    onLayoutChange: (HomeDashboardOption, Boolean) -> Unit,
    onClassic: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Widoczne na pulpicie", style = MaterialTheme.typography.titleMedium)
            val options = listOf(
                HomeDashboardOption.MACROS to "Makroskładniki",
                HomeDashboardOption.WATER to "Nawodnienie",
                HomeDashboardOption.CREATINE to "Kreatyna",
                HomeDashboardOption.ACTIVITY to "Aktywność i regeneracja",
                HomeDashboardOption.NEXT_MEAL to "Następny posiłek",
                HomeDashboardOption.AI to "Mango AI",
                HomeDashboardOption.GOAL_REVIEW to "Mój cel",
                HomeDashboardOption.MASCOT to "Drzewko Mango",
            )
            options.forEach { (option, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = layout[option],
                        onCheckedChange = { onLayoutChange(option, it) },
                        modifier = Modifier.testTag("home3_layout_${option.name}"),
                    )
                    Text(label)
                }
            }
            MangoDayPhaseSettings(layout[HomeDashboardOption.DAY_COLORS]) {
                onLayoutChange(HomeDashboardOption.DAY_COLORS, it)
            }
            TextButton(onClick = onClassic) { Text("Otwórz szczegóły dnia") }
        }
    }
}

private enum class HomePane { TODAY, PROGRESS, DETAILS, TOOLS, SETTINGS, INTAKE, HEALTH, TREE }

@Composable
private fun HomePaneHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("home3_back_to_new")) {
            androidx.compose.material3.Icon(Icons.Default.ArrowBack, contentDescription = "Wróć do Dzisiaj")
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HomeLink(title: String, tag: String = "", onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            androidx.compose.material3.Icon(Icons.Default.ChevronRight, null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Home3Dashboard(
    calories: Int, calorieGoal: Int, protein: Int?, proteinGoal: Int,
    fat: Int?, fatGoal: Int, carbs: Int?, carbsGoal: Int,
    nutritionPartial: Boolean, dietPaused: Boolean, water: Int, waterGoal: Int,
    trainingNames: List<String>, today: String, nextMeal: com.example.data.MealPlanEntity?,
    satietyFinishedAt: Long?, satietyEstimate: com.example.viewmodel.MealSatietyEstimate?,
    activity: com.example.viewmodel.CurrentActivity, creatineTaken: Boolean,
    tree: com.example.viewmodel.MangoTreeStage,
    onMeal: () -> Unit, onQuickAdd: () -> Unit, onSport: () -> Unit,
    onAddDrink: (String, Int, (String) -> Unit) -> Unit,
    onMarkCreatine: ((String) -> Unit) -> Unit,
    onIntakeDetails: () -> Unit, onRecoveryDetails: () -> Unit, onTreeDetails: () -> Unit,
    onSettings: () -> Unit, onNutritionFix: () -> Unit,
    layout: HomeDashboardLayout, colorPhase: MangoDayPhase?,
    onLayoutChange: (HomeDashboardOption, Boolean) -> Unit,
) {
    val showWater = layout[HomeDashboardOption.WATER]
    var drinkOpen by rememberSaveable(today) { mutableStateOf(false) }
    var actionError by remember(today) { mutableStateOf<String?>(null) }
    val reportError: (String) -> Unit = { actionError = it }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Dzisiaj", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(today, modifier = Modifier.testTag("dashboard_current_date"), style = MaterialTheme.typography.bodySmall)
            colorPhase?.let { phase ->
                Text(phase.label, modifier = Modifier.testTag("home_day_palette"), style = MaterialTheme.typography.labelSmall)
            }
        }
        TextButton(onClick = onSettings, modifier = Modifier.testTag("home3_customize")) { Text("Dostosuj") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onQuickAdd, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home3_add_meal"),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            Text("+ Dodaj posiłek", textAlign = TextAlign.Center)
        }
        if (showWater) OutlinedButton(onClick = { actionError = null; drinkOpen = !drinkOpen },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home3_add_drink"),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            Text(if (drinkOpen) "Zamknij napoje" else "+ Dodaj napój", textAlign = TextAlign.Center)
        }
    }
    if (showWater && drinkOpen) QuickBeverageForm(
        onDismiss = { drinkOpen = false },
        onConfirm = { type, ml ->
            if (drinkOpen) {
                drinkOpen = false
                actionError = null
                onAddDrink(type, ml, reportError)
            }
        }
    )
    val tiles = listOfNotNull("balance",
        "water".takeIf { showWater },
        "activity".takeIf { layout[HomeDashboardOption.ACTIVITY] },
        "recovery".takeIf { layout[HomeDashboardOption.ACTIVITY] },
        "creatine".takeIf { layout[HomeDashboardOption.CREATINE] },
        "tree".takeIf { layout[HomeDashboardOption.MASCOT] })
    val tileContent: @Composable (String, Modifier) -> Unit = { id, modifier ->
        when (id) {
            "balance" -> HomeMetricTile("Bilans dnia", com.example.R.drawable.fit_clay_meal,
                modifier.testTag("home3_calorie_summary")) {
                if (dietPaused) {
                    Text("Cele kalorii i makro są wstrzymane", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("$calories / $calorieGoal kcal", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(
                        progress = { (calories.toFloat() / calorieGoal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().testTag("home3_calorie_progress"))
                    if (layout[HomeDashboardOption.MACROS]) {
                        val expanded = layout[HomeDashboardOption.MACRO_DETAILS]
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = if (expanded) Modifier.testTag("home3_macro_breakdown") else Modifier) {
                            Text(homeMacro("B", protein, proteinGoal, expanded), style = MaterialTheme.typography.bodySmall)
                            Text(homeMacro("W", carbs, carbsGoal, expanded), style = MaterialTheme.typography.bodySmall)
                            Text(homeMacro("T", fat, fatGoal, expanded), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onLayoutChange(HomeDashboardOption.MACRO_DETAILS, !expanded) },
                            modifier = Modifier.testTag("home3_macro_toggle").heightIn(min = 48.dp),
                            contentPadding = PaddingValues(0.dp)) {
                            Text(if (expanded) "Ukryj cele" else "Cele makro")
                        }
                    }
                    if (nutritionPartial) {
                        TextButton(onClick = onNutritionFix, modifier = Modifier.testTag("home3_fix_nutrition"),
                            contentPadding = PaddingValues(0.dp)) {
                            Text("Niepełny bilans · uzupełnij składniki")
                        }
                    }
                }
            }
            "water" -> HomeMetricTile("Nawodnienie", com.example.R.drawable.fit_clay_water,
                modifier.testTag("home3_water_tile"), onOpen = onIntakeDetails) {
                Text("$water / $waterGoal ml", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(
                    progress = { (water.toFloat() / waterGoal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { actionError = null; onAddDrink("Woda", 250, reportError) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("home3_add_water"),
                    contentPadding = PaddingValues(0.dp)) { Text("+250 ml wody") }
            }
            "activity" -> HomeMetricTile("Aktywność", com.example.R.drawable.sport_clay_strength,
                modifier.testTag("home3_activity_tile"), onOpen = onSport) {
                val steps = activity.steps?.takeIf { it >= 0 }
                Text(steps?.let { "${HealthConnectSupport.formatStepsDisplay(it)} kroków" } ?: "Brak danych o krokach",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (trainingNames.isNotEmpty()) {
                    val first = trainingNames.first().ifBlank { "Zaplanowana sesja" }
                    val extra = trainingNames.size - 1
                    Text(if (extra == 0) first else "$first · +$extra",
                        modifier = Modifier.testTag("home3_today_training"), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Otwórz trening", style = MaterialTheme.typography.bodySmall)
                }
            }
            "recovery" -> HomeMetricTile("Regeneracja", com.example.R.drawable.fit_clay_sleep,
                modifier.testTag("home3_recovery_tile"), onOpen = onRecoveryDetails) {
                Text(HealthConnectSupport.formatSleepDurationDisplay(activity.sleepMinutes),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(activity.sleepLabel, style = MaterialTheme.typography.bodySmall)
            }
            "creatine" -> HomeMetricTile("Kreatyna", com.example.R.drawable.fit_clay_creatine,
                modifier.testTag("home3_creatine_tile"), onOpen = onIntakeDetails) {
                Text(if (creatineTaken) "5 / 5 g ✓" else "0 / 5 g",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (creatineTaken) Text("Zapisano", style = MaterialTheme.typography.bodySmall)
                else TextButton(onClick = { actionError = null; onMarkCreatine(reportError) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("home3_mark_creatine"),
                    contentPadding = PaddingValues(0.dp)) { Text("Oznacz jako przyjęte") }
            }
            "tree" -> HomeMetricTile("Drzewko Mango", com.example.R.drawable.fit_clay_mango,
                modifier.testTag("home3_tree_tile"), onOpen = onTreeDetails) {
                Text("${tree.recordedDays} / ${tree.nextMilestone} dni",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(tree.nextTitle, style = MaterialTheme.typography.bodySmall)
            }
            else -> Unit
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("home3_metrics_grid")) {
        // Keep readable labels and full-size controls before forcing a two-column layout.
        val columns = if (maxWidth >= 320.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.25f) 2 else 1
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { id -> key(id) { tileContent(id, Modifier.weight(1f)) } }
                    if (columns == 2 && row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (layout[HomeDashboardOption.NEXT_MEAL]) {
        DashboardNextMealCard(nextMeal, satietyFinishedAt, satietyEstimate, onOpenMealPlan = onMeal)
    }
}

@Composable
private fun HomeMetricTile(
    title: String, art: Int, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier.heightIn(min = 100.dp).then(
        if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier
    ), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FitMangoAssetIcon(art, modifier = Modifier.size(24.dp))
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            }
            content()
        }
    }
}

private fun homeMacro(label: String, value: Int?, goal: Int, expanded: Boolean): String {
    val amount = value?.toString() ?: "—"
    return if (expanded) "$label $amount / $goal g" else "$label $amount g"
}
