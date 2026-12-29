package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LocalFourMealPlannerTest {
    private val start = LocalDate.of(2026, 11, 9)
    private val recipes = listOf(
        RecipeEntity(id = 1, title = "Owsianka", description = "", ingredients = "Płatki, mleko", instructions = "",
            calories = 400, protein = 20, carbs = 50, fat = 12, category = "Breakfast"),
        RecipeEntity(id = 2, title = "Kanapki", description = "", ingredients = "Chleb, twaróg", instructions = "",
            calories = 250, protein = 12, carbs = 32, fat = 8, category = "II śniadanie"),
        RecipeEntity(id = 3, title = "Ryż", description = "", ingredients = "Ryż, warzywa", instructions = "",
            calories = 600, protein = 25, carbs = 80, fat = 12, category = "Lunch"),
        RecipeEntity(id = 4, title = "Sałatka", description = "", ingredients = "Sałata, fasola", instructions = "",
            calories = 400, protein = 20, carbs = 30, fat = 15, category = "Dinner")
    )

    @Test fun onlyUntouchedUneatenSingleMealsAreEligibleForReplacement() {
        fun meal(id: Long, slot: String) = MealPlanEntity(id = id, dayOfWeek = start.toString(), mealType = slot,
            recipeId = id, recipeTitle = "Danie $id", calories = 400)
        val kept = meal(1L, "Obiad")
        val edited = meal(2L, "Kolacja")
        val eaten = meal(3L, "Śniadanie").copy(isCompleted = true, completedDate = start.toString())
        val duplicated = listOf(meal(4L, "II śniadanie"), meal(5L, "2. śniadanie"))
        assertEquals(listOf(kept), LocalFourMealPlanner.replaceableMeals(start, listOf(kept, edited, eaten) + duplicated, setOf(2L)))
        val proposed = LocalFourMealPlanner.generateQuick(start, 1, recipes, listOf(eaten), 1700, onlySlots = setOf("Obiad"))
        assertEquals(listOf("Obiad"), proposed.meals.map { it.mealType })
    }

    @Test fun breakfastAndDinnerDoNotLeakAcrossSlotsAndSnackHasItsOwnSlot() {
        val breakfast = recipes[0].copy(category = "Śniadania / Lunch", title = "Śniadanie z dodatkowym tagiem")
        val snack = recipes[1].copy(category = "Przekąski / Kolacja", title = "Przekąska z dodatkowym tagiem")
        val lunch = recipes[2].copy(category = "Cookidoo: Obiad")
        val dinner = recipes[3].copy(category = "Kolacje")
        val lib = listOf(breakfast, snack, lunch, dinner)
        val expected = mapOf("Śniadanie" to breakfast.id, "Obiad" to lunch.id, "Przekąska" to snack.id, "Kolacja" to dinner.id)
        assertEquals(expected, LocalFourMealPlanner.generateQuick(start, 1, lib, emptyList(), 1700).meals
            .associate { it.mealType to it.recipeId })
        assertEquals(expected, LocalFourMealPlanner.generateDetailed(start, 1, lib, emptyList(), 1700).meals
            .associate { it.mealType to it.recipeId })
        assertNull(LocalFourMealPlanner.primarySlot("Lunchbox ideas"))
        assertEquals("Kolacja", LocalFourMealPlanner.primarySlot("Dania główne / Kolacja"))
    }

    @Test fun macroPassUsesSavedProteinAndChoosesProteinRichLunchWithoutChangingCaloriesOrCategory() {
        val lunch = recipes[2].copy(calories = 500, protein = 15, carbs = 45, fat = 10)
        val proteinLunch = lunch.copy(id = 90L, title = "Kurczak z fasolą", protein = 54)
        val wrongCategory = proteinLunch.copy(id = 91L, title = "Mocna kolacja", category = "Kolacja", protein = 68)
        val already = listOf("Śniadanie", "II śniadanie", "Kolacja").mapIndexed { idx, slot ->
            MealPlanEntity(id = 10L + idx, dayOfWeek = start.toString(), mealType = slot,
                recipeTitle = "Zapisano $idx", calories = 400, isCompleted = true)
        }
        val bare = LocalFourMealPlanner.generateQuick(start, 1, listOf(lunch), already, 1700)
        assertEquals(lunch.id, bare.meals.single().recipeId)
        val result = LocalFourMealPlanner.refineMacros(bare, listOf(lunch, proteinLunch, wrongCategory),
            already, 1700, LocalFourMealPlanner.Macros(protein = 114.0),
            existingMacros = { LocalFourMealPlanner.Macros(protein = 20.0) },
            history = emptyMap(), allowRepeats = false, structured = emptyMap())
        val selected = result.meals.single()
        assertEquals("Obiad", selected.mealType)
        assertEquals(proteinLunch.id, selected.recipeId)
        assertEquals(500, selected.calories)
        assertEquals(114.0, 60.0 + LocalFourMealPlanner.recipeMacros(proteinLunch, selected.servings)!!.protein, .001)
    }

    @Test fun generatesFourSavedRecipesForOneThreeAndSevenDays() {
        for (days in listOf(1, 3, 7)) {
            val result = LocalFourMealPlanner.generate(start, days, recipes, emptyList(), 1700)
            assertEquals(days * 4, result.size)
            assertEquals(days, result.map { it.dayOfWeek }.distinct().size)
            result.groupBy { it.dayOfWeek }.values.forEach { meals ->
                assertEquals(LocalFourMealPlanner.SLOTS.toSet(), meals.map { it.mealType }.toSet())
                assertEquals(4, meals.map { it.recipeId }.distinct().size)
                assertTrue(meals.all { meal -> recipes.any { it.id == meal.recipeId && it.title == meal.recipeTitle } })
            }
        }
    }

    @Test fun fillsOnlyMissingSlotAndPreservesExistingMeals() {
        val existing = listOf(MealPlanEntity(dayOfWeek = start.toString(), mealType = "Śniadanie",
            recipeId = 1, recipeTitle = "Owsianka", calories = 400, isCompleted = true))
        val result = LocalFourMealPlanner.generate(start, 1, recipes, existing, 1700)
        assertEquals(3, result.size)
        assertFalse(result.any { it.mealType == "Śniadanie" })
        assertEquals(4, (result + existing).map { it.mealType }.distinct().size)
    }

    @Test fun acceptsAPreparedSingleIngredientDishButNotPlainFoodWithSeasoning() {
        val plain = recipes[1].copy(title = "Jabłko", ingredients = "Jabłko, cynamon", instructions = "",
            category = "Cookidoo: 2. śniadanie", calories = 200)
        val cooked = plain.copy(id = 22, title = "Pieczone jabłko", ingredients = "Pieczone jabłko",
            instructions = "Piecz w piekarniku.", category = "Cookidoo: 2. śniadanie")
        val unpriced = recipes[2].copy(calories = 0)
        val result = LocalFourMealPlanner.generateDetailed(start, 1, listOf(plain, cooked, unpriced), emptyList(), 1700)
        assertEquals(cooked.id, result.meals.single().recipeId)
        assertEquals("II śniadanie", result.meals.single().mealType)
        assertEquals(mapOf("Obiad" to 1), result.missingCaloriesBySlot)
        assertTrue("Obiad" !in result.noRecipeBySlot)
    }

    @Test fun importedDishWithShortSummaryUsesStructuredIngredientsButProductDoesNot() {
        val dish = recipes[2].copy(ingredients = "Składniki z importu", source = "Cookidoo")
        val product = dish.copy(id = 42, title = "Produkt", source = QuickUseSupport.PRODUCT_SOURCE)
        val ingredients = listOf("Ryż", "Brokuł").map {
            com.example.data.RecipeIngredientEntity(recipeId = dish.id, foodName = it)
        }
        assertTrue(LocalFourMealPlanner.needsStructuredIngredients(dish))
        val result = LocalFourMealPlanner.generateDetailed(start, 1, listOf(dish, product), emptyList(), 1700,
            ingredientsByRecipe = mapOf(dish.id to ingredients, product.id to ingredients.map { it.copy(recipeId = product.id) }))
        assertEquals(dish.id, result.meals.single().recipeId)
        assertEquals("Obiad", result.meals.single().mealType)
    }

    @Test fun photoAndFavoriteUpdatesDoNotCancelSaveButRecipeEditsDo() {
        val expected = recipes[2].copy(description = "Porcje: 2")
        val photo = expected.copy(imageUrl = "photo.jpg", isFavorite = true,
            description = "Porcje: 2\n\nZdjęcie: nowy obraz")
        assertTrue(LocalFourMealPlanner.sameRecipeForSave(expected, photo))
        assertFalse(LocalFourMealPlanner.sameRecipeForSave(expected, photo.copy(category = "Dinner")))
        assertFalse(LocalFourMealPlanner.sameRecipeForSave(expected, photo.copy(calories = 0)))
        assertFalse(LocalFourMealPlanner.sameRecipeForSave(expected, photo.copy(description = "Porcje: 3")))
        assertFalse(LocalFourMealPlanner.sameRecipeForSave(expected, null))
    }

    @Test fun savedCaloriesAvoidIngredientEstimationForTheWholeLibrary() {
        var fallbackCalls = 0
        repeat(4000) { index ->
            assertEquals(400, LocalFourMealPlanner.caloriesForCandidate(recipes.first().copy(id = index.toLong())) {
                fallbackCalls++
                null
            })
        }
        assertEquals(0, fallbackCalls)
        assertEquals(375, LocalFourMealPlanner.caloriesForCandidate(recipes.first().copy(calories = 0)) {
            fallbackCalls++
            375
        })
        assertEquals(1, fallbackCalls)
    }

    @Test fun rejectsEmptyDatabaseWithoutInventingRecipes() {
        assertTrue(runCatching { LocalFourMealPlanner.generate(start, 1, emptyList(), emptyList(), 1700) }.isFailure)
    }

    @Test fun aBreakfastRecipeNeverFillsOtherSlotsEvenWhenRepeatsAreAllowed() {
        val result = LocalFourMealPlanner.generate(start, 1, recipes.take(1), emptyList(), 1700)
        assertEquals(listOf("Śniadanie"), result.map { it.mealType })
        assertEquals(1L, result.single().recipeId)
    }

    @Test fun independentDailyRunsRotateAgainstThePersistedPlanAndCanEventuallyReuse() {
        val alternatives = recipes + recipes.last().copy(id = 8L, title = "Omlet", calories = 460)
        val saved = mutableListOf<MealPlanEntity>()
        repeat(3) { offset ->
            val date = start.plusDays(offset.toLong())
            val result = LocalFourMealPlanner.generate(date, 1, alternatives, saved.toList(), 1700)
            saved += result
            assertEquals(4, saved.count { it.dayOfWeek == date.toString() })
        }
        val dinners = saved.filter { it.mealType == "Kolacja" }.map { it.recipeId }
        assertEquals(setOf(4L, 8L), dinners.take(2).toSet())
        assertTrue(dinners.last() in dinners.take(2))
    }

    @Test fun oneWeeklyRunAlsoRotatesAndPreservesDatedNeighbors() {
        val alternatives = recipes + listOf(
            recipes.last().copy(id = 8L, title = "Omlet", calories = 460),
            recipes.last().copy(id = 9L, title = "Zapiekanka", calories = 470, category = "Kolacje")
        )
        val existing = MealPlanEntity(dayOfWeek = start.plusDays(1).toString(), mealType = "Kolacja",
            recipeId = 4, recipeTitle = "Sałatka", calories = 400, isCompleted = true)
        val result = LocalFourMealPlanner.generate(start, 7, alternatives, listOf(existing), 1700)
        assertEquals(27, result.size)
        val dinners = result.filter { it.mealType == "Kolacja" }
        assertEquals(setOf(8L, 9L), dinners.take(2).map { it.recipeId }.toSet())
        assertTrue(dinners.none { it.dayOfWeek == existing.dayOfWeek })
        assertEquals(setOf(4L, 8L, 9L), dinners.map { it.recipeId }.toSet())
    }

    @Test fun diversityDoesNotReplaceAReasonableDinnerWithAPoorFitOrTheWrongCategory() {
        val recent = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Kolacja",
            recipeId = 4, recipeTitle = "Sałatka", calories = 400)
        val alternatives = recipes + listOf(
            recipes.last().copy(id = 8, title = "Mała porcja", calories = 90),
            recipes.last().copy(id = 9, title = "Kanapka na śniadanie", calories = 425, category = "Śniadanie"),
            recipes.last().copy(id = 10, title = "Bez kcal", calories = 0)
        )
        val dinner = LocalFourMealPlanner.generate(start, 1, alternatives, listOf(recent), 1700)
            .single { it.mealType == "Kolacja" }
        assertEquals(4L, dinner.recipeId)
    }

    @Test fun aReimportedSameTitleDoesNotCountAsADifferentDinner() {
        val recent = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Kolacja",
            recipeId = 40, recipeTitle = "  SAŁATKA ", calories = 400)
        val alternatives = recipes + listOf(
            recipes.last().copy(id = 8, title = "Sałatka", calories = 425),
            recipes.last().copy(id = 9, title = "Omlet", calories = 470)
        )
        val dinner = LocalFourMealPlanner.generate(start, 1, alternatives, listOf(recent), 1700)
            .single { it.mealType == "Kolacja" }
        assertEquals(9L, dinner.recipeId)
    }

    @Test fun aFrequentlyChosenTurkeyLunchYieldsToOtherCompatibleMainDishes() {
        val turkey = recipes[2].copy(title = "Ryż z indykiem", calories = 595)
        val fish = turkey.copy(id = 8, title = "Dorsz z ziemniakami", category = "Dania główne", calories = 445)
        val stew = turkey.copy(id = 9, title = "Gulasz warzywny", category = "Main dishes", calories = 760)
        val tinySoup = turkey.copy(id = 10, title = "Mała zupa", category = "Zupy", calories = 180)
        val options = recipes.filterNot { it.id == turkey.id } + listOf(turkey, fish, stew, tinySoup)
        val recent = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeId = turkey.id, recipeTitle = turkey.title, calories = turkey.calories)
        val dinner = MealPlanEntity(dayOfWeek = start.toString(), mealType = "Kolacja",
            recipeId = 4, recipeTitle = "Sałatka", calories = 400)
        val first = LocalFourMealPlanner.generate(start, 1, options, listOf(recent, dinner), 1700)
        val second = LocalFourMealPlanner.generate(start.plusDays(1), 1, options, listOf(recent, dinner) + first, 1700)
        assertEquals(setOf(fish.id, stew.id),
            (first + second).filter { it.mealType == "Obiad" }.map { it.recipeId }.toSet())
        assertTrue(first.none { it.mealType == "Kolacja" })
    }

    @Test fun uzuplniaTylkoBrakujacePoryWWybranychDniach() {
        fun entry(date: LocalDate, mealType: String, complete: Boolean = false) =
            MealPlanEntity(dayOfWeek = date.toString(), mealType = mealType, recipeId = 1,
                recipeTitle = "Własny posiłek", calories = 400, isCompleted = complete,
                completedDate = date.toString().takeIf { complete })
        val tomorrow = start.plusDays(1)
        val thirdDay = start.plusDays(2)
        val oldBreakfast = entry(start, "Breakfast", true).copy(dayOfWeek = "Poniedziałek")
        val todayEntries = listOf(oldBreakfast, entry(start, "Lunch"), entry(start, "Przekąska"))
        val fullTomorrow = LocalFourMealPlanner.SLOTS.map { entry(tomorrow, it) }
        val existing = todayEntries + fullTomorrow + entry(thirdDay, "Second breakfast")
        assertEquals(listOf("II śniadanie", "Kolacja"), LocalFourMealPlanner.missingSlots(start, existing))
        assertTrue(LocalFourMealPlanner.generate(tomorrow, 1, emptyList(), existing, 1700).isEmpty())
        val added = LocalFourMealPlanner.generate(start, 3, recipes, existing, 1700)
        assertEquals(listOf("II śniadanie", "Kolacja"), added.filter { it.dayOfWeek == start.toString() }.map { it.mealType })
        assertTrue(added.none { it.dayOfWeek == tomorrow.toString() })
        assertEquals(listOf("Śniadanie", "Obiad", "Kolacja"),
            added.filter { it.dayOfWeek == thirdDay.toString() }.map { it.mealType })
    }

    @Test fun mixedRunSkipsBreakDaysWithoutAddingOrChangingMealsInThem() {
        val paused = setOf(start.plusDays(1))
        val existing = listOf(MealPlanEntity(dayOfWeek = start.plusDays(1).toString(),
            mealType = "Obiad", recipeId = 3, recipeTitle = "Zapisany obiad", calories = 600))
        val result = LocalFourMealPlanner.generate(start, 3, recipes, existing, 1700, paused)
        assertEquals(8, result.size)
        assertEquals(setOf(start.toString(), start.plusDays(2).toString()), result.map { it.dayOfWeek }.toSet())
        assertTrue(LocalFourMealPlanner.generate(start.plusDays(1), 1, emptyList(), existing, 1700, paused).isEmpty())
        assertEquals("Zapisany obiad", existing.single().recipeTitle)
    }
    @Test fun givesACompatibleImportedMainDishAChanceBeforeRepeatingTurkey() {
        val turkey = recipes[2].copy(title = "Ryż z indykiem", calories = 700)
        val cookidoo = turkey.copy(id = 8, title = "Gulasz drobiowy z fasolą",
            category = "Cookidoo / Obiad", calories = 324)
        val snack = turkey.copy(id = 9, title = "Ciasto śniadaniowe", category = "Breakfast", calories = 690)
        val old = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeId = turkey.id, recipeTitle = turkey.title, calories = 700)
        val lunch = LocalFourMealPlanner.generate(start, 1,
            recipes.filterNot { it.id == turkey.id || it.id == 4L } + listOf(turkey, cookidoo, snack),
            listOf(old), 2000).single { it.mealType == "Obiad" }
        assertEquals(cookidoo.id, lunch.recipeId)
        assertTrue(lunch.servings in 0.5f..2f)
        assertEquals((324 * lunch.servings).toInt(), lunch.calories)
    }

    @Test fun refillingDeletedLunchAvoidsLastGeneratedTitleEvenForReimportedCopy() {
        val alternate = recipes[2].copy(id = 8, title = "Pieczony dorsz", calories = 570)
        val duplicate = recipes[2].copy(id = 9, title = " RYŻ ", calories = 595)
        val occupied = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }.map {
            MealPlanEntity(dayOfWeek = start.toString(), mealType = it, recipeTitle = "Zapisany posiłek", calories = 410)
        }
        val last = mapOf(LocalFourMealPlanner.historyKey(start, "Obiad") to "ryz")
        val refill = LocalFourMealPlanner.generate(start, 1, recipes + listOf(alternate, duplicate), occupied,
            1700, lastGenerated = last)
        assertEquals(listOf(alternate.id), refill.map { it.recipeId })
        assertTrue(LocalFourMealPlanner.generate(start, 1, recipes, occupied + refill, 1700,
            lastGenerated = last).isEmpty())
    }


    @Test fun importedMainTitleAndBoundedPortionsBroadenTheLunchPoolButDoNotBorrowDinner() {
        val turkey = recipes[2].copy(title = "Ryż z indykiem", calories = 700)
        val pasta = turkey.copy(id = 8L, title = "Makaron z pieczoną papryką", category = "Cookidoo / Obiad", calories = 260)
        val reserved = recipes.last().copy(id = 9L, title = "Makaron z pesto", category = "Kolacja", calories = 680)
        val occupied = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }.map { slot ->
            MealPlanEntity(dayOfWeek = start.toString(), mealType = slot, recipeTitle = "Zapisany posiłek", calories = 400)
        }
        val recent = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeId = turkey.id, recipeTitle = turkey.title, calories = 700)
        val result = LocalFourMealPlanner.generateDetailed(start, 1, listOf(turkey, pasta, reserved),
            occupied + recent, 1700)
        val lunch = result.meals.single()
        assertEquals(pasta.id, lunch.recipeId)
        assertEquals(2f, lunch.servings, 0f)
        assertEquals(520, lunch.calories)
        assertTrue(result.constrainedRepeatSlots.isEmpty())
    }

    @Test fun regeneratingOneSlotUsesAllEligibleTitlesBeforeRepeatingAndKeepsLegacyHistory() {
        val lunch = recipes[2]
        val candidates = listOf(lunch,
            lunch.copy(id = 8L, title = "Stir-fry", calories = 575),
            lunch.copy(id = 9L, title = "Soczewica", calories = 505),
            lunch.copy(id = 10L, title = "  RYŻ ", calories = 590))
        val occupied = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }.map { slot ->
            MealPlanEntity(dayOfWeek = start.toString(), mealType = slot, recipeTitle = "Zapisany posiłek", calories = 400)
        }
        val key = LocalFourMealPlanner.historyKey(start, "Obiad")
        var history = LocalFourMealPlanner.readRotationHistory("Ryż")
        assertEquals(listOf("ryz"), history)
        val selected = (1..2).map {
            val result = LocalFourMealPlanner.generateDetailed(start, 1, candidates, occupied, 1700,
                generatedHistory = mapOf(key to history), allowRepeats = false)
            val next = result.meals.single()
            assertTrue(result.constrainedRepeatSlots.isEmpty())
            history = LocalFourMealPlanner.rememberRotationTitle(history, next.recipeTitle)
            history = LocalFourMealPlanner.readRotationHistory(history.joinToString("\n"))
            RecipeCategories.normalized(next.recipeTitle)
        }
        assertEquals(setOf("stir-fry", "soczewica"), selected.toSet())
        assertEquals(3, history.size)
        val exhausted = LocalFourMealPlanner.generateDetailed(start, 1, candidates, occupied, 1700,
            generatedHistory = mapOf(key to history), allowRepeats = false)
        assertTrue(exhausted.meals.isEmpty())
        assertEquals(mapOf("Obiad" to 1), exhausted.skippedRepeatsBySlot)
        val optedIn = LocalFourMealPlanner.generateDetailed(start, 1, candidates, occupied, 1700,
            generatedHistory = mapOf(key to history), allowRepeats = true)
        assertTrue(RecipeCategories.normalized(optedIn.meals.single().recipeTitle) in history)
        assertEquals(setOf("Obiad"), optedIn.constrainedRepeatSlots)
    }

    @Test fun quickAndDetailedRegenerationRotateThroughTwentyFourDistinctDishesBeforeRepeating() {
        val lunch = recipes[2].copy(calories = 500)
        val library = List(24) { index -> lunch.copy(id = 100L + index, title = "Danie obiadowe $index") }
        val wrongCategory = lunch.copy(id = 500L, title = "Kolacja zamiast obiadu", category = "Kolacja")
        val product = lunch.copy(id = 501L, title = "Pojedynczy produkt", source = QuickUseSupport.PRODUCT_SOURCE)
        val duplicate = library.first().copy(id = 502L, title = "  DANIE OBIADOWE 0 ")
        val all = library + listOf(wrongCategory, product, duplicate)
        val occupied = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }.map { slot ->
            MealPlanEntity(dayOfWeek = start.toString(), mealType = slot, recipeTitle = "Zjedzony $slot",
                calories = 400, isCompleted = true)
        }
        val key = LocalFourMealPlanner.historyKey(start, "Obiad")
        for (quick in listOf(true, false)) {
            var history = emptyList<String>()
            var current: MealPlanEntity? = null
            val titles = mutableSetOf<String>()
            repeat(library.size) {
                val withoutCurrent = all.filterNot {
                    current != null && RecipeCategories.normalized(it.title) == RecipeCategories.normalized(current!!.recipeTitle)
                }
                val result = if (quick) LocalFourMealPlanner.generateQuick(start, 1, withoutCurrent, occupied, 1700,
                    history = mapOf(key to history), allowRepeats = true, onlySlots = setOf("Obiad"))
                else LocalFourMealPlanner.generateDetailed(start, 1, withoutCurrent, occupied, 1700,
                    generatedHistory = mapOf(key to history), allowRepeats = true, onlySlots = setOf("Obiad"))
                val next = result.meals.single()
                assertEquals("Obiad", next.mealType)
                assertTrue(next.recipeId in library.map { it.id } + duplicate.id)
                assertEquals(1700, occupied.sumOf { it.calories } + next.calories)
                assertTrue("Repeated before exhausting eligible dishes", titles.add(RecipeCategories.normalized(next.recipeTitle)))
                assertTrue(result.constrainedRepeatSlots.isEmpty())
                current = next
                history = LocalFourMealPlanner.rememberRotationTitle(history, next.recipeTitle)
                history = LocalFourMealPlanner.readRotationHistory(history.joinToString("\n"))
            }
            assertEquals(library.size, history.size)
            val remaining = all.filterNot { RecipeCategories.normalized(it.title) == history.first() }
            val exhausted = if (quick) LocalFourMealPlanner.generateQuick(start, 1, remaining, occupied, 1700,
                history = mapOf(key to history), allowRepeats = true, onlySlots = setOf("Obiad"))
            else LocalFourMealPlanner.generateDetailed(start, 1, remaining, occupied, 1700,
                generatedHistory = mapOf(key to history), allowRepeats = true, onlySlots = setOf("Obiad"))
            assertEquals(history.last(), RecipeCategories.normalized(exhausted.meals.single().recipeTitle))
            assertEquals(setOf("Obiad"), exhausted.constrainedRepeatSlots)
            val strict = if (quick) LocalFourMealPlanner.generateQuick(start, 1, remaining, occupied, 1700,
                history = mapOf(key to history), allowRepeats = false, onlySlots = setOf("Obiad"))
            else LocalFourMealPlanner.generateDetailed(start, 1, remaining, occupied, 1700,
                generatedHistory = mapOf(key to history), allowRepeats = false, onlySlots = setOf("Obiad"))
            assertTrue(strict.meals.isEmpty())
            assertEquals(mapOf("Obiad" to 1), strict.skippedRepeatsBySlot)
        }
    }

    @Test fun dialogCountReflectsDistinctEligibleDishesWithSavedCalories() {
        val dish = recipes[2]
        val distinct = List(12) { index -> dish.copy(id = 100L + index, title = "Obiad $index") }
        val duplicate = distinct.first().copy(id = 999L, title = " OBIAD 0 ")
        val unknown = dish.copy(id = 1000L, calories = 0)
        val singleProduct = dish.copy(id = 1001L, source = QuickUseSupport.PRODUCT_SOURCE)
        val uncategorized = dish.copy(id = 1002L, category = "Inne")
        assertEquals(12, LocalFourMealPlanner.savedDishCount(distinct + listOf(duplicate, unknown, singleProduct, uncategorized), emptyMap()))
    }

    @Test fun explicitlyReportsAForcedRepeatWithoutTreatingOtherCategoriesAsAnAlternative() {
        val lunch = recipes[2]
        val dinner = recipes.last().copy(title = "Makaron na kolację", category = "Dinner", calories = 595)
        val occupied = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }.map { slot ->
            MealPlanEntity(dayOfWeek = start.toString(), mealType = slot, recipeTitle = "Zapisany posiłek", calories = 400)
        }
        val key = LocalFourMealPlanner.historyKey(start, "Obiad")
        val result = LocalFourMealPlanner.generateDetailed(start, 1, listOf(lunch, dinner),
            occupied, 1700, generatedHistory = mapOf(key to listOf("ryz")))
        assertEquals(lunch.id, result.meals.single().recipeId)
        assertEquals(setOf("Obiad"), result.constrainedRepeatSlots)
    }

    @Test fun strictGenerationLeavesOnlyUnavoidableRepeatsEmptyAndAllowsExplicitOptIn() {
        val recentLunch = recipes[2]
        val slots = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }
        val occupied = slots.map { slot -> MealPlanEntity(dayOfWeek = start.toString(), mealType = slot,
            recipeTitle = "Własny zapis", calories = 400) }
        val saved = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeTitle = recentLunch.title, recipeId = recentLunch.id, calories = 600)
        val blocked = LocalFourMealPlanner.generateDetailed(start, 1, recipes, occupied + saved, 1700,
            allowRepeats = false)
        assertTrue(blocked.meals.isEmpty())
        assertEquals(mapOf("Obiad" to 1), blocked.skippedRepeatsBySlot)
        val permitted = LocalFourMealPlanner.generateDetailed(start, 1, recipes, occupied + saved, 1700,
            allowRepeats = true)
        assertEquals("Obiad", permitted.meals.single().mealType)
        assertEquals(recentLunch.id, permitted.meals.single().recipeId)
        assertEquals(setOf("Obiad"), permitted.constrainedRepeatSlots)
    }


    @Test fun inStrictModeALargerRecentDishDoesNotHideAnUnusedSmallerDish() {
        val lunch = recipes[2]
        val smaller = lunch.copy(id = 42, title = "Kanapka z warzywami", calories = 100)
        val savedLunch = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeId = lunch.id, recipeTitle = lunch.title, calories = lunch.calories)
        val result = LocalFourMealPlanner.generateDetailed(start, 1, recipes + smaller,
            listOf(savedLunch), 1700, allowRepeats = false)
        assertEquals(smaller.id, result.meals.single { it.mealType == "Obiad" }.recipeId)
        assertTrue(result.skippedRepeatsBySlot.isEmpty())
    }

    @Test fun plans1700FromA1300KcalSetUsingOnlyDishesAssignedToTheSlot() {
        val base = recipes.zip(listOf(320, 200, 480, 300)).map { (recipe, kcal) -> recipe.copy(calories = kcal) }
        val own = base[1].copy(id = 101, title = "Jogurt", ingredients = "Jogurt — 100 g",
            instructions = "Własny produkt na 100 g.", source = QuickUseSupport.PRODUCT_SOURCE, calories = 255)
        val barcode = own.copy(id = 102, source = "https://world.openfoodfacts.org/product/123", calories = 255)
        val label = own.copy(id = 103, source = "Etykieta produktu", calories = 255)
        val plain = own.copy(id = 104, source = "App", instructions = "", calories = 255)
        val unassigned = base[2].copy(id = 105, title = "Makaron z pomidorami", category = "Inne", calories = 595)
        val result = LocalFourMealPlanner.generateDetailed(start, 1, base + listOf(own, barcode, label, plain, unassigned),
            emptyList(), 1700, allowRepeats = false)
        assertEquals(base.map { it.id }, result.meals.map { it.recipeId })
        assertEquals(LocalFourMealPlanner.SLOTS, result.meals.map { it.mealType })
        assertEquals(1700, result.meals.sumOf { it.calories })
    }

    @Test fun countsActualSavedMealsAndReportsWhenTheTargetCannotBeReached() {
        val existing = LocalFourMealPlanner.SLOTS.dropLast(1).map { slot ->
            MealPlanEntity(dayOfWeek = start.toString(), mealType = slot, recipeTitle = slot, calories = 300)
        }
        val result = LocalFourMealPlanner.generateDetailed(start, 1, recipes, existing, 1700,
            existingCalories = { 400 }, allowRepeats = false)
        assertEquals("Kolacja", result.meals.single().mealType)
        assertEquals(500, result.meals.single().calories)
        assertTrue(result.farFromTargetByDay.isEmpty())
        val short = LocalFourMealPlanner.generateDetailed(start, 1, recipes.map { it.copy(calories = 100) },
            emptyList(), 1700, allowRepeats = false)
        assertEquals(mapOf(start to 800L), short.farFromTargetByDay)
    }

    @Test fun neverUsesAProductEvenIfItIsTheOnlyItemInTheMissingCategory() {
        val dinner = recipes.last().copy(source = "Etykieta produktu")
        val result = LocalFourMealPlanner.generateDetailed(start, 1, recipes.dropLast(1) + dinner,
            emptyList(), 1700, allowRepeats = true)
        assertEquals(mapOf("Kolacja" to 1), result.noRecipeBySlot)
        assertFalse(result.meals.any { it.mealType == "Kolacja" || it.recipeId == dinner.id })
    }

    @Test(timeout = 15_000L)
    fun generatesSevenDaysFromALargeLibraryWithoutFallingBackToRepeats() {
        val largeLibrary = recipes.flatMapIndexed { slot, dish ->
            List(550) { index ->
                dish.copy(id = (slot * 550 + index + 1).toLong(), title = "${dish.title} dzień $index",
                    calories = 180 + (index * 43 + slot * 47) % 970)
            }
        }
        val plan = LocalFourMealPlanner.generateDetailed(start, 7, largeLibrary, emptyList(), 1700, allowRepeats = false)
        assertEquals(28, plan.meals.size)
        assertEquals(28, plan.meals.map { it.recipeId }.distinct().size)
        assertTrue(plan.meals.groupBy { it.dayOfWeek }.values.all { day ->
            kotlin.math.abs(day.sumOf { it.calories } - 1700) <= 25
        })
    }

    @Test fun quickPickerPreservesOccupiedSlotsAndSkipsProductsAndBreakDays() {
        val breakfast = MealPlanEntity(dayOfWeek = start.toString(), mealType = "Śniadanie", recipeTitle = "Zapisany",
            calories = 450, isCompleted = true)
        val product = recipes[1].copy(id = 777, source = QuickUseSupport.PRODUCT_SOURCE, calories = 400)
        val quick = LocalFourMealPlanner.generateQuick(start, 3, recipes + product, listOf(breakfast), 1700,
            pausedDates = setOf(start.plusDays(1)))
        val first = quick.meals.filter { it.dayOfWeek == start.toString() }
        assertEquals(setOf("II śniadanie", "Obiad", "Kolacja"), first.map { it.mealType }.toSet())
        assertTrue(quick.meals.none { it.recipeId == product.id || it.dayOfWeek == start.plusDays(1).toString() })
        assertTrue(kotlin.math.abs(first.sumOf { it.calories } + breakfast.calories - 1700) <= 25)
    }

    @Test fun expiredInferenceBudgetDoesNotDiscardReadyDishesOrInventCalories() {
        val unpricedBreakfast = recipes[0].copy(id = 90L, title = "Owsianka bez kalorii", calories = 0)
        val unpricedDinner = recipes[3].copy(calories = 0)
        val budgetChecks = mutableListOf<Boolean>()
        val result = LocalFourMealPlanner.generateDetailed(start, 1,
            listOf(unpricedBreakfast, unpricedDinner) + recipes.take(3), emptyList(), 1700,
            portionCalories = { recipe, _ ->
                check(recipe.calories > 0) { "An expensive estimate ran after the budget expired" }
                recipe.calories
            },
            canInferCalories = { ready -> budgetChecks += ready; false })
        assertEquals(listOf(true, false), budgetChecks)
        assertEquals(setOf("Śniadanie", "II śniadanie", "Obiad"), result.meals.map { it.mealType }.toSet())
        assertEquals(setOf("Śniadanie", "Kolacja"), result.deferredCaloriesBySlot)
        assertTrue("Kolacja" !in result.noRecipeBySlot && "Kolacja" !in result.missingCaloriesBySlot)
    }

    @Test fun largeCatalogRefillPreservesExistingBreakfastAndHitsTheDayTarget() {
        val saved = MealPlanEntity(id = 9, dayOfWeek = start.toString(), mealType = "Śniadanie",
            recipeId = recipes.first().id, recipeTitle = recipes.first().title, calories = 400, isCompleted = true)
        val library = recipes + recipes.drop(1).flatMapIndexed { slot, dish ->
            List(350) { index ->
                dish.copy(id = 100L + slot * 350 + index, title = "${dish.title} wariant $index",
                    calories = 200 + (index * 19) % 800)
            }
        }
        val result = LocalFourMealPlanner.generateDetailed(start, 1, library, listOf(saved), 1700)
        assertEquals(setOf("II śniadanie", "Obiad", "Kolacja"), result.meals.map { it.mealType }.toSet())
        assertTrue(result.meals.all { it.dayOfWeek == saved.dayOfWeek })
        assertTrue(kotlin.math.abs(result.meals.sumOf { it.calories } + saved.calories - 1700) <= 25)
    }

    @Test fun strictWeeklyPlanningAlsoAvoidsAdjacentDeletedSuggestionsAndNewDuplicates() {
        val previous = LocalFourMealPlanner.historyKey(start.minusDays(1), "Obiad") to listOf("ryz")
        val alternative = recipes[2].copy(id = 8L, title = "Gulasz z soczewicy", calories = 550)
        val generated = LocalFourMealPlanner.generateDetailed(start, 3, recipes + alternative, emptyList(), 1700,
            generatedHistory = mapOf(previous), allowRepeats = false)
        assertEquals(listOf(alternative.id), generated.meals.filter { it.mealType == "Obiad" }.map { it.recipeId })
        assertEquals(1, generated.meals.count { it.mealType == "Śniadanie" })
        assertEquals(2, generated.skippedRepeatsBySlot["Obiad"])
        assertTrue(generated.meals.groupBy { RecipeCategories.normalized(it.recipeTitle) }.values.all { it.size == 1 })
    }
}
