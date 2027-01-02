package com.example.ui.navigation

import com.example.ui.components.FitMangoAssetIcon
import com.example.R

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.viewmodel.DietaViewModel

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Dashboard : Screen("dashboard", "Pulpit", Icons.Outlined.RestaurantMenu)
    object MealPlan : Screen("meal_plan", "Jadłospis", Icons.Outlined.CalendarMonth)
    object Documents : Screen("documents", "Dokumenty", Icons.Outlined.PictureAsPdf)
    object AiCoach : Screen("ai_coach", "AI", Icons.Outlined.SmartToy)
    object Recipes : Screen("recipes", "Przepisy", Icons.Outlined.RestaurantMenu)
    object Shopping : Screen("shopping", "Zakupy", Icons.Outlined.ShoppingCart)
    object Progress : Screen("effects", "Postępy", Icons.Outlined.ShowChart)
    object Sport : Screen("sport", "Trening", Icons.Outlined.FitnessCenter)
    object Profile : Screen("profile", "Profil", Icons.Outlined.MoreHoriz)
}

internal fun navigationArtwork(screen: Screen): Int = when (screen) {
    Screen.Dashboard -> R.drawable.fit_ceramic_dashboard
    Screen.MealPlan -> R.drawable.fit_ceramic_meal_plan
    Screen.Documents -> R.drawable.fit_icon_pdf
    Screen.AiCoach -> R.drawable.fit_icon_ai
    Screen.Recipes -> R.drawable.fit_ceramic_recipes
    Screen.Shopping -> R.drawable.fit_icon_shopping
    Screen.Progress -> R.drawable.fit_icon_progress
    Screen.Sport -> R.drawable.fit_ceramic_training
    Screen.Profile -> R.drawable.fit_ceramic_profile
}

@Composable
fun MangoBottomNav(
    items: List<Screen>,
    currentRoute: String?,
    onNavigate: (Screen) -> Unit
) {
    val reduced = com.example.ui.components.LocalReducedMangoMotion.current
    val light = MangoAppearance.light
    fun palette(route: String) = tropicalAccent(tropicalSectionForRoute(route), light)
    fun accent(route: String): Color = palette(route).primary
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 9.dp,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .border(
                width = 1.dp,
                color = WarmBrown.copy(alpha = 0.22f),
                shape = RoundedCornerShape(30.dp)
            )
            .clip(RoundedCornerShape(30.dp))
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 4.dp, horizontal = 2.dp)
            .pointerInput(currentRoute, items) {
                var drag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onHorizontalDrag = { change, amount ->
                        drag += amount
                        change.consume()
                    },
                    onDragEnd = {
                        if (abs(drag) > 56.dp.toPx()) {
                            val current = items.indexOfFirst { it.route == currentRoute }
                            val next = (current + if (drag < 0f) 1 else -1).coerceIn(0, items.lastIndex)
                            if (current >= 0 && next != current) onNavigate(items[next])
                        }
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f }
                )
            }) {
            val slot = maxWidth / items.size.coerceAtLeast(1)
            val selectedIndex = items.indexOfFirst { it.route == currentRoute }
            val indicator by animateDpAsState(targetValue = slot * selectedIndex.coerceAtLeast(0),
                animationSpec = tween(if (reduced) 0 else 220), label = "nav_indicator")
            if (selectedIndex >= 0) Box(Modifier.offset(x = indicator, y = 4.dp).width(slot).height(36.dp)
                .padding(horizontal = 5.dp).clip(RoundedCornerShape(20.dp)).background(Brush.horizontalGradient(listOf(palette(items[selectedIndex].route).container, palette(items[selectedIndex].route).softSurface))))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            items.forEach { screen ->
                val isSelected = currentRoute == screen.route
                val scale by animateFloatAsState(
                    targetValue = if (isSelected && !reduced) 1.09f else 1f,
                    animationSpec = tween(if (reduced) 0 else 150),
                    label = "navScale"
                )
                val iconColor by animateColorAsState(
                    targetValue = if (isSelected) accent(screen.route) else GoldAccent,
                    animationSpec = tween(if (reduced) 0 else 150), label = "navIcon"
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) accent(screen.route) else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(if (reduced) 0 else 150), label = "navLabel"
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .scale(scale)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onNavigate(screen) })
                        .heightIn(min = 60.dp)
                        .padding(vertical = 4.dp)
                        .testTag("nav_tab_${screen.route}")
                ) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FitMangoAssetIcon(
                            navigationArtwork(screen),
                            modifier = Modifier.size(32.dp),
                            fallbackTint = iconColor,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = screen.title,
                        color = labelColor,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        }
    }
}

