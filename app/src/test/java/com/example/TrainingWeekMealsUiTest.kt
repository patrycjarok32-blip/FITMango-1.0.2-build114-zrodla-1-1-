package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.UserProfileEntity
import com.example.ui.components.MealFinishConfirmation
import com.example.ui.screens.MealPlanScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportsData
import com.example.viewmodel.SportsSupport
import com.example.viewmodel.SportsViewModel
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrainingWeekMealsUiTest {
    @get:Rule val compose = createComposeRule()
    private var viewModel: DietaViewModel? = null
    private var sportViewModel: SportsViewModel? = null

    @Before fun isolatePlannerFixtures() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) { AppDatabase.getDatabase(app).clearAllTables() }
        SportsSupport.write(app, SportsData())
    }

    @After fun stopPlanner() {
        viewModel?.viewModelScope?.cancel()
        sportViewModel?.viewModelScope?.cancel()
    }

    @Test fun plannerRecipePickerUsesLatestTextAndAddsOnlyTheChosenRecipe() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val sample = RecipeEntity(title = "Zupa z dyni", ingredients = "Dynia", description = "",
            instructions = "Ugotuj.", calories = 400, protein = 10, carbs = 50, fat = 12, category = "Obiad")
        val (soupId, oatsId) = runBlocking(Dispatchers.IO) {
            dao.insertRecipe(sample) to dao.insertRecipe(sample.copy(
                title = "Owsianka z jabłkiem", ingredients = "Płatki i jabłko", category = "Śniadanie"))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("fresh_mango_quick_add").performClick()
        compose.onNodeWithTag("quick_add_slot_Obiad").performClick()
        val search = compose.onNodeWithTag("planner_recipe_search")
        search.performTextReplacement("zupa")
        search.performTextReplacement("ows")
        search.performTextReplacement("owsianka jablko")
        waitFor(hasTestTag("pick_recipe_$oatsId"))
        compose.onNodeWithTag("pick_recipe_$soupId").assertDoesNotExist()
        assertTrue(runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }.isEmpty())
        compose.onNodeWithTag("pick_recipe_$oatsId").performClick()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.mealType == "Obiad" && it.recipeId == oatsId }
        }
    }

    @Test fun markingAMealAgainUsesTheEnteredTimeInsteadOfTheTap() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val zone = java.time.ZoneId.systemDefault()
        val sample = java.time.ZonedDateTime.now(zone)
        val date = sample.toLocalDate().toString()
        val entered = sample.toLocalTime().minusMinutes(15).let {
            if (it > sample.toLocalTime()) java.time.LocalTime.MIDNIGHT else it.withSecond(0).withNano(0)
        }
        val expected = requireNotNull(com.example.viewmodel.MealSatietyClock.enteredTime(
            date, entered.hour.toString(), entered.minute.toString(), sample.toInstant().toEpochMilli(), zone))
        val mealId = runBlocking(Dispatchers.IO) {
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Śniadanie",
                recipeTitle = "Owsianka testowa", calories = 485, isCompleted = true,
                completedDate = date, completedAtMillis = sample.toInstant().toEpochMilli()))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val showConfirm = androidx.compose.runtime.mutableStateOf(false)
        val target = requireNotNull(runBlocking(Dispatchers.IO) { dao.mealById(mealId) })
        compose.setContent {
            MojaDietaAiTheme {
                if (showConfirm.value) {
                    MealFinishConfirmation(target.recipeTitle, sample.toLocalDate(), sample.toLocalDate(),
                        onDismiss = { showConfirm.value = false },
                        onSave = { time, done -> vm.markMealPlanCompletedAt(target, date, time, done) })
                }
            }
        }
        compose.runOnIdle { vm.toggleMealPlanCompleted(target) }
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.id == mealId && !it.isCompleted && it.completedAtMillis == null } &&
                mealId !in vm.mealStatusBusy.value
        }
        compose.runOnIdle { showConfirm.value = true }
        compose.onNodeWithTag("confirm_eaten_save").assertIsNotEnabled()
        assertFalse(requireNotNull(runBlocking(Dispatchers.IO) { dao.mealById(mealId) }).isCompleted)
        compose.onNodeWithTag("confirm_eaten_hour").performTextInput(entered.hour.toString())
        compose.onNodeWithTag("confirm_eaten_minute").performTextInput(entered.minute.toString())
        compose.onNodeWithTag("confirm_eaten_save").performClick()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.id == mealId && it.isCompleted && it.completedAtMillis == expected }
        }
    }

    @Test fun todayKeepsDayClockAndOpensNextMealDetailsOrCompletionDirectly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val date = LocalDate.now().toString()
        val previous = RecipeEntity(title = "Zjedzona zupa", ingredients = "Dynia", description = "",
            instructions = "", calories = 485, protein = 22, carbs = 52, fat = 16, category = "Lunch", source = "Cookidoo")
        val upcomingId = runBlocking(Dispatchers.IO) {
            val previousId = dao.insertRecipe(previous)
            val breakfastId = dao.insertRecipe(previous.copy(title = "Planowane śniadanie", category = "Breakfast"))
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Obiad",
                recipeTitle = previous.title, recipeId = previousId, servings = 1f, calories = 485,
                isCompleted = true, completedDate = date, completedAtMillis = System.currentTimeMillis() - 60_000))
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Śniadanie",
                recipeTitle = "Planowane śniadanie", recipeId = breakfastId, servings = 1f, calories = 485))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        val category = hasTestTag("meal_category_section_Śniadanie")
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.id == upcomingId }
        }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(category)
        val inlineClock = hasTestTag("meal_satiety_inline_clock") and
            hasAnyAncestor(hasTestTag("planned_meal_card_$upcomingId"))
        compose.onNode(inlineClock).assertDoesNotExist()
        compose.onNodeWithTag("meal_satiety_day_clock").assertIsDisplayed()
        val completedTag = "toggle_eaten_$upcomingId"
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag(completedTag))
        compose.onNodeWithTag(completedTag).performClick()
        compose.onNodeWithTag("confirm_eaten_no_time").assertExists()
        compose.onNodeWithText("Anuluj").performClick()
        assertFalse(requireNotNull(runBlocking(Dispatchers.IO) { dao.mealById(upcomingId) }).isCompleted)
        val detailsTag = "toggle_meal_details_$upcomingId"
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag(detailsTag))
        compose.onNodeWithTag(detailsTag).performClick()
        waitFor(inlineClock)
        compose.onNode(inlineClock).assertExists()
        compose.onNodeWithTag("meal_satiety_day_clock").assertIsDisplayed()
    }

    @Test fun dayClockExplainsMissingTimeAndStartsAfterAnActualTimeIsEnteredWithNoNextMeal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val now = java.time.ZonedDateTime.now()
        val date = now.toLocalDate().toString()
        val saved = runBlocking(Dispatchers.IO) {
            val recipe = dao.insertRecipe(RecipeEntity(title = "Zupa krem", description = "",
                ingredients = "Dynia, mleko", instructions = "Ugotuj.", calories = 485,
                protein = 22, carbs = 52, fat = 16, category = "Obiad", source = "Cookidoo"))
            val id = dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Obiad",
                recipeTitle = "Zupa krem", recipeId = recipe, calories = 485, isCompleted = true, completedDate = date))
            requireNotNull(dao.mealById(id))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        waitFor(hasTestTag("meal_satiety_day_hint"))
        compose.onNodeWithTag("meal_satiety_day_hint").assertIsDisplayed()
        compose.onNodeWithText("Ustaw godzinę").performClick()
        waitFor(hasText("Zjedzone posiłki"))
        compose.runOnIdle { vm.saveMealFinishTime(saved, now.hour.toString(), now.minute.toString()) { _, _ -> } }
        compose.onNodeWithText("Zamknij").performClick()
        waitFor(hasTestTag("meal_satiety_day_clock"))
        compose.onNodeWithTag("meal_satiety_day_clock").assertExists()
    }

    @Test fun proposalsFollowWorkoutInPlannerButNeverSaveOnTheirOwn() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val date = LocalDate.now().toString()
        val dinner = RecipeEntity(title = "Testowa kolacja sportowa", description = "",
            ingredients = "Ryż", instructions = "Ugotuj.", calories = 450,
            protein = 10, carbs = 80, fat = 4, category = "Kolacja")
        val (dinnerId, originalId) = runBlocking(Dispatchers.IO) {
            dao.insertRecipe(dinner) to dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Obiad",
                recipeTitle = "Zapisany obiad testowy", servings = .5f, calories = 500))
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        val run = SportPlan(date, "Long Run testowy", false, category = "Cardio")
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("training_week_toggle"))
        compose.onNodeWithTag("training_week_toggle").performClick()
        waitFor(hasTestTag("training_week_suggestion_$dinnerId"))
        compose.runOnIdle { sport.saveTrainingWeek(listOf(run)) {} }
        compose.waitUntil(10_000) { sport.data.value.plans.any { it.title == run.title } }
        waitFor(hasText("Long Run testowy", substring = true))
        waitFor(hasText("Cardio: pierwszeństwo", substring = true))
        assertEquals(before, runBlocking(Dispatchers.IO) { dao.mealPlansDirect() })

        compose.onNodeWithTag("training_week_review").performScrollTo().performClick()
        compose.onNodeWithTag("training_week_save").performClick()
        waitFor(hasText("Posiłki dodane:", substring = true))
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertEquals(before.single { it.id == originalId }, after.single { it.id == originalId })
        val savedDinner = after.single { it.dayOfWeek == date && it.recipeId == dinnerId }
        assertEquals("Kolacja", savedDinner.mealType)
        assertEquals(1f, savedDinner.servings, 0f)
        val duplicate = runBlocking(Dispatchers.IO) {
            dao.insertTrainingWeekMeals(listOf(savedDinner.copy(id = 0L)))
        }
        assertEquals(0, duplicate)
    }

    @Test fun addsJustTheSelectedTrainingRecipeToTheDisplayedDateAndMeal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val date = LocalDate.now().toString()
        fun recipe(title: String, category: String) = RecipeEntity(
            title = title, description = "", ingredients = "Ryż", instructions = "Ugotuj.",
            calories = 450, protein = 20, carbs = 80, fat = 4, category = category,
        )
        val (smoothie, dinner) = runBlocking(Dispatchers.IO) {
            val smoothie = dao.insertRecipe(recipe("Testowy koktajl po treningu", "Przekąska"))
            val dinner = dao.insertRecipe(recipe("Testowa sałatka po treningu", "Kolacja"))
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Obiad",
                recipeTitle = "Własny obiad", servings = .5f, calories = 500))
            smoothie to dinner
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        SportsSupport.write(app, SportsData(plans = listOf(
            SportPlan(date, "LEGS testowy", false, category = "Siłowy")
        )))
        val vm = DietaViewModel(app).also { viewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("training_week_toggle"))
        compose.onNodeWithTag("training_week_toggle").performClick()
        val addSmoothie = "training_week_add_${date}_II śniadanie_$smoothie"
        val addDinner = "training_week_add_${date}_Kolacja_$dinner"
        waitFor(hasTestTag(addSmoothie))
        compose.onNodeWithTag(addDinner).assertExists()
        assertEquals(before, runBlocking(Dispatchers.IO) { dao.mealPlansDirect() })

        compose.onNodeWithTag(addSmoothie).performScrollTo().performClick()
        waitFor(hasText("Posiłki dodane: 1", substring = true))
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertTrue(after.containsAll(before))
        val added = (after - before.toSet()).single()
        assertEquals(date, added.dayOfWeek)
        assertEquals("II śniadanie", added.mealType)
        assertEquals(smoothie, added.recipeId)
        assertEquals(1f, added.servings, 0f)
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag(addDinner).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag(addSmoothie).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun generateButtonAddsOnlyTheMissingLunchAndRotatesAwayFromTurkey() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now()
        val turkey = RecipeEntity(title = "Ryż z indykiem", description = "",
            ingredients = "Ryż, indyk", instructions = "Ugotuj.", calories = 700,
            protein = 35, carbs = 70, fat = 20, category = "Obiad")
        val alternativeId = runBlocking(Dispatchers.IO) {
            val previousId = dao.insertRecipe(turkey)
            val nextId = dao.insertRecipe(turkey.copy(title = "Makaron z pieczoną papryką", calories = 530, category = "Cookidoo / Obiad"))
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.minusDays(1).toString(), mealType = "Obiad",
                recipeId = previousId, recipeTitle = turkey.title, calories = 700))
            for (slot in listOf("Breakfast", "II śniadanie", "Kolacja")) {
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.toString(), mealType = slot,
                    recipeTitle = "Zapisany posiłek", calories = 400, isCompleted = true, completedDate = today.toString()))
            }
            nextId
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        waitFor(hasText("Brakuje: Obiad."))
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.dayOfWeek == today.toString() && it.recipeId == alternativeId }
        }
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertTrue(after.containsAll(before))
        val added = (after - before.toSet()).single()
        assertEquals("Obiad", added.mealType)
        assertEquals(alternativeId, added.recipeId)
        assertEquals(1.5f, added.servings, 0f)
        assertEquals(1995, after.filter { it.dayOfWeek == today.toString() }.sumOf { it.calories })

        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        waitFor(hasText("Na ten dzień wszystkie pory są już uzupełnione."))
        compose.onNodeWithText("Uzupełnij ten dzień").assertIsNotEnabled()
    }

    @Test fun generateButtonUsesThe1700KcalDayTargetWithoutPickingProducts() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val day = LocalDate.now().toString()
        val dishIds = runBlocking(Dispatchers.IO) {
            dao.saveUserProfile(UserProfileEntity(targetCalories = 1700))
            val ingredients = listOf("Płatki, mleko", "Chleb, twaróg", "Kasza, kurczak", "Sałata, fasola")
            val titles = listOf("Owsianka testowa", "Kanapki testowe", "Kasza z kurczakiem", "Sałatka z fasolą")
            val categories = listOf("Śniadanie", "II śniadanie", "Obiad", "Kolacja")
            val calories = listOf(320, 200, 480, 300)
            dao.insertRecipe(RecipeEntity(title = "Jogurt naturalny", description = "Produkt z etykiety",
                ingredients = "Jogurt — 100 g", instructions = "Produkt gotowy do spożycia.", calories = 255,
                protein = 10, carbs = 20, fat = 5, category = "II śniadanie", source = "Etykieta produktu"))
            titles.indices.map { index ->
                dao.insertRecipe(RecipeEntity(title = titles[index], description = "", ingredients = ingredients[index],
                    instructions = "Przygotuj składniki.", calories = calories[index], protein = 20, carbs = 25,
                    fat = 10, category = categories[index]))
            }.toSet()
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.count { it.dayOfWeek == day } == 4
        }
        val meals = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }.filter { it.dayOfWeek == day }
        assertEquals(dishIds, meals.map { it.recipeId }.toSet())
        assertEquals(1700, meals.sumOf { it.calories })
        waitFor(hasText("W planie: 1700 kcal", substring = true))
    }

    @Test fun generatorFillsTheMissingLunchWithARepeatByDefaultButCanBeStrict() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now()
        val recipe = RecipeEntity(title = "Testowy indyk z ryżem", description = "",
            ingredients = "Ryż, indyk", instructions = "", calories = 650,
            protein = 35, carbs = 65, fat = 20, category = "Lunch")
        val id = runBlocking(Dispatchers.IO) {
            val lunch = dao.insertRecipe(recipe)
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.minusDays(1).toString(), mealType = "Obiad",
                recipeId = lunch, recipeTitle = recipe.title, calories = 650))
            for (slot in listOf("Śniadanie", "II śniadanie", "Kolacja")) {
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.toString(), mealType = slot,
                    recipeTitle = "Zapisany posiłek", calories = 400))
            }
            lunch
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        waitFor(hasText("Brakuje: Obiad."))
        compose.onNodeWithTag("planner_allow_repeats").assertIsOn().performClick()
        compose.onNodeWithTag("planner_allow_repeats").assertIsOff()
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        waitFor(hasText("Bez powtórek:", substring = true))
        assertEquals(before, runBlocking(Dispatchers.IO) { dao.mealPlansDirect() })

        compose.onNodeWithTag("planner_generate_local").performClick()
        compose.onNodeWithTag("planner_allow_repeats").assertIsOn()
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.dayOfWeek == today.toString() && it.mealType == "Obiad" && it.recipeId == id }
        }
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertTrue(after.containsAll(before))
        assertEquals(id, (after - before.toSet()).single().recipeId)
        waitFor(hasText("Powtórzono przepis (Obiad)", substring = true))
    }

    @Test fun generatorShowsWhyNothingWasAddedInsteadOfLeavingTheSpinnerRunning() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        runBlocking(Dispatchers.IO) {
            dao.insertRecipe(RecipeEntity(title = "Jogurt gotowy", description = "Produkt z etykiety",
                ingredients = "Jogurt — 100 g", instructions = "Produkt gotowy do spożycia.", calories = 100,
                protein = 5, carbs = 10, fat = 3, category = "II śniadanie", source = "Etykieta produktu"))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        waitFor(hasText("Nie dodano żadnej potrawy.", substring = true))
        waitFor(hasText("Nie znaleziono pełnych potraw przypisanych do:", substring = true))
        compose.onNodeWithTag("planner_generation_progress").assertDoesNotExist()
        compose.onNodeWithTag("meal_plan_lazy_column").performTouchInput { swipeUp() }
        compose.onNodeWithTag("planner_rotation_notice").assertIsDisplayed()
        assertTrue(runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }.isEmpty())
    }

    @Test fun pressingGenerateSavesTheQuickPlanWhenOptionalWorkHasNoTimeLeft() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now().toString()
        val categories = listOf("Śniadanie", "II śniadanie", "Obiad", "Kolacja")
        val ids = runBlocking(Dispatchers.IO) {
            categories.mapIndexed { index, category ->
                dao.insertRecipe(RecipeEntity(title = "Domowe danie $index", description = "",
                    ingredients = "Ryż, brokuł", instructions = "", calories = 90,
                    protein = 4, carbs = 10, fat = 3, category = category))
            }
        }
        // Budget 0 deterministically simulates a timeout of both optional stages.
        val vm = DietaViewModel(app, 0L, 0L).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        waitFor(hasText("Zapisano z wartościami przepisów bez ponownego przeliczenia składników.", substring = true))
        compose.onNodeWithTag("planner_generation_progress").assertDoesNotExist()
        val saved = runBlocking(Dispatchers.IO) { dao.mealPlansDirect().filter { it.dayOfWeek == today } }
        assertEquals(categories.toSet(), saved.map { it.mealType }.toSet())
        assertEquals(ids.toSet(), saved.map { it.recipeId }.toSet())
        assertTrue(saved.all { it.calories > 0 })
    }

    @Test fun generateUsesSavedProteinGoalAndNeverBorrowsFromDinner() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now().toString()
        val expected = runBlocking(Dispatchers.IO) {
            dao.saveUserProfile(com.example.data.UserProfileEntity(targetCalories = 1700, targetProtein = 114,
                targetCarbs = 0, targetFat = 0))
            val base = RecipeEntity(title = "Zapisane śniadanie", description = "", ingredients = "Mleko, płatki",
                instructions = "", calories = 400, protein = 20, carbs = 35, fat = 10, category = "Śniadanie")
            val baseId = dao.insertRecipe(base)
            listOf("Śniadanie", "II śniadanie", "Kolacja").forEach { slot ->
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = today, mealType = slot,
                    recipeId = baseId, recipeTitle = base.title, calories = 400))
            }
            val low = base.copy(title = "Sałatka z makaronem", category = "Obiad", calories = 500, protein = 15)
            dao.insertRecipe(low)
            dao.insertRecipe(low.copy(title = "Kolacja białkowa", category = "Kolacja / Obiad", protein = 57))
            dao.insertRecipe(low.copy(title = "Kurczak z fasolą", protein = 54))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        waitFor(hasText("Brakuje: Obiad."))
        compose.onNodeWithText("Uzupełnij ten dzień").performClick()
        waitFor(hasText("B 114/114 g", substring = true))
        val saved = runBlocking(Dispatchers.IO) { dao.mealPlansDirect().filter { it.dayOfWeek == today } }
        assertEquals(4, saved.size)
        assertEquals(expected, saved.single { it.mealType == "Obiad" }.recipeId)
        assertEquals(1700, saved.sumOf { it.calories })
    }

    @Test fun regenerateReplacesOnlyTheMarkedUneatenMealAndNeverAddsOtherSlots() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now().toString()
        val (oldId, newRecipeId, savedBreakfast) = runBlocking(Dispatchers.IO) {
            val breakfast = RecipeEntity(title = "Zjedzona owsianka", description = "", ingredients = "Płatki, mleko",
                instructions = "", calories = 400, protein = 20, carbs = 45, fat = 12, category = "Śniadanie")
            val breakfastId = dao.insertRecipe(breakfast)
            val eaten = MealPlanEntity(dayOfWeek = today, mealType = "Śniadanie", recipeId = breakfastId,
                recipeTitle = breakfast.title, calories = 400, isCompleted = true, completedDate = today)
            val eatenId = dao.insertMealPlan(eaten)
            val lunch = breakfast.copy(title = "Stary obiad", category = "Obiad", ingredients = "Ryż, kurczak")
            val lunchId = dao.insertRecipe(lunch)
            val replacementId = dao.insertRecipe(lunch.copy(title = "Świeży obiad"))
            val plannedId = dao.insertMealPlan(MealPlanEntity(dayOfWeek = today, mealType = "Obiad",
                recipeId = lunchId, recipeTitle = lunch.title, calories = 400))
            Triple(plannedId, replacementId, eaten.copy(id = eatenId))
        }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        compose.onNodeWithTag("planner_regenerate").performClick()
        compose.onNodeWithTag("planner_replace_${savedBreakfast.id}").assertDoesNotExist()
        compose.onNodeWithTag("planner_replace_$oldId").performClick()
        compose.onNodeWithTag("planner_confirm_regenerate").performClick()
        waitFor(hasText("Wymieniono potrawy: 1.", substring = true))
        val meals = runBlocking(Dispatchers.IO) { dao.mealPlansDirect().filter { it.dayOfWeek == today } }
        assertEquals(2, meals.size)
        assertEquals(savedBreakfast, meals.single { it.mealType == "Śniadanie" })
        assertEquals(newRecipeId, meals.single { it.mealType == "Obiad" }.recipeId)
        assertTrue(meals.none { it.id == oldId })
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
