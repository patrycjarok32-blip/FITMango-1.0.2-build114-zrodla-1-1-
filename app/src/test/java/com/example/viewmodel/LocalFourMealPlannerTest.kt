package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LocalFourMealPlannerTest {
    private val start = LocalDate.of(2026, 11, 9)
    private val recipes = listOf(
        RecipeEntity(id = 1, title = "Owsianka", description = "", ingredients = "Płatki", instructions = "",
            calories = 400, protein = 20, carbs = 50, fat = 12, category = "Breakfast"),
        RecipeEntity(id = 2, title = "Kanapki", description = "", ingredients = "Chleb", instructions = "",
            calories = 250, protein = 12, carbs = 32, fat = 8, category = "Snack"),
        RecipeEntity(id = 3, title = "Ryż", description = "", ingredients = "Ryż", instructions = "",
            calories = 600, protein = 25, carbs = 80, fat = 12, category = "Lunch"),
        RecipeEntity(id = 4, title = "Sałatka", description = "", ingredients = "Sałata", instructions = "",
            calories = 400, protein = 20, carbs = 30, fat = 15, category = "Dinner")
    )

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

    @Test fun rejectsEmptyDatabaseWithoutInventingRecipes() {
        assertTrue(runCatching { LocalFourMealPlanner.generate(start, 1, emptyList(), emptyList(), 1700) }.isFailure)
    }

    @Test fun reusesRecipesWhenDatabaseHasFewerThanFour() {
        val result = LocalFourMealPlanner.generate(start, 1, recipes.take(1), emptyList(), 1700)
        assertEquals(4, result.size)
        assertTrue(result.all { it.recipeId == 1L })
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
        assertEquals(listOf(4L, 8L, 4L), saved.filter { it.mealType == "Kolacja" }.map { it.recipeId })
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
        assertEquals(listOf(8L, 9L), dinners.take(2).map { it.recipeId })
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
        assertEquals(fish.id, first.single { it.mealType == "Obiad" }.recipeId)
        assertEquals(stew.id, second.single { it.mealType == "Obiad" }.recipeId)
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
            category = "Cookidoo / Inne", calories = 324)
        val snack = turkey.copy(id = 9, title = "Ciasto śniadaniowe", category = "Breakfast", calories = 690)
        val old = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeId = turkey.id, recipeTitle = turkey.title, calories = 700)
        val lunch = LocalFourMealPlanner.generate(start, 1,
            recipes.filterNot { it.id == turkey.id || it.id == 4L } + listOf(turkey, cookidoo, snack),
            listOf(old), 2000).single { it.mealType == "Obiad" }
        assertEquals(cookidoo.id, lunch.recipeId)
        assertEquals(1.5f, lunch.servings, 0.001f)
        assertEquals(486, lunch.calories)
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
        val pasta = turkey.copy(id = 8L, title = "Makaron z pieczoną papryką", category = "Cookidoo / Inne", calories = 260)
        val reserved = recipes.last().copy(id = 9L, title = "Makaron z pesto", category = "Kolacja", calories = 680)
        val occupied = LocalFourMealPlanner.SLOTS.filterNot { it == "Obiad" }.map { slot ->
            MealPlanEntity(dayOfWeek = start.toString(), mealType = slot, recipeTitle = "Zapisany posiłek", calories = 400)
        }
        val recent = MealPlanEntity(dayOfWeek = start.minusDays(1).toString(), mealType = "Obiad",
            recipeId = turkey.id, recipeTitle = turkey.title, calories = 700)
        val result = LocalFourMealPlanner.generateDetailed(start, 1, listOf(turkey, pasta, reserved),
            occupied + recent, 2000)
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
        assertEquals(listOf("stir-fry", "soczewica"), selected)
        assertEquals(3, history.size)
        val exhausted = LocalFourMealPlanner.generateDetailed(start, 1, candidates, occupied, 1700,
            generatedHistory = mapOf(key to history), allowRepeats = false)
        assertTrue(exhausted.meals.isEmpty())
        assertEquals(mapOf("Obiad" to 1), exhausted.skippedRepeatsBySlot)
        val optedIn = LocalFourMealPlanner.generateDetailed(start, 1, candidates, occupied, 1700,
            generatedHistory = mapOf(key to history), allowRepeats = true)
        assertEquals("ryz", RecipeCategories.normalized(optedIn.meals.single().recipeTitle))
        assertEquals(setOf("Obiad"), optedIn.constrainedRepeatSlots)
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
