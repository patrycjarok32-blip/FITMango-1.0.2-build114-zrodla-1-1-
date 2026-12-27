package com.example.viewmodel

import com.example.viewmodel.ActivityDay

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.DietaRepository
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.health.HealthConnectAvailability
import com.example.health.HealthConnectReader
import com.example.health.HealthSyncResult
import com.example.ui.navigation.MangoBottomNav
import com.example.ui.navigation.Screen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.MealPlanScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RecipesScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import android.os.Looper
import org.junit.Before
import com.example.ai.SecureKeyStorage

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w480dp-h2400dp")
class MangoFitFinalUiPolishVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        SecureKeyStorage.init(app)
        SecureKeyStorage.setTestingMode(true)
    }

    class TestFakeHealthReader : HealthConnectReader {
        override suspend fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.Available
        override suspend fun getGrantedPermissions(): Set<String> = setOf("android.permission.health.READ_STEPS")
        override suspend fun syncAllHealthData(): HealthSyncResult = HealthSyncResult(stepsToday = 7500L, isConnected = true)
    }

    @Test
    fun testAllSevenNavigationTabs_accessibleAndRendered(): Unit = runBlocking {
        val items = listOf(
            Screen.Dashboard,
            Screen.MealPlan,
            Screen.Sport,
            Screen.Progress,
            Screen.Profile
        )
        assertEquals(5, items.size)

        var navigatedScreen: Screen? = null
        composeTestRule.setContent {
            MangoBottomNav(
                items = items,
                currentRoute = Screen.Dashboard.route,
                onNavigate = { navigatedScreen = it }
            )
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeTestRule.onNodeWithTag("nav_tab_dashboard").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_meal_plan").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_effects").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_sport").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_recipes").assertDoesNotExist()
        composeTestRule.onNodeWithTag("nav_tab_shopping").assertDoesNotExist()
        composeTestRule.onNodeWithTag("nav_tab_profile").assertIsDisplayed()

        // Click on Meal Plan tab
        composeTestRule.onNodeWithTag("nav_tab_meal_plan").performClick()
        assertEquals(Screen.MealPlan, navigatedScreen)
    }

    @Test
    fun testDashboard_calorieCards_hydration_andHealthConnect(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = TestFakeHealthReader()
        var measurementOpens = 0

        composeTestRule.setContent {
            DashboardScreen(
                viewModel = viewModel,
                onNavigateToAiCoach = {},
                onNavigateToRecipes = {},
                onNavigateToMealPlan = {},
                onNavigateToBarcodeScanner = {},
                onNavigateToMeasurements = { measurementOpens++ },
                onNavigateToDocuments = {}
            )
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeTestRule.onNodeWithTag("home_shortcut_MEASUREMENT").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home3_calorie_summary").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_add_meal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_add_water").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_metrics_grid").assertExists()
        composeTestRule.onNodeWithTag("home3_activity_tile").assertExists()
        composeTestRule.onNodeWithTag("home3_recovery_tile").assertExists()
        composeTestRule.onNodeWithTag("home3_creatine_tile").assertExists()
        composeTestRule.onNodeWithTag("home3_tree_tile").assertExists()
        val balanceBounds = composeTestRule.onNodeWithTag("home3_calorie_summary").fetchSemanticsNode().boundsInRoot
        val hydrationBounds = composeTestRule.onNodeWithTag("home3_water_tile").fetchSemanticsNode().boundsInRoot
        assertTrue(hydrationBounds.left > balanceBounds.left)
        assertEquals(balanceBounds.top, hydrationBounds.top, 1f)
        composeTestRule.onNodeWithTag("dashboard_health_connect_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("premium6_mango_tree").assertDoesNotExist()

        composeTestRule.onNodeWithTag("home3_add_drink").performClick()
        composeTestRule.onNodeWithTag("home_shortcut_drink_form").assertExists()
        composeTestRule.onNodeWithText("Kawa").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Anuluj").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("home_shortcut_drink_form").assertDoesNotExist()

        // Each tile has a direct path to the original complete details without duplicating them on Today.
        composeTestRule.onNodeWithTag("home3_water_tile").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("add_custom_drink").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_metrics_grid").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("home3_recovery_tile").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dashboard_health_connect_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("home3_tree_tile").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("premium6_mango_tree").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("home3_more_actions").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("home_shortcut_MEASUREMENT").performScrollTo().performClick()
        composeTestRule.runOnIdle { assertEquals(1, measurementOpens) }
        composeTestRule.onNodeWithTag("home3_calorie_summary").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("home3_open_details").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("compact_start_water").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("compact_start_health").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_add_meal").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("home3_calorie_summary").assertIsDisplayed()
    }

    @Test
    fun singleDailyTipLivesOnTodayAndOpensRecoveryWithoutDuplicateCoachInTools() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val today = java.time.LocalDate.now().toString()
        val existing = SportsSupport.read(app)
        SportsSupport.write(app, existing.copy(daily = listOf(ActivityDay(today, sleepMinutes = 300)), recovery = listOf(RecoveryCheck(today, 2, 4))))
        val sportsModel = SportsViewModel(app)
        // SportsViewModel loads on IO; wait for the exact persisted check-in before rendering.
        runBlocking { withTimeout(15_000) { sportsModel.data.first { it.daily.any { day -> day.date == today && day.sleepMinutes == 300L } } } }
        val viewModel = DietaViewModel(app)
        composeTestRule.setContent {
            DashboardScreen(
                viewModel = viewModel,
                onNavigateToAiCoach = {},
                onNavigateToRecipes = {},
                onNavigateToMealPlan = {},
                onNavigateToBarcodeScanner = {},
                onNavigateToMeasurements = {},
                onNavigateToDocuments = {},
                sportsModel = sportsModel
            )
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.onNodeWithTag("mango_daily_tip_text", useUnmergedTree = true)
            .performScrollTo().assertTextEquals("Szacunek regeneracji: rozważ odpoczynek lub lżejszą aktywność.")
        composeTestRule.onNodeWithTag("mango_daily_coach").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mango_daily_tip_action").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dashboard_health_connect_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("home3_more_actions").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mango_daily_coach").assertDoesNotExist()
        composeTestRule.onNodeWithTag("smart_daily_recommendations").assertDoesNotExist()
        composeTestRule.onNodeWithText("Mango AI").assertExists()
        composeTestRule.onNodeWithTag("home3_back_to_new").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mango_daily_coach").assertExists()
        assertEquals(listOf(RecoveryCheck(today, 2, 4)), SportsSupport.read(app).recovery)
        SportsSupport.write(app, existing)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h900dp")
    fun compactDashboardStacksTilesOnNarrowScreen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        composeTestRule.setContent {
            DashboardScreen(
                viewModel = viewModel,
                onNavigateToAiCoach = {},
                onNavigateToRecipes = {},
                onNavigateToMealPlan = {},
                onNavigateToBarcodeScanner = {},
                onNavigateToMeasurements = {},
                onNavigateToDocuments = {}
            )
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val balance = composeTestRule.onNodeWithTag("home3_calorie_summary").fetchSemanticsNode().boundsInRoot
        val hydration = composeTestRule.onNodeWithTag("home3_water_tile").fetchSemanticsNode().boundsInRoot
        assertEquals(balance.left, hydration.left, 1f)
        assertTrue(hydration.top > balance.top)
        composeTestRule.onNodeWithTag("home3_add_water").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home3_tree_tile").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun testRecipes_recipeCards_andIngredientsQuantityDisplay(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val repo = DietaRepository(dao)

        val recipeId = repo.insertRecipe(
            RecipeEntity(
                title = "Owsianka mango",
                description = "Pyszna owsianka na śniadanie",
                ingredients = "50 g Płatki owsiane\n150 ml Mleko migdałowe\n100 g Mango",
                instructions = "1. Zagotuj mleko.\n2. Wsyp płatki owsiane.\n3. Dodaj pokrojone mango.",
                calories = 380,
                protein = 12,
                carbs = 62,
                fat = 8,
                category = "Śniadanie",
                source = "MangoFit"
            )
        )
        repo.insertIngredient(
            RecipeIngredientEntity(
                recipeId = recipeId,
                foodName = "Płatki owsiane",
                quantity = 50f,
                unit = "g"
            )
        )

        val viewModel = DietaViewModel(app)

        composeTestRule.setContent {
            RecipesScreen(viewModel = viewModel)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeTestRule.onNodeWithText("Przepisy").assertIsDisplayed()
        // Recipe filtering is asynchronous, and the card is inside a lazy grid.
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodesWithText("Owsianka mango").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("recipes_list").performScrollToNode(hasTestTag("recipe_card_Owsianka mango"))
        composeTestRule.onNodeWithTag("recipe_card_Owsianka mango").assertIsDisplayed()
        composeTestRule.onNodeWithText("Owsianka mango").assertIsDisplayed()
    }

    @Test
    fun testWeeklyPlanner_weekdaysSelector_andMealDisplay(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val repo = DietaRepository(dao)

        repo.insertMealPlan(
            MealPlanEntity(
                dayOfWeek = "Poniedziałek",
                mealType = "Śniadanie",
                recipeTitle = "Owsianka z mango",
                calories = 380,
                servings = 1f,
                isCompleted = false
            )
        )

        val viewModel = DietaViewModel(app)

        composeTestRule.setContent {
            MealPlanScreen(viewModel = viewModel)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeTestRule.onNodeWithTag("planner_day_Poniedziałek").assertIsDisplayed()
        composeTestRule.onNodeWithTag("planner_day_Środa").assertIsDisplayed()
        composeTestRule.onNodeWithTag("planner_day_Niedziela").assertIsDisplayed()
    }

    @Test
    fun testDocuments_andShoppingScreen(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        var returnedHome = false

        composeTestRule.setContent {
            DocumentsScreen(viewModel = viewModel, onNavigateHome = { returnedHome = true })
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeTestRule.onNodeWithText("Moje Dokumenty (PDF)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Dodaj PDF").assertIsDisplayed()
        composeTestRule.onNodeWithTag("documents_home").performClick()
        assertTrue(returnedHome)
    }

    @Test
    fun testProfileScreen_healthConnectSection(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = TestFakeHealthReader()

        composeTestRule.setContent {
            ProfileScreen(viewModel = viewModel)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeTestRule.onNodeWithText("Więcej").assertIsDisplayed()
        composeTestRule.onNodeWithTag("profile_tab_profile").performClick()
        composeTestRule.onNodeWithTag("health_connect_status_text").assertDoesNotExist()
        composeTestRule.onNodeWithTag("profile_content")
            .performScrollToNode(hasTestTag("profile_tile_health"))
        composeTestRule.onNodeWithTag("profile_tile_health").performClick()
        composeTestRule.onNodeWithTag("health_connect_section_card").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("health_connect_status_text").performScrollTo().assertIsDisplayed()
    }
}