@Composable
fun MainNavigation(viewModel: DietaViewModel) {
    val reduced = com.example.ui.components.LocalReducedMangoMotion.current
    val navController = rememberNavController()
    val keyboard = LocalSoftwareKeyboardController.current
    val pendingSharedText by viewModel.pendingSharedRecipeText.collectAsState()
    val instagramShare by viewModel.incomingInstagramShare.collectAsState()
    val workoutShare by viewModel.pendingWorkoutShare.collectAsState()

    if (instagramShare != null) AlertDialog(
        onDismissRequest = { viewModel.resolveInstagramShare(null) },
        title = { Text("Importuj z Instagrama") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Co chcesz dodać do FITMango?")
                Button(onClick = { viewModel.resolveInstagramShare(true) },
                    modifier = Modifier.fillMaxWidth().testTag("shared_instagram_workout")) { Text("Trening") }
                OutlinedButton(onClick = { viewModel.resolveInstagramShare(false) },
                    modifier = Modifier.fillMaxWidth().testTag("shared_instagram_recipe")) { Text("Przepis") }
            }
        },
        confirmButton = { TextButton(onClick = { viewModel.resolveInstagramShare(null) }) { Text("Anuluj") } }
    )
    LaunchedEffect(workoutShare?.id) {
        if (workoutShare != null && navController.currentBackStackEntry?.destination?.route != Screen.Sport.route) {
            navController.navigate(Screen.Sport.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(pendingSharedText) {
        if (!pendingSharedText.isNullOrBlank()) {
            val currentRoute = navController.currentBackStackEntry?.destination?.route
            if (currentRoute != Screen.Recipes.route) {
                navController.navigate(Screen.Recipes.route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    // Five primary destinations match the Fresh Mango design.
    // Recipes, shopping and AI remain accessible through existing screens.
    val items = listOf(
        Screen.Dashboard,
        Screen.MealPlan,
        Screen.Recipes,
        Screen.Sport,
        Screen.Profile
    )

    val currentEntry by navController.currentBackStackEntryAsState()
    val activeRoute = currentEntry?.destination?.route
    val navigatePrimaryTab: (Screen) -> Unit = { screen ->
        keyboard?.hide()
        // Returning from a child screen should reuse the planner entry, including its date.
        if (screen == Screen.MealPlan &&
            navController.currentDestination?.route == Screen.AiCoach.route &&
            navController.previousBackStackEntry?.destination?.route == Screen.MealPlan.route) {
            navController.popBackStack()
        }
        if (screen == Screen.Sport &&
            navController.currentDestination?.route == Screen.AiCoach.route &&
            navController.previousBackStackEntry?.destination?.route == Screen.Sport.route) {
            navController.popBackStack()
        }
        // Shopping is a child of the planner, not part of the saved primary tab stack.
        // Pop it before handling bottom navigation, so tapping the planner cannot restore Shopping.
        if (navController.currentDestination?.route == Screen.Shopping.route) {
            navController.popBackStack()
        }
        if (navController.currentBackStackEntry?.destination?.route != screen.route) {
            navController.navigate(screen.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = screen != Screen.Dashboard
            }
        }
    }

    val openRecipeLightening: (String) -> Unit = { draft ->
        keyboard?.hide()
        navController.navigate(Screen.AiCoach.route) { launchSingleTop = true }
        navController.currentBackStackEntry?.savedStateHandle?.set("recipe_lightening_draft", draft)
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        bottomBar = {
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route
            MangoBottomNav(
                items = items,
                currentRoute = currentRoute,
                onNavigate = navigatePrimaryTab
            )
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Dashboard.route,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .pointerInput(activeRoute, items) {
                    // Swipe between the five main tabs only. Detail pages and AI forms are unaffected.
                    if (items.none { it.route == activeRoute }) return@pointerInput
                    var horizontalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { horizontalDrag = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            horizontalDrag += dragAmount
                            change.consume()
                        },
                        onDragEnd = {
                            if (abs(horizontalDrag) >= 90.dp.toPx()) {
                                val currentIndex = items.indexOfFirst { it.route == activeRoute }
                                val nextIndex = (currentIndex + if (horizontalDrag < 0f) 1 else -1)
                                    .coerceIn(0, items.lastIndex)
                                if (currentIndex >= 0 && nextIndex != currentIndex) {
                                    navigatePrimaryTab(items[nextIndex])
                                }
                            }
                            horizontalDrag = 0f
                        },
                        onDragCancel = { horizontalDrag = 0f }
                    )
                },
            enterTransition = {
                val direction = tabTransitionDirection(initialState.destination.route, targetState.destination.route)
                slideInHorizontally(tween(if (reduced) 0 else 200)) { width -> if (reduced) 0 else direction * width / 8 } + fadeIn(tween(if (reduced) 0 else 200))
            },
            exitTransition = {
                val direction = tabTransitionDirection(initialState.destination.route, targetState.destination.route)
                slideOutHorizontally(tween(if (reduced) 0 else 240)) { width -> if (reduced) 0 else -direction * width / 8 } + fadeOut(tween(if (reduced) 0 else 160))
            },
            popEnterTransition = {
                val direction = tabTransitionDirection(initialState.destination.route, targetState.destination.route, -1)
                slideInHorizontally(tween(if (reduced) 0 else 240)) { width -> if (reduced) 0 else direction * width / 8 } + fadeIn(tween(if (reduced) 0 else 200))
            },
            popExitTransition = {
                val direction = tabTransitionDirection(initialState.destination.route, targetState.destination.route, -1)
                slideOutHorizontally(tween(if (reduced) 0 else 240)) { width -> if (reduced) 0 else -direction * width / 8 } + fadeOut(tween(if (reduced) 0 else 160))
            }
        ) {
            composable(Screen.Dashboard.route) {
                TropicalSectionTheme(TropicalSection.DASHBOARD) {
                    DashboardScreen(
                        viewModel = viewModel,
                        onNavigateToAiCoach = { navController.navigate(Screen.AiCoach.route) },
                        onNavigateToRecipes = { navController.navigate(Screen.Recipes.route) },
                        onNavigateToRecipeImport = { navController.navigate("recipe_import") },
                        onNavigateToMealPlan = { navController.navigate(Screen.MealPlan.route) },
                        onQuickAddMeal = {
                            navController.navigate(Screen.MealPlan.route) { launchSingleTop = true }
                            navController.currentBackStackEntry?.savedStateHandle?.set("dashboard_quick_add", true)
                        },
                        onNavigateToNutritionFix = { navController.navigate("nutrition_fix") },
                        onNavigateToBarcodeScanner = { navController.navigate("barcode_scanner") },
                        onNavigateToProductPhoto = { navController.navigate("product_photo") },
                        onNavigateToMeasurements = { navController.navigate("measurements") },
                        onNavigateToDocuments = { navController.navigate(Screen.Documents.route) },
                        onNavigateToSport = { navController.navigate("sport") },
                        onNavigateToEffects = { navController.navigate("effects") }
                    )
                }
            }
            composable("nutrition_fix") {
                TropicalSectionTheme(TropicalSection.MEAL_PLAN) {
                    NutritionFixScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
                }
            }
            composable(Screen.MealPlan.route) { entry ->
                TropicalSectionTheme(TropicalSection.MEAL_PLAN) {
                    val openQuickAdd by entry.savedStateHandle.getStateFlow("dashboard_quick_add", false)
                        .collectAsStateWithLifecycle()
                    val auditDay by entry.savedStateHandle.getStateFlow<String?>("effects_audit_day", null)
                        .collectAsStateWithLifecycle()
                    MealPlanScreen(viewModel = viewModel, openQuickAdd = openQuickAdd,
                        auditDate = auditDay, onAuditDateOpened = { entry.savedStateHandle["effects_audit_day"] = null },
                        onQuickAddOpened = { entry.savedStateHandle["dashboard_quick_add"] = false },
                        onLightenRecipe = openRecipeLightening,
                        onEffects = { navController.navigate("effects") { launchSingleTop = true } },
                        onShopping = { navController.navigate(Screen.Shopping.route) { launchSingleTop = true } })
                }
            }
            composable(Screen.Documents.route) {
                TropicalSectionTheme(TropicalSection.RECIPES) {
                    DocumentsScreen(viewModel = viewModel, onNavigateHome = {
                        keyboard?.hide()
                        navController.navigate(Screen.Dashboard.route) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    })
                }
            }
            composable(Screen.AiCoach.route) { entry ->
                TropicalSectionTheme(TropicalSection.PROFILE) {
                    val fromMealPlan = navController.previousBackStackEntry?.destination?.route == Screen.MealPlan.route
                    val recipeDraft by entry.savedStateHandle.getStateFlow("recipe_lightening_draft", "")
                        .collectAsStateWithLifecycle()
                    val fromSport = navController.previousBackStackEntry?.destination?.route == Screen.Sport.route
                    val strengthDraft by entry.savedStateHandle.getStateFlow("strength_progression_draft", "")
                        .collectAsStateWithLifecycle()
                    AiCoachScreen(viewModel = viewModel,
                        initialDraft = strengthDraft.ifBlank { recipeDraft },
                        onInitialDraftConsumed = {
                            entry.savedStateHandle["recipe_lightening_draft"] = ""
                            entry.savedStateHandle["strength_progression_draft"] = ""
                        },
                        onBackToSport = if (fromSport) ({ navigatePrimaryTab(Screen.Sport) }) else null,
                        onBackToMealPlan = if (fromMealPlan) ({ navigatePrimaryTab(Screen.MealPlan) }) else null,
                        onEffects = { navController.navigate("effects") })
                }
            }
            composable("recipe_import") {
                TropicalSectionTheme(TropicalSection.RECIPES) {
                    RecipesScreen(viewModel = viewModel, openImportOnLaunch = true,
                        onLightenRecipe = openRecipeLightening, onNavigateHome = {
                        keyboard?.hide()
                        navController.navigate(Screen.Dashboard.route) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    })
                }
            }
            composable(Screen.Recipes.route) {
                TropicalSectionTheme(TropicalSection.RECIPES) {
                    RecipesScreen(viewModel = viewModel,
                        onLightenRecipe = openRecipeLightening, onNavigateHome = {
                        keyboard?.hide()
                        navController.navigate(Screen.Dashboard.route) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    })
                }
            }
            composable(Screen.Shopping.route) {
                TropicalSectionTheme(TropicalSection.MEAL_PLAN) {
                    ShoppingScreen(viewModel = viewModel, onBack = {
                        if (navController.currentDestination?.route == Screen.Shopping.route &&
                            !navController.popBackStack()) {
                            navController.navigate(Screen.MealPlan.route) { launchSingleTop = true }
                        }
                    })
                }
            }
            composable(Screen.Profile.route) {
                TropicalSectionTheme(TropicalSection.PROFILE) {
                    ProfileScreen(
                        viewModel = viewModel,
                        onNavigateToMeasurements = { navController.navigate("measurements") },
                        onNavigateToAiCoach = { navController.navigate(Screen.AiCoach.route) },
                        onNavigateToEffects = { navController.navigate("effects") }
                    )
                }
            }
            composable("sport") {
                TropicalSectionTheme(TropicalSection.SPORT) {
                    SportsScreen(viewModel, onBack = { navController.popBackStack() }, onAskProgressionAi = { draft ->
                        keyboard?.hide()
                        navController.navigate(Screen.AiCoach.route) { launchSingleTop = true }
                        navController.currentBackStackEntry?.savedStateHandle?.set("strength_progression_draft", draft)
                    })
                }
            }
            composable("effects") {
                TropicalSectionTheme(TropicalSection.PROFILE) {
                    EffectsScreen(viewModel, onBack = { navController.popBackStack() }, onProfile = { navController.navigate(Screen.Profile.route) }, onSport = { navController.navigate(Screen.Sport.route) }, onAi = { navController.navigate(Screen.AiCoach.route) }, onMeasurements = { navController.navigate("measurements") }, onPhotos = { navController.navigate("body_photos") },
                        onOpenMealDay = { day ->
                            navController.navigate(Screen.MealPlan.route) { launchSingleTop = true }
                            navController.currentBackStackEntry?.savedStateHandle?.set("effects_audit_day", day.toString())
                        })
                }
            }
            composable("body_photos") {
                TropicalSectionTheme(TropicalSection.PROFILE) {
                    ProfileScreen(viewModel = viewModel, initialDetail = "body_photos")
                }
            }
            composable("measurements") {
                TropicalSectionTheme(TropicalSection.PROFILE) {
                    MeasurementsScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            composable("product_photo") {
                TropicalSectionTheme(TropicalSection.MEAL_PLAN) {
                    ProductScannerScreen(viewModel = viewModel, onBack = { navController.popBackStack() }, initialPhotoMode = true)
                }
            }
            composable("barcode_scanner") {
                TropicalSectionTheme(TropicalSection.MEAL_PLAN) {
                    ProductScannerScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
                }
            }
        }
    }
}

// Match movement to the order of the bottom tabs; auxiliary screens follow push/back.
private fun tabTransitionDirection(from: String?, to: String?, fallback: Int = 1): Int {
    val tabs = listOf("dashboard", "meal_plan", "sport", "effects", "profile")
    val fromIndex = tabs.indexOf(from)
    val toIndex = tabs.indexOf(to)
    return if (fromIndex >= 0 && toIndex >= 0 && fromIndex != toIndex) {
        if (toIndex > fromIndex) 1 else -1
    } else fallback
}
