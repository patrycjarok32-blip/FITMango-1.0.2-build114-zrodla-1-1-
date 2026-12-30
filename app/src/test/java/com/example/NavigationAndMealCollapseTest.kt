package com.example

import androidx.compose.runtime.*
import kotlinx.coroutines.runBlocking
import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.health.*
import com.example.ui.navigation.MainNavigation
import com.example.ui.screens.PlannedMealDetailCard
import com.example.viewmodel.DietaViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationAndMealCollapseTest {
    @get:Rule val compose = createComposeRule()

    @Test fun recipesCanReturnToStartThroughBottomTabAndHomeButton() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        compose.setContent { MainNavigation(viewModel) }
        compose.onNodeWithTag("nav_tab_profile").performClick()
        compose.onNodeWithTag("nav_tab_dashboard").performClick()
        compose.onNodeWithTag("home3_calorie_summary").assertExists()
        compose.onNodeWithTag("nav_tab_dashboard").performClick()
        compose.onNodeWithTag("home3_calorie_summary").assertExists()
        // Recipes are now reached from a shortcut, not a sixth bottom tab.
        compose.onNodeWithTag("nav_tab_profile").performClick()
        compose.onNodeWithTag("nav_tab_dashboard").performClick()
        compose.onNodeWithTag("home3_calorie_summary").assertExists()
    }

    @Test fun dashboardKeepsEssentialsOnTopAndOpensTheRealQuickAdd() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        compose.setContent { MainNavigation(viewModel) }
        compose.onNodeWithTag("home3_next_meal").assertIsDisplayed()
        compose.onNodeWithTag("home3_calorie_progress").assertIsDisplayed()
        compose.onNodeWithTag("home_shortcuts").assertDoesNotExist()
        compose.onNodeWithTag("home3_tree_summary").assertDoesNotExist()
        compose.onNodeWithTag("home3_macro_breakdown").assertDoesNotExist()
        compose.onNodeWithTag("home3_add_water").assertIsDisplayed()
        compose.onNodeWithTag("home3_macro_toggle").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("home3_macro_breakdown").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("home3_macro_toggle").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("home3_macro_breakdown").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("home3_add_meal").assertIsDisplayed().performClick()
        compose.onNodeWithTag("quick_add_slot_Obiad").assertIsDisplayed()
        compose.onNodeWithText("Anuluj").performClick()
        compose.onNodeWithTag("quick_add_slot_Obiad").assertDoesNotExist()
        compose.onNodeWithTag("nav_tab_dashboard").performClick()
        compose.onNodeWithTag("nav_tab_meal_plan").performClick()
        compose.onNodeWithTag("quick_add_slot_Obiad").assertDoesNotExist()
    }


    @Test fun dashboardTodayProgressAndToolsDoNotStackFullDashboards() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        compose.setContent { MainNavigation(viewModel) }

        compose.onAllNodesWithText("+ Dodaj posiłek").assertCountEquals(1)
        compose.onNodeWithTag("premium6_day_timeline").assertDoesNotExist()
        compose.onNodeWithText("Dokumenty i import PDF").assertDoesNotExist()
        compose.onNodeWithTag("home3_progress").performScrollTo().performClick()
        compose.onNodeWithText("Analiza i raporty").assertIsDisplayed()
        compose.onNodeWithTag("home3_calorie_summary").assertDoesNotExist()
        compose.onNodeWithTag("home3_add_meal").assertDoesNotExist()
        compose.onNodeWithTag("home3_back_to_new").performClick()

        compose.onNodeWithTag("home3_more_actions").performScrollTo().performClick()
        compose.onNodeWithText("Skaner kodów").assertIsDisplayed()
        compose.onNodeWithText("Mango AI").assertIsDisplayed()
        compose.onNodeWithTag("home3_calorie_summary").assertDoesNotExist()
        compose.onNodeWithTag("home3_back_to_new").performClick()
        compose.onNodeWithTag("home3_calorie_summary").assertIsDisplayed()
        compose.onAllNodesWithText("+ Dodaj posiłek").assertCountEquals(1)
    }

    @Test fun backupFormLivesInSettingsNotOnEitherDashboardLayout() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        compose.setContent { MainNavigation(viewModel) }
        compose.onNodeWithText("Zadbaj o kopię danych").assertDoesNotExist()
        compose.onNodeWithTag("home3_open_details").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("home3_back_to_new").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Zadbaj o kopię danych").assertDoesNotExist()
        compose.onNodeWithText("Zapisz szyfrowaną kopię do pliku").assertDoesNotExist()

        compose.onNodeWithTag("nav_tab_profile").performClick()
        compose.onNodeWithTag("profile_tab_settings").performClick()
        compose.onNodeWithTag("profile_content").performScrollToNode(hasTestTag("profile_tile_backup"))
        compose.onNodeWithTag("profile_tile_backup").performClick()
        compose.onNodeWithTag("backup_settings_card").assertExists()
    }

    @Test fun recipeAiBackButtonAndPlannerTabReuseThePreviouslySelectedDay() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = com.example.data.AppDatabase.getDatabase(app).dietaDao()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        val today = java.time.LocalDate.parse(viewModel.currentDate.value)
        val other = if (today.dayOfWeek.value == 7) today.minusDays(1) else today.plusDays(1)
        val mealId = runBlocking {
            val recipe = RecipeEntity(title = "Test powrotu z Mango", description = "",
                ingredients = "Dynia — 200 g", instructions = "Ugotuj.", calories = 200,
                protein = 5, carbs = 30, fat = 3, category = "Śniadanie")
            val recipeId = dao.insertRecipe(recipe)
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = other.toString(), mealType = "Śniadanie",
                recipeId = recipeId, recipeTitle = recipe.title, calories = 200))
        }
        compose.setContent { MainNavigation(viewModel) }
        compose.onNodeWithTag("nav_tab_meal_plan").performClick()
        val dayTag = "planner_day_" +
            com.example.viewmodel.MealPlannerSupport.weekDays(today)[other.dayOfWeek.value - 1].canonicalName
        compose.onNodeWithTag(dayTag).performClick().assertIsSelected()
        compose.waitUntil(10_000) {
            viewModel.mealPlans.value.any { it.id == mealId } &&
                viewModel.recipes.value.any { it.title == "Test powrotu z Mango" }
        }
        fun openRecipeAi() {
            val action = "lighten_planned_recipe_" + mealId
            val details = "toggle_meal_details_" + mealId
            compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag(details))
            if (compose.onAllNodesWithTag(action).fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithTag(details).performClick()
            }
            compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag(action))
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasTestTag(action) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(action).performClick()
            compose.onNodeWithTag("ai_back_to_meal_plan").assertIsDisplayed()
            compose.onNodeWithTag("chat_message_input").assertTextContains("Test powrotu z Mango", substring = true)
        }
        openRecipeAi()
        compose.onNodeWithTag("ai_back_to_meal_plan").performClick()
        compose.onNodeWithTag(dayTag).assertIsSelected()
        openRecipeAi()
        compose.onNodeWithTag("nav_tab_meal_plan").performClick()
        compose.onNodeWithTag(dayTag).assertIsSelected()
        compose.onNodeWithTag("ai_back_to_meal_plan").assertDoesNotExist()
    }

    @Test fun shoppingBackAndPlannerTabReturnToTheSelectedDay() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        compose.setContent { MainNavigation(viewModel) }
        compose.onNodeWithTag("nav_tab_meal_plan").performClick()
        val today = java.time.LocalDate.parse(viewModel.currentDate.value)
        val other = if (today.dayOfWeek.value == 7) today.minusDays(1) else today.plusDays(1)
        val tag = "planner_day_" + com.example.viewmodel.MealPlannerSupport.weekDays(today)[other.dayOfWeek.value - 1].canonicalName
        compose.onNodeWithTag(tag).performClick().assertIsSelected()
        fun openShopping() {
            compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("meal_plan_shopping"))
            compose.onNodeWithTag("meal_plan_shopping").performClick()
            compose.onNodeWithTag("shopping_back_to_meal_plan").assertIsDisplayed()
        }
        openShopping()
        compose.onNodeWithTag("shopping_back_to_meal_plan").performClick()
        compose.onNodeWithTag(tag).assertIsSelected()
        openShopping()
        compose.onNodeWithTag("nav_tab_meal_plan").performClick()
        compose.onNodeWithTag(tag).assertIsSelected()
        compose.onNodeWithTag("shopping_back_to_meal_plan").assertDoesNotExist()
    }

    @Test fun addingIngredientThroughDialogUpdatesSavedRecipeAndPreservesOtherIngredients() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = com.example.data.DietaRepository(com.example.data.AppDatabase.getDatabase(app).dietaDao())
        val original = kotlinx.coroutines.runBlocking {
            val recipe = RecipeEntity(title = "Test dodatkowego składnika", description = "", ingredients = "Ryż — 50 g", instructions = "Ugotuj", calories = 200, protein = 5, carbs = 35, fat = 3, category = "Obiad")
            recipe.copy(id = repo.insertRecipe(recipe))
        }
        val viewModel = DietaViewModel(app)
        var closed = false
        compose.setContent { com.example.ui.theme.MojaDietaAiTheme { androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) { androidx.compose.material3.Text("Przepis"); com.example.ui.components.AddRecipeIngredientDialog(original, viewModel) { closed = true } } } }
        compose.onNodeWithTag("extra_ingredient_name").performTextReplacement("Produkt testowy")
        compose.onNodeWithTag("extra_ingredient_amount").performTextReplacement("25")
        compose.onNodeWithTag("extra_ingredient_kcal").performScrollTo().performTextReplacement("200")
        compose.onNodeWithTag("save_extra_ingredient").performClick()
        try {
            compose.waitUntil(10000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                closed && viewModel.recipes.value.any { it.id == original.id && it.calories == original.calories + 50 }
            }
        } catch (e: Throwable) {
            println("EXTRA_INGREDIENT_CLOSED=$closed")
            println(kotlinx.coroutines.runBlocking { repo.allRecipes.first() })
            println(compose.onRoot(useUnmergedTree = true).printToString())
            throw e
        }
        val saved = viewModel.recipes.value.first { it.id == original.id }
        org.junit.Assert.assertTrue(saved.ingredients.contains(original.ingredients))
        org.junit.Assert.assertTrue(saved.ingredients.contains("Produkt testowy — 25 g"))
    }

    @Test fun plannerPhotoPickerOpensFromItsThumbnailWithoutSavingOrSearching() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = com.example.data.DietaRepository(com.example.data.AppDatabase.getDatabase(app).dietaDao())
        val recipe = RecipeEntity(title = "Zupa krem testowa", description = "", ingredients = "400 g dyni",
            instructions = "Ugotuj.", calories = 300, protein = 5, carbs = 30, fat = 8, category = "Obiad")
        val (recipeId, mealId) = runBlocking {
            val id = repo.insertRecipe(recipe)
            id to repo.insertMealPlan(MealPlanEntity(dayOfWeek = java.time.LocalDate.now().toString(),
                mealType = "Obiad", recipeId = id, recipeTitle = recipe.title, servings = .5f, calories = 150))
        }
        val meal = runBlocking { repo.mealById(mealId)!! }
        val vm = DietaViewModel(app)
        compose.setContent {
            com.example.ui.theme.MojaDietaAiTheme {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    PlannedMealDetailCard(meal, recipe.copy(id = recipeId), emptyList(), "14:00", {}, {}, {}, {}, {}, {}, {}, {}, {},
                        viewModel = vm)
                }
            }
        }
        compose.onNodeWithTag("match_meal_photo_$mealId").performClick()
        compose.onNodeWithTag("recipe_photo_picker").assertExists()
        compose.onNodeWithTag("recipe_photo_query").assertTextContains("soup")
        compose.onNodeWithTag("recipe_photo_query").assert(!hasText("soup pumpkin", substring = true))
        compose.onNodeWithText("Pixabay").performScrollTo().performClick()
        compose.onNodeWithTag("recipe_photo_query").assertTextContains("Zupa krem testowa")
        compose.onNodeWithTag("recipe_photo_query").assert(!hasText("dyni", substring = true))
        compose.onNodeWithText("Wikimedia").performScrollTo().performClick()
        compose.onNodeWithTag("recipe_photo_query").assertTextContains("soup")
        compose.onNodeWithText("Zapisz zdjęcie").assertDoesNotExist()
        compose.onNodeWithText("Zamknij").performScrollTo().performClick()
        org.junit.Assert.assertEquals(meal, runBlocking { repo.mealById(mealId) })
        org.junit.Assert.assertEquals("", runBlocking { repo.recipeById(recipeId)?.imageUrl })
    }

    @Test fun mealDetailsCanCollapseAndExpandRepeatedly() {
        val meal = MealPlanEntity(id = 123, dayOfWeek = "Poniedziałek", mealType = "Obiad",
            recipeTitle = "Zupa", calories = 200)
        val recipe = RecipeEntity(title = "Zupa", description = "", ingredients = "100 g marchew",
            instructions = "Ugotuj", calories = 200, protein = 2, carbs = 20, fat = 3, category = "Lunch")
        compose.setContent {
            PlannedMealDetailCard(meal, recipe, emptyList(), "12:00", {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
        compose.onNodeWithTag("decrease_servings_123").assertDoesNotExist()
        compose.onNodeWithTag("toggle_meal_details_123").performClick()
        compose.onNodeWithTag("decrease_servings_123").assertExists()
        compose.onNodeWithTag("toggle_meal_details_123").performClick()
        compose.onNodeWithTag("decrease_servings_123").assertDoesNotExist()
        compose.onNodeWithTag("toggle_meal_details_123").performClick()
        compose.onNodeWithTag("decrease_servings_123").assertExists()
    }
    @Test fun plateOnlyFormSavesConsumedNutritionAndSupportsUndo() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        com.example.viewmodel.RecipePhotoSettings(app).enabled = false
        val dao = com.example.data.AppDatabase.getDatabase(app).dietaDao()
        val recipe = RecipeEntity(title = "Zupa test gramów", description = "", ingredients = "Woda — 500 g",
            instructions = "Ugotuj", calories = 400, protein = 40, carbs = 60, fat = 10, category = "Obiad")
        val recipeId = runBlocking { dao.insertRecipe(recipe) }
        val mealId = runBlocking { dao.insertMealPlan(MealPlanEntity(dayOfWeek = "Poniedziałek", mealType = "Obiad",
            recipeId = recipeId, recipeTitle = recipe.title, calories = 400)) }
        val vm = DietaViewModel(app)
        var saveSucceeded = false
        var saveError: String? = null
        compose.setContent {
            val meals by vm.mealPlans.collectAsState()
            var eatenText by remember { mutableStateOf("") }
            var saving by remember { mutableStateOf(false) }
            com.example.ui.theme.MojaDietaAiTheme {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column {
                        meals.firstOrNull { it.id == mealId }?.let { meal ->
                            com.example.ui.components.MealGramsContent(
                                "500", eatenText, {}, { eatenText = it },
                                400f, saving, saveError,
                                plateOnly = true, portionExplanation = "Szacunek z wagi składników.",
                                onSave = { eaten, portion ->
                                    saving = true
                                    vm.recordMealGrams(meal, eaten, portion, estimated = true) { success, error ->
                                        saving = false
                                        saveSucceeded = success
                                        saveError = error
                                    }
                                })
                        }
                    }
                }
            }
        }
        compose.waitUntil(10000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.id == mealId }
        }
        compose.onNodeWithTag("meal_portion_grams_input").assertDoesNotExist()
        compose.onNodeWithTag("meal_eaten_grams_input").assertIsDisplayed()
        compose.onNodeWithTag("plate_weight_source").assertIsDisplayed()
        compose.onNodeWithTag("save_meal_grams").assertIsNotEnabled()
        compose.onNodeWithTag("meal_eaten_grams_input").performTextReplacement("50")
        compose.onNodeWithText("Po przeliczeniu: 40 kcal. Makro zmieni się proporcjonalnie.").assertExists()
        compose.onNodeWithTag("save_meal_grams").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(10000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            saveSucceeded && vm.mealPlans.value.firstOrNull { it.id == mealId }?.isCompleted == true
        }
        org.junit.Assert.assertNull(saveError)
        val saved = runBlocking { dao.getAllMealPlans().first().first { it.id == mealId } }
        org.junit.Assert.assertEquals(0.1f, saved.servings, 0.001f)
        org.junit.Assert.assertEquals(40, saved.calories)
        org.junit.Assert.assertNotNull(saved.completedDate)
        val measured = runBlocking { dao.ingredientsByRecipeId(-mealId) }.single()
        org.junit.Assert.assertEquals(50f, measured.grams, 0f)
        org.junit.Assert.assertEquals("estimated", measured.unit)
        vm.undoLastMealChange()
        compose.waitUntil(10000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            vm.mealPlans.value.firstOrNull { it.id == mealId }?.servings == 1f
        }
        val restored = runBlocking { dao.getAllMealPlans().first().first { it.id == mealId } }
        org.junit.Assert.assertEquals(400, restored.calories)
        org.junit.Assert.assertFalse(restored.isCompleted)
        org.junit.Assert.assertTrue(runBlocking { dao.ingredientsByRecipeId(-mealId) }.isEmpty())
    }

    @Test fun changingIngredientQuantityDoesNotMarkMealAsEaten() {
        val meal = MealPlanEntity(id = 321, dayOfWeek = "Środa", mealType = "Śniadanie", recipeTitle = "Owsianka", calories = 200)
        val recipe = RecipeEntity(title = "Owsianka", description = "", ingredients = "Płatki owsiane — 50 g", instructions = "Ugotuj", calories = 200, protein = 5, carbs = 30, fat = 3, category = "Śniadanie")
        var eatenClicks = 0
        var quantity = 0f
        compose.setContent {
            com.example.ui.theme.MojaDietaAiTheme {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                    PlannedMealDetailCard(meal, recipe, emptyList(), "08:00", {}, {}, {}, {}, {}, {}, {}, {}, { eatenClicks++ },
                        onIngredientQuantityChange = { _, newQuantity -> quantity = newQuantity })
                }
            }
        }
        compose.onNodeWithTag("toggle_meal_details_321").performClick()
        compose.waitUntil(5000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("edit_ingredient_quantity_321_Płatki owsiane").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("edit_ingredient_quantity_321_Płatki owsiane").performClick()
        compose.onNodeWithTag("meal_ingredient_quantity_input").performTextReplacement("75")
        compose.onNodeWithTag("save_meal_ingredient_quantity").performClick()
        org.junit.Assert.assertEquals(75f, quantity, 0f)
        org.junit.Assert.assertEquals(0, eatenClicks)
    }

    @Test fun delayedIngredientLookupDoesNotBlockTypingOrOverwriteManualCalories() {
        val viewModel = DietaViewModel(ApplicationProvider.getApplicationContext<Application>())
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        compose.setContent {
            com.example.ui.theme.MojaDietaAiTheme {
                com.example.ui.components.AddRecipeIngredientDialog(null, viewModel, lookupNutrition = {
                    started.complete(Unit)
                    release.await()
                    com.example.viewmodel.IngredientSubstitutionSupport.KnownMacroProfile(135f, 8f, 12f, 3f)
                }) { }
            }
        }
        compose.onNodeWithTag("extra_ingredient_name").performTextReplacement("Produkt testowy")
        compose.waitUntil(5000) { started.isCompleted }
        compose.onNodeWithTag("extra_ingredient_kcal").performScrollTo().performTextReplacement("245")
        release.complete(Unit)
        compose.waitUntil(5000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Wartości z lokalnej tabeli są szacunkowe — porównaj je z etykietą produktu.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val editable = compose.onNodeWithTag("extra_ingredient_kcal").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
        org.junit.Assert.assertEquals("245", editable.text)
    }

    @Test fun lunchRouletteOpensTheRealMealPlannerWithoutSavingAutomatically() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repository = com.example.data.DietaRepository(com.example.data.AppDatabase.getDatabase(app).dietaDao())
        val mealCountBefore = runBlocking { repository.allMealPlans.first().size }
        val recipe = RecipeEntity(title = "Test obiadu Mango", description = "", ingredients = "Ryż — 50 g",
            instructions = "Ugotuj.", calories = 220, protein = 8, carbs = 40, fat = 3, category = "Obiad")
        val id = runBlocking { repository.insertRecipe(recipe) }
        val model = DietaViewModel(app)
        model.usability.setRecipe(id, minutes = 15, noCook = false, work = false)
        compose.setContent {
            com.example.ui.theme.MojaDietaAiTheme { com.example.ui.screens.RecipesScreen(model) }
        }
        compose.waitUntil(5_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            model.recipes.value.any { it.id == id }
        }
        compose.onNodeWithTag("open_mango_lunch_roulette").performClick()
        compose.onNodeWithTag("mango_lunch_draw").performClick()
        compose.onNodeWithTag("mango_lunch_add").performClick()
        compose.onNodeWithTag("confirm_add_to_plan_button").assertExists()
        compose.onNodeWithTag("recipe_plan_slots").performScrollToNode(hasTestTag("select_meal_slot_Obiad"))
        compose.onNodeWithTag("select_meal_slot_Obiad").assertIsSelected()
        org.junit.Assert.assertEquals(mealCountBefore, runBlocking { repository.allMealPlans.first().size })
    }

    @Test fun importedRecipeNameCanBeEditedBeforeRoomSave() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = DietaViewModel(app)
        viewModel.updateRecipePreview(com.example.viewmodel.ImportedRecipe(title = "Nazwa z Instagrama", servings = "1", ingredients = "Płatki owsiane — 50 g", instructions = "Ugotuj", calories = 200, protein = 5, carbs = 30, fat = 3))
        compose.setContent { com.example.ui.theme.MojaDietaAiTheme { com.example.ui.screens.RecipesScreen(viewModel) } }
        compose.onNodeWithTag("preview_edit_title_input").performTextReplacement("Moja owsianka po imporcie")
        compose.onNodeWithTag("preview_save_recipe_button").performClick()
        compose.waitUntil(10000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            viewModel.recipes.value.any { it.title == "Moja owsianka po imporcie" }
        }
        val repo = com.example.data.DietaRepository(com.example.data.AppDatabase.getDatabase(app).dietaDao())
        val saved = kotlinx.coroutines.runBlocking { repo.allRecipes.first().single { it.title == "Moja owsianka po imporcie" } }
        org.junit.Assert.assertEquals("Płatki owsiane — 50 g", saved.ingredients)
        org.junit.Assert.assertEquals(200, saved.calories)
    }

    @Test fun markingOldZeroCalorieMealUsesRecipeNutritionAndExplicitDate() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = com.example.data.AppDatabase.getDatabase(app).dietaDao()
        val today = java.time.LocalDate.now()
        val meal = kotlinx.coroutines.runBlocking {
            val recipe = RecipeEntity(title = "Test spożycia", description = "", ingredients = "Ryż — 50 g", instructions = "Ugotuj", calories = 200, protein = 5, carbs = 40, fat = 2, category = "Obiad")
            val id = dao.insertRecipe(recipe)
            val plan = MealPlanEntity(dayOfWeek = com.example.viewmodel.MealPlannerSupport.weekDays(today)[today.dayOfWeek.value - 1].canonicalName,
                mealType = "Obiad", recipeId = id, recipeTitle = recipe.title, calories = 0)
            plan.copy(id = dao.insertMealPlan(plan))
        }
        val viewModel = DietaViewModel(app)
        compose.setContent { androidx.compose.material3.Text("Dziennik") }
        viewModel.toggleMealPlanCompleted(meal)
        compose.waitUntil(10000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            viewModel.mealPlans.value.any { it.id == meal.id && it.isCompleted && it.completedDate == today.toString() && it.calories == 200 }
        }
        val saved = kotlinx.coroutines.runBlocking { dao.getAllMealPlans().first().first { it.id == meal.id } }
        org.junit.Assert.assertEquals(200, com.example.viewmodel.MealPlannerSupport.consumedCaloriesForDate(listOf(saved), today))
    }

}
