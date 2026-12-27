package com.example

import android.content.Context
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.ui.components.MealSatietyEditor
import com.example.ui.components.MealSatietyEstimateLine
import com.example.ui.components.MealSatietyHint
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.MealSatietyClock
import com.example.viewmodel.MealSatietyEstimate
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.ScaledMealNutrition
import com.example.viewmodel.estimateMealSatiety
import com.example.viewmodel.MealSatietyJournal
import com.example.viewmodel.MealSatietyNote
import com.example.viewmodel.MealSatietySupport
import com.example.viewmodel.SatietyBand
import com.example.viewmodel.SatietySummary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MealSatietyTest {
    @get:Rule val compose = createComposeRule()
    private val day = "2026-12-07"
    private val meal = MealPlanEntity(1, day, "Obiad", 9, "Zupa", 1f, 320, true, day)
    private val recipe = RecipeEntity(9, "Zupa", "", "Soczewica", "", 320, 25, 40, 5, "Lunch")
    private val ingredient = RecipeIngredientEntity(id = 1, recipeId = 9, foodName = "Soczewica")

    @Test fun glycemicReferencesDistinguishKnownFoodsWithoutGuessingTheMealIndex() {
        val context = com.example.viewmodel.MealGlycemicContext
        assertEquals(listOf("Gotowana soczewica: zwykle niższy IG"), context.referenceLabels(listOf("Gotowana soczewica")))
        assertEquals(listOf("Płatki kukurydziane: często wyższy IG"), context.referenceLabels(listOf("Płatki kukurydziane", "Mleko")))
        assertEquals(listOf("Biały chleb pszenny: często wyższy IG"),
            context.referenceLabels(listOf("Biały chleb pszenny", "Feta", "Pomidor")))
        assertTrue(context.referenceLabels(listOf("Ryż", "Zupa z soczewicy", "Pieczywo")).isEmpty())
    }

    @Test fun dishGiIsCarbWeightedAndPartialDataDoesNotPretendToCoverTheDish() {
        fun item(name: String, grams: Float?) = com.example.viewmodel.ResolvedMealIngredientItem(
            name, name, grams, "g", name, grams, "g")
        val context = com.example.viewmodel.MealGlycemicContext
        val bread = item("Biały chleb pszenny", 50f)
        val tomato = item("Pomidor", 50f)
        val feta = item("Feta", 20f)
        val sandwich = context.estimate(listOf(bread, tomato, feta), 25)
        assertEquals(75, sandwich.index)
        assertTrue(sandwich.wholeDish)
        val lentils = item("Gotowana soczewica", 100f)
        val blended = context.estimate(listOf(bread, lentils), null)
        assertEquals(60, blended.index)
        assertTrue(blended.wholeDish)
        val partial = context.estimate(listOf(bread, item("Nierozpoznany sos", null)), 43)
        assertEquals(75, partial.index)
        assertFalse(partial.wholeDish)
        assertTrue(partial.coveragePercent!! in 53..55)
        assertEquals(listOf("Nierozpoznany sos"), partial.missing)
        assertNull(context.estimate(listOf(item("Pieczywo", 50f)), 25).index)
        assertNull(context.estimate(listOf(item("Biały chleb pszenny", null)), 25).index)
        assertTrue(context.estimate(listOf(item("Oliwa z oliwek", 10f)), 0).noCarbs)
    }

    @Test fun oatPuddingShowsPartialIndexWithoutGuessingTheMilkAlternative() {
        fun item(name: String, weight: Float, unit: String) = com.example.viewmodel.ResolvedMealIngredientItem(
            name, name, weight, unit, name, weight, unit)
        val unknownMilk = "Mleko 1.5% lub napój roślinny"
        val cocoa = "Niskotłuszczowe kakao"
        val result = com.example.viewmodel.MealGlycemicContext.estimate(
            listOf(item("Płatki owsiane", 45f, "g"), item(unknownMilk, 100f, "ml"), item(cocoa, 5f, "g")), 41)
        assertEquals(55, result.index)
        assertEquals(63, result.coveragePercent)
        assertFalse(result.wholeDish)
        assertEquals(listOf(unknownMilk, cocoa), result.missing)
        compose.setContent {
            MojaDietaAiTheme { MealSatietyEstimateLine(null, glycemic = result) }
        }
        compose.onNodeWithText("Szacowany IG rozpoznanej części: ok. 55", substring = true).assertExists()
    }

    @Test fun explicitLowFatCowMilkInMlAndSpecificOatTypesGetSeparateReferences() {
        fun item(name: String, weight: Float, unit: String) = com.example.viewmodel.ResolvedMealIngredientItem(
            name, name, weight, unit, name, weight, unit)
        val context = com.example.viewmodel.MealGlycemicContext
        val milk = context.estimate(listOf(item("Mleko 1,5%", 100f, "ml")), null)
        assertEquals(35, milk.index)
        assertTrue(milk.wholeDish)
        assertEquals(80, context.estimate(listOf(item("Płatki owsiane błyskawiczne", 30f, "g")), null).index)
        assertNull(context.estimate(listOf(item("Płatki owsiane z czekoladą", 30f, "g")), null).index)
        assertNull(context.estimate(listOf(item("Mleko 1.5% lub napój roślinny", 100f, "ml")), 5).index)
    }

    @Test fun savedRecipesFromEveryImportSourceUseTheSameIngredientsForGi() {
        val sources = listOf("App", "Cookidoo", "https://cookidoo.pl/recipes/recipe/pl/r1",
            "Instagram", "https://www.instagram.com/p/test/", "PDF", "Zdjęcie OCR",
            "https://example.com/przepis", "Tekst", "AI")
        val context = com.example.viewmodel.MealGlycemicContext
        for (source in sources) {
            val saved = recipe.copy(source = source, ingredients = "50 g płatków owsianych", carbs = 29)
            val fromLibrary = context.estimateSavedRecipe(saved, emptyList())
            assertEquals(source, 55, fromLibrary.index)
            assertTrue(source, fromLibrary.wholeDish)
            val inPlan = com.example.viewmodel.MealDetailPresentation.build(meal, saved, emptyList()).glycemic
            assertEquals(source, 55, inPlan.index)
        }
        val incomplete = recipe.copy(source = "PDF", ingredients = "płatki owsiane")
        assertNull(context.estimateSavedRecipe(incomplete, emptyList()).index)
        val fromStoredRows = recipe.copy(source = "Instagram", ingredients = "", carbs = 29)
        assertEquals(55, context.estimateSavedRecipe(fromStoredRows, listOf(
            ingredient.copy(foodName = "Płatki owsiane", quantity = 50f, grams = 50f, unit = "g")
        )).index)
    }

    @Test fun importedIngredientTextCanUseOneMatchingSavedQuantityWithoutChangingTheMeal() {
        val source = recipe.copy(source = "PDF", ingredients = "Płatki owsiane", carbs = 29)
        val exact = ingredient.copy(foodName = "PŁATKI OWSIANE", quantity = 50f, grams = 50f, unit = "g")
        val unrelated = exact.copy(recipeId = 99, quantity = 80f)
        val context = com.example.viewmodel.MealGlycemicContext
        assertEquals(55, context.estimateSavedRecipe(source, listOf(exact, unrelated)).index)
        val half = meal.copy(servings = 0.5f)
        val snapshot = com.example.viewmodel.MealDetailPresentation.build(half, source, listOf(exact, unrelated))
        assertNull(snapshot.ingredients.single().quantityForMeal)
        assertEquals(55, snapshot.glycemic.index)
        val matched = context.withSavedQuantities(snapshot.ingredients, source, half, listOf(exact))
        assertEquals(25.0, matched.single().quantityForMeal!!.toDouble(), 0.001)
        val duplicate = exact.copy(id = 2, quantity = 80f)
        assertNull(context.estimateSavedRecipe(source, listOf(exact, duplicate)).index)
        val alternative = source.copy(ingredients = "Płatki owsiane lub jęczmienne")
        assertNull(context.estimateSavedRecipe(alternative, listOf(exact)).index)
        val explicit = snapshot.ingredients.single().copy(quantityForMeal = 20f)
        assertEquals(listOf(explicit), context.withSavedQuantities(listOf(explicit), source, half, listOf(exact)))
    }

    @Test fun collapsedMealHidesGlycemicEstimateAndSatietyUntilDetailsOpen() {
        val planned = meal.copy(isCompleted = false)
        val imported = recipe.copy(source = "PDF", ingredients = "50 g płatków owsianych", carbs = 29)
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.screens.PlannedMealDetailCard(
                    meal = planned, recipe = imported, recipeIngredients = emptyList(), timeRange = "13:00",
                    onDecreaseServings = {}, onIncreaseServings = {}, onEditServingsClick = {},
                    onSwapIngredientClick = {}, onViewInstructionsClick = {}, onChangeRecipeClick = {},
                    onMoveMealClick = {}, onRemoveMealClick = {}, onToggleEatenClick = {},
                    detailDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
                )
            }
        }
        compose.onNodeWithTag("meal_glycemic_context").assertDoesNotExist()
        compose.onNodeWithTag("automatic_meal_satiety").assertDoesNotExist()
        compose.onNodeWithTag("toggle_meal_details_${meal.id}").performClick()
        compose.onNodeWithTag("meal_glycemic_context").assertExists()
        compose.onNodeWithText("IG: ok. 55").assertExists()
        compose.onNodeWithTag("toggle_meal_details_${meal.id}").performClick()
        compose.onNodeWithTag("meal_glycemic_context").assertDoesNotExist()
    }

    @Test fun nutrientExplanationsOpenSeparatelyEvenWhenIngredientsAreExpanded() {
        val planned = meal.copy(isCompleted = false)
        val imported = recipe.copy(ingredients = "50 g płatków owsianych\n100 ml mleka lub napoju roślinnego",
            carbs = 40)
        compose.setContent {
            MojaDietaAiTheme {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    com.example.ui.screens.PlannedMealDetailCard(
                        meal = planned, recipe = imported, recipeIngredients = emptyList(), timeRange = "13:00",
                        onDecreaseServings = {}, onIncreaseServings = {}, onEditServingsClick = {},
                        onSwapIngredientClick = {}, onViewInstructionsClick = {}, onChangeRecipeClick = {},
                        onMoveMealClick = {}, onRemoveMealClick = {}, onToggleEatenClick = {},
                        detailDispatcher = kotlinx.coroutines.Dispatchers.Unconfined, isUpcoming = true,
                    )
                }
            }
        }
        compose.onNodeWithTag("meal_glycemic_context").assertDoesNotExist()
        compose.onNodeWithTag("toggle_meal_details_${meal.id}").performScrollTo().performClick()
        compose.onNodeWithTag("meal_glycemic_context").assertExists()
        compose.onNodeWithText("IG nie wyznacza czasu sytości.").assertDoesNotExist()
        compose.onNodeWithText("Dla tej porcji:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Pełne dane kalorii i makro").assertDoesNotExist()
        compose.onNodeWithText("Brak ilości lub danych o IG:", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("open_meal_nutrition_details_${meal.id}").performScrollTo().performClick()
        compose.onNodeWithTag("meal_nutrition_details_${meal.id}").assertExists()
        compose.onNodeWithText("IG nie wyznacza czasu sytości.").assertExists()
        compose.onNodeWithText("Brak ilości lub danych o IG:", substring = true).assertExists()
        compose.onNodeWithText("Dla tej porcji:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Zapisane przez Ciebie wartości", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Zamknij").performClick()
        compose.onNodeWithTag("meal_nutrition_details_${meal.id}").assertDoesNotExist()
        compose.onNodeWithTag("meal_glycemic_context").assertExists()
    }

    @Test fun shortenedMealSummaryShowsOneConditionalTimeWithoutRepeatingDurationOrMacros() {
        val estimate = MealSatietyEstimate(120, 210, 434, 31)
        val completed = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.PlannedMealSatietySummary(estimate, "08:00–09:30",
                    finishedAt = null, completed = completed.value)
            }
        }
        compose.onNodeWithTag("automatic_meal_satiety")
            .assertTextEquals("Głód ok. 11:30–13:00, jeśli skończysz o 09:30")
        compose.onNodeWithText("434 kcal", substring = true).assertDoesNotExist()
        compose.runOnIdle { completed.value = true }
        compose.onNodeWithTag("automatic_meal_satiety")
            .assertTextEquals("Sytość ok. 2 godz. – 3 godz. 30 min od końca posiłku")
        compose.onNodeWithText("11:30–13:00", substring = true).assertDoesNotExist()
    }

    @Test fun personalWindowUsesOnlyEarlierExactComparableMeals() {
        val key = requireNotNull(MealSatietySupport.comparable(meal, recipe, listOf(ingredient)))
        val old = (1..4).map { n -> meal.copy(id = (10 + n).toLong(), completedDate = "2026-12-0$n") }
        val future = meal.copy(id = 20, completedDate = "2026-12-08")
        val different = meal.copy(id = 21, servings = 2f, completedDate = "2026-12-05")
        val notes = (old + listOf(meal, future, different)).mapIndexed { i, recorded ->
            MealSatietyNote(requireNotNull(MealSatietySupport.occurrence(recorded)),
                if (recorded == different) "different" else key, SatietyBand.TWO_TO_THREE,
                if (i == 3) null else if (i <= 2) 120 + 15 * i else 500)
        }
        val all = old + listOf(meal, future, different)
        val summary = MealSatietySupport.priorSummary(meal, recipe, listOf(ingredient), all, notes)
        assertEquals(3, summary.exactCount)
        assertEquals(120..150, summary.observedRange)
        assertNull(MealSatietySupport.priorSummary(meal, recipe, listOf(ingredient),
            all.filterNot { it.id == old.first().id }, notes).observedRange)
        assertNull(MealSatietySupport.priorSummary(meal.copy(servings = 0.5f), recipe, listOf(ingredient), all, notes).observedRange)
    }

    @Test fun plannedHungerWindowUsesAnExplicitlyConditionalEndAndHandlesMidnight() {
        val estimate = MealSatietyEstimate(150, 240, 475, 29)
        assertEquals("Jeśli skończysz o 09:30: głód może wrócić ok. 12:00–13:30.",
            MealSatietyClock.plannedHungerHint("08:00 - 09:30", estimate))
        assertEquals("Jeśli skończysz o 23:00: głód może wrócić ok. 01:30 (następnego dnia)–03:00 (następnego dnia).",
            MealSatietyClock.plannedHungerHint("22:00–23:00", estimate))
        assertNull(MealSatietyClock.plannedHungerHint("08:00", estimate))
    }

    @Test fun eatenWindowUsesRecordedEndAndNeverAppearsWithoutIt() {
        val zone = java.time.ZoneId.of("UTC")
        val start = java.time.Instant.parse("2026-12-07T09:10:00Z").toEpochMilli()
        val estimate = MealSatietyEstimate(150, 240, 475, 29)
        val finished = androidx.compose.runtime.mutableStateOf<Long?>(null)
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.MealSatietyCountdown(finished.value, estimate, start + 60_000L,
                    { _, _, _ -> }, zone)
            }
        }
        compose.onNodeWithTag("actual_hunger_window").assertDoesNotExist()
        compose.runOnIdle { finished.value = start }
        compose.onNodeWithText("Głód może wrócić ok. 11:40–13:10").assertExists()
    }

    @Test fun countdownUsesEndTimeAndDoesNotInventOneForOlderMeals() {
        val clock = com.example.viewmodel.MealSatietyClock
        val zone = java.time.ZoneId.of("UTC")
        val start = java.time.Instant.parse("2026-12-07T23:10:00Z").toEpochMilli()
        val estimate = MealSatietyEstimate(120, 210, 485, 22)
        assertEquals("01:10 (08.12)–02:40 (08.12)", clock.window(start, estimate, zone))
        assertEquals("Orientacyjnie zostało: 1 godz. 45 min – 3 godz. 15 min",
            clock.remaining(start, estimate, start + 15 * 60_000L))
        assertTrue(clock.remaining(start, estimate, start + 120 * 60_000L)!!.startsWith("Trwa"))
        assertEquals("Orientacyjny przedział minął", clock.remaining(start, estimate, start + 210 * 60_000L))
        assertNull(clock.remaining(start, estimate, start - 1))
        assertNull(clock.markedNow("2026-12-06", start, zone))
        assertEquals(start, clock.markedNow(day, start, zone))
        assertNull(clock.enteredTime(day, "23", "11", start, zone))
        assertEquals(start, clock.enteredTime(day, "23", "10", start, zone))
        assertNull(clock.enteredTime("2026-03-29", "01", "30", start, java.time.ZoneId.of("Europe/London")))
    }

    @Test fun clockUsesTheLatestActualFinishAndNeverAPlannedOrDifferentDayMeal() {
        val begin = 1_800_000_000_000L
        val soon = meal.copy(id = 2, completedAtMillis = begin + 60_000)
        val earlier = meal.copy(completedAtMillis = begin)
        val future = meal.copy(id = 3, completedAtMillis = begin + 180_000)
        val planned = meal.copy(id = 4, isCompleted = false, completedAtMillis = begin + 90_000)
        val otherDay = meal.copy(id = 5, completedDate = "2026-12-06", completedAtMillis = begin + 90_000)
        val missing = meal.copy(id = 6, completedAtMillis = null)
        val clock = com.example.viewmodel.MealSatietyClock
        assertEquals(soon, clock.latestFinished(listOf(earlier, future, planned, soon, otherDay, missing),
            day, begin + 120_000))
        assertNull(clock.latestFinished(listOf(future, planned, otherDay, missing), day, begin + 120_000))
        val estimate = MealSatietyEstimate(120, 210, 485, 22)
        assertEquals(0.5f, clock.elapsedFraction(begin, estimate, begin + 105 * 60_000L), 0.001f)
        assertEquals(1f, clock.elapsedFraction(begin, estimate, begin + 300 * 60_000L), 0.001f)
    }

    @Test fun wholeBreakfastClockUsesLastFinishAndSumOfAllItsDishes() {
        val date = "2026-12-27"
        val today = java.time.LocalDate.parse(date)
        val finish = java.time.Instant.parse("2026-12-27T11:27:00Z").toEpochMilli()
        val main = meal.copy(dayOfWeek = date, mealType = "Śniadanie", completedDate = date,
            completedAtMillis = finish - 60_000, recipeId = 9, calories = 348)
        val extra = main.copy(id = 2, mealType = "Breakfast", completedAtMillis = finish, recipeId = 10,
            recipeTitle = "Rocky Road Bites", calories = 103)
        val next = main.copy(id = 3, mealType = "Obiad", completedAtMillis = null, isCompleted = false)
        val recipes = listOf(recipe.copy(calories = 348, protein = 13),
            recipe.copy(id = 10, title = extra.recipeTitle, calories = 103, protein = 12))
        val clock = MealSatietyClock.wholeMealForToday(listOf(main, extra, next), today, finish + 60_000)!!
        assertEquals("Śniadanie", clock.title)
        assertEquals(finish, clock.completedAtMillis)
        assertEquals(setOf(main.id, extra.id), clock.components.map { it.id }.toSet())
        val estimate = estimateMealSatiety(clock.nutrition(recipes, emptyList()))!!
        assertEquals(451, estimate.calories)
        assertEquals(25, estimate.proteinGrams)
        assertNull(MealSatietyClock.wholeMealForToday(listOf(main, extra.copy(isCompleted = false)), today, finish + 60_000))
        assertNull(MealSatietyClock.wholeMealForToday(listOf(main, extra.copy(completedAtMillis = null)), today, finish + 60_000))
    }

    @Test fun olderFinishedEntryUsesItsRecordedTimeOnlyWhenItsDateAgrees() {
        val zone = java.time.ZoneId.of("Europe/London")
        val date = "2026-12-15"
        val finish = java.time.Instant.parse("2026-12-15T08:30:00Z").toEpochMilli()
        val meal = MealPlanEntity(dayOfWeek = date, mealType = "Śniadanie", recipeTitle = "Owsianka",
            calories = 480, isCompleted = true, completedAtMillis = finish)
        val now = finish + 60_000L
        assertEquals(meal, MealSatietyClock.latestFinished(listOf(meal), date, now, zone))
        assertNull(MealSatietyClock.latestFinished(listOf(meal.copy(dayOfWeek = "2026-12-14")), date, now, zone))
        assertNull(MealSatietyClock.latestFinished(listOf(meal.copy(completedAtMillis = null)), date, now, zone))
    }

    @Test fun clockPresentsAPlainTextRangeAndDoesNotTellWhenToEat() {
        val zone = java.time.ZoneId.of("UTC")
        val start = java.time.Instant.parse("2026-12-07T12:30:00Z").toEpochMilli()
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.MealSatietyClockFace("Zupa", start,
                    MealSatietyEstimate(120, 210, 485, 22), start + 30 * 60_000L, zone, reducedMotion = true)
            }
        }
        compose.onNodeWithTag("meal_satiety_live_clock").assertIsDisplayed()
        compose.onNodeWithText("Szacunek: 14:30–16:00").assertIsDisplayed()
        compose.onNodeWithText("Orientacyjnie zostało: 1 godz. 30 min – 3 godz.").assertIsDisplayed()
        compose.onNodeWithText("To nie odliczanie do następnego posiłku.").assertIsDisplayed()
    }

    @Test fun inlineClockShowsOnlyTimeUntilUpperEndAndRendersAnExpiredState() {
        val zone = java.time.ZoneId.of("UTC")
        val start = java.time.Instant.parse("2026-12-07T12:30:00Z").toEpochMilli()
        val estimate = MealSatietyEstimate(120, 210, 485, 22)
        val sampledTime = androidx.compose.runtime.mutableLongStateOf(start + 155 * 60_000L)
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.MealSatietyClockBadgeFace("Zupa", start, estimate,
                    sampledTime.longValue, zone, reducedMotion = true)
            }
        }
        compose.onNodeWithTag("meal_satiety_inline_clock").assertIsDisplayed()
        compose.onNodeWithText("Sytość: ok. 55 min").assertIsDisplayed()
        compose.runOnIdle { sampledTime.longValue = start + 210 * 60_000L }
        compose.onNodeWithText("Szacunek sytości minął").assertIsDisplayed()
    }

    @Test fun nextMealCardShowsTheSameEndAsItsCountdown() {
        val zone = java.time.ZoneId.of("UTC")
        val start = java.time.Instant.parse("2026-12-17T09:20:00Z").toEpochMilli()
        val estimate = MealSatietyEstimate(150, 240, 475, 29)
        val sampledTime = androidx.compose.runtime.mutableLongStateOf(start + 42 * 60_000L)
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.MealSatietyClockBadgeFace("Owsianka", start, estimate,
                    sampledTime.longValue, zone, reducedMotion = true, showNextMealTime = true)
            }
        }
        compose.onNodeWithText("Sytość: ok. 3 godz. 18 min").assertIsDisplayed()
        compose.onNodeWithText("Sugerowana pora posiłku: ok. 13:20").assertIsDisplayed()
        compose.runOnIdle { sampledTime.longValue = start + 240 * 60_000L }
        compose.onNodeWithText("Szacunek sytości minął").assertIsDisplayed()
        compose.onNodeWithTag("meal_satiety_inline_next_time").assertDoesNotExist()
    }

    @Test fun nextMealTimeIncludesTheDateWhenCountdownCrossesMidnight() {
        val zone = java.time.ZoneId.of("Europe/London")
        val start = java.time.Instant.parse("2026-12-17T23:20:00Z").toEpochMilli()
        val estimate = MealSatietyEstimate(90, 180, 350, 25)
        assertEquals("02:20 (18.12)", MealSatietyClock.estimatedEndLabel(start, estimate, zone))
    }

    @Test fun todaysClockCanCarryYesterdayButNotAnOldMealPastTheMaximum() {
        val today = java.time.LocalDate.parse(day)
        val finish = java.time.Instant.parse("2026-12-06T23:45:00Z").toEpochMilli()
        val afterMidnight = finish + 30 * 60_000L
        val oldMeal = meal.copy(completedDate = "2026-12-06", completedAtMillis = finish)
        val clock = com.example.viewmodel.MealSatietyClock
        assertEquals(oldMeal, clock.sourceForToday(listOf(oldMeal), today, afterMidnight))
        assertNull(clock.sourceForToday(listOf(oldMeal), today, finish + 240 * 60_000L))
        assertNull(clock.sourceForToday(listOf(oldMeal, meal), today, afterMidnight))
        val newest = meal.copy(id = 2, completedAtMillis = afterMidnight - 60_000L)
        assertEquals(newest, clock.sourceForToday(listOf(oldMeal, newest), today, afterMidnight))
    }

    @Test fun countdownEditorLetsAnOlderMealReceiveItsActualFinishTime() {
        val zone = java.time.ZoneId.of("UTC")
        val now = java.time.Instant.parse("2026-12-07T13:10:00Z").toEpochMilli()
        var submitted: Pair<String, String>? = null
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.MealSatietyCountdown(null, null, now, { h, m, done ->
                    submitted = h to m
                    done(true, null)
                }, zone)
            }
        }
        compose.onNodeWithTag("satiety_finish_edit").performClick()
        compose.onNodeWithTag("satiety_finish_save").assertIsNotEnabled()
        compose.onNodeWithTag("satiety_finish_hour").performTextInput("12")
        compose.onNodeWithTag("satiety_finish_minute").performTextInput("30")
        compose.onNodeWithTag("satiety_finish_save").performClick()
        compose.runOnIdle { assertEquals("12" to "30", submitted) }
    }

    @Test fun onlyMatchingRecipePortionsWithoutOverridesAreComparable() {
        val first = MealSatietySupport.comparable(meal, recipe, listOf(ingredient))
        assertNotNull(first)
        assertEquals(first, MealSatietySupport.comparable(meal.copy(id = 2), recipe, listOf(ingredient.copy(id = 100))))
        assertNotEquals(first, MealSatietySupport.comparable(meal.copy(servings = 0.5f), recipe, listOf(ingredient)))
        assertNotEquals(first, MealSatietySupport.comparable(meal, recipe, listOf(ingredient.copy(quantity = 120f))))
        assertNull(MealSatietySupport.comparable(meal, recipe, listOf(ingredient, ingredient.copy(recipeId = -1))))
        assertNull(MealSatietySupport.occurrence(meal.copy(isCompleted = false)))
        assertNotEquals(MealSatietySupport.occurrence(meal), MealSatietySupport.occurrence(meal.copy(servings = 0.5f)))
    }

    @Test fun typicalRequiresThreeMatchingAndStillEatenObservations() {
        val common = SatietyBand.TWO_TO_THREE
        val notes = listOf(
            MealSatietyNote("a", "base", common),
            MealSatietyNote("b", "base", common),
            MealSatietyNote("c", "base", SatietyBand.THREE_TO_FOUR),
            MealSatietyNote("d", "other", SatietyBand.FOUR_PLUS),
        )
        val fewer = MealSatietySupport.summarize(notes, "base", setOf("a", "b", "d"))
        assertEquals(2, fewer.count)
        assertNull(fewer.typical)
        assertEquals(common, fewer.last)
        assertEquals(common, MealSatietySupport.summarize(notes, "base", setOf("a", "b", "c", "d")).typical)
        val spread = notes.map { if (it.occurrence == "c") it.copy(band = SatietyBand.UNDER_ONE) else it }
        assertNull(MealSatietySupport.summarize(spread, "base", setOf("a", "b", "c", "d")).typical)
    }

    @Test fun localJournalReopensAndEditsOrRemovesOneNote() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = MealSatietyJournal(context)
        val id = requireNotNull(MealSatietySupport.occurrence(meal))
        first.record(id, "base", SatietyBand.ONE_TO_TWO)
        first.record(id, "base", SatietyBand.TWO_TO_THREE)
        val reopened = MealSatietyJournal(context)
        assertEquals(listOf(MealSatietyNote(id, "base", SatietyBand.TWO_TO_THREE)), reopened.read())
        reopened.record(id, null, null)
        assertTrue(first.read().isEmpty())
    }

    @Test fun choosingBandRequiresExplicitSave() {
        var result: SatietyBand? = null
        compose.setContent {
            MojaDietaAiTheme {
                MealSatietyEditor("Zupa", null, false, null, {}, { band, _ -> result = band })
            }
        }
        compose.onNodeWithTag("satiety_save").assertIsNotEnabled()
        compose.onNodeWithText("Pamiętam tylko zakres").performClick()
        compose.onNodeWithTag("satiety_band_TWO_TO_THREE").performScrollTo().performClick()
        compose.runOnIdle { assertNull(result) }
        compose.onNodeWithTag("satiety_save").performClick()
        compose.runOnIdle { assertEquals(SatietyBand.TWO_TO_THREE, result) }
    }

    @Test fun automaticEstimateUsesTheActualPortionAndDoesNotGuessMissingData() {
        val half = MealPlannerSupport.calculateScaledNutrition(meal.copy(servings = .5f), recipe)
        val one = MealPlannerSupport.calculateScaledNutrition(meal, recipe)
        val two = MealPlannerSupport.calculateScaledNutrition(meal.copy(servings = 2f), recipe)
        assertEquals(MealSatietyEstimate(60, 150, 160, 13), estimateMealSatiety(half))
        assertEquals(MealSatietyEstimate(90, 180, 320, 25), estimateMealSatiety(one))
        assertEquals(MealSatietyEstimate(180, 240, 640, 50), estimateMealSatiety(two))
        assertNull(estimateMealSatiety(one.copy(protein = null)))
        assertNull(estimateMealSatiety(one.copy(calories = null)))
        assertNull(estimateMealSatiety(one.copy(isPartial = true)))
        assertNull(estimateMealSatiety(one.copy(protein = 100)))
    }

    @Test fun commonMealsPreviouslyCollapsedIntoSameBandNowDiffer() {
        fun estimate(calories: Int, protein: Int) =
            requireNotNull(estimateMealSatiety(ScaledMealNutrition(calories, protein, 40, 10)))
        val examples = listOf(estimate(240, 7), estimate(320, 20), estimate(405, 30), estimate(650, 16))
        assertEquals(listOf(60, 90, 120, 150), examples.map { it.minimumMinutes })
        assertTrue(examples.zipWithNext().all { (left, right) -> left.maximumMinutes > right.minimumMinutes })
        val sameCaloriesLessProtein = estimate(320, 5)
        val sameCaloriesMoreProtein = estimate(320, 30)
        assertTrue(sameCaloriesLessProtein.minimumMinutes < sameCaloriesMoreProtein.minimumMinutes)
    }

    @Test fun actualMinutesAreOnlySavedAfterConfirmation() {
        var result: Int? = null
        compose.setContent {
            MojaDietaAiTheme {
                MealSatietyEditor("Zupa", null, false, null, {}, { _, exact -> result = exact })
            }
        }
        compose.onNodeWithTag("satiety_save").assertIsNotEnabled()
        compose.onNodeWithTag("satiety_hours").performTextInput("2")
        compose.onNodeWithTag("satiety_minutes").performTextInput("15")
        compose.runOnIdle { assertNull(result) }
        compose.onNodeWithTag("satiety_save").performClick()
        compose.runOnIdle { assertEquals(135, result) }
    }

    @Test fun legacyBandsAreNotConvertedToMinuteObservations() {
        val band = SatietyBand.TWO_TO_THREE
        val notes = listOf(
            MealSatietyNote("a", "base", band, 135),
            MealSatietyNote("b", "base", band, 158),
            MealSatietyNote("c", "base", band),
            MealSatietyNote("d", "base", band, 122),
            MealSatietyNote("deleted", "base", band, 178),
        )
        val two = MealSatietySupport.summarize(notes, "base", setOf("a", "b", "c"))
        assertEquals(2, two.exactCount)
        assertEquals(135, two.lastExactMinutes)
        assertNull(two.observedRange)
        val three = MealSatietySupport.summarize(notes, "base", setOf("a", "b", "c", "d"))
        assertEquals(3, three.exactCount)
        assertEquals(122..158, three.observedRange)
    }

    @Test fun minuteInputRejectsInvalidDurations() {
        assertNull(MealSatietySupport.durationMinutes("", ""))
        assertNull(MealSatietySupport.durationMinutes("1", "60"))
        assertNull(MealSatietySupport.durationMinutes("24", "1"))
        assertNull(MealSatietySupport.durationMinutes("0", "0"))
        assertEquals(135, MealSatietySupport.durationMinutes("2", "15"))
        assertEquals(30, MealSatietySupport.durationMinutes("", "30"))
        assertEquals(60, MealSatietySupport.durationMinutes("1", ""))
    }

    @Test fun journalReadsLegacyEntryAndPersistsMinuteObservation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoMealSatiety", Context.MODE_PRIVATE)
        prefs.edit().putString("journal_v1", """[{"entry":"legacy","meal":"base","band":"TWO_TO_THREE"}]""").commit()
        try {
            val journal = MealSatietyJournal(context)
            assertNull(journal.read().single().exactMinutes)
            journal.record("precise", "base", null, 135)
            val rows = MealSatietyJournal(context).read()
            assertEquals("2 godz. 15 min", rows.first().durationLabel)
            assertEquals(SatietyBand.TWO_TO_THREE, rows.last().band)
            assertNull(rows.last().exactMinutes)
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun observedTimeIsLabelledSeparatelyFromAnEstimate() {
        compose.setContent {
            MojaDietaAiTheme {
                androidx.compose.foundation.layout.Column {
                    MealSatietyEstimateLine(estimateMealSatiety(ScaledMealNutrition(480, 25, 52, 16)))
                    MealSatietyHint(SatietySummary(1, null, SatietyBand.TWO_TO_THREE, 135, exactCount = 1))
                }
            }
        }
        compose.onNodeWithText("Szacunek z porcji: 2 godz. – 3 godz. 30 min").assertExists()
        compose.onNodeWithText("Twoje obserwacje").assertExists()
        compose.onNodeWithText("Ostatni zapis: głód wrócił po 2 godz. 15 min.").assertExists()
    }

    @Test fun automaticTimeShowsWithoutAnyPriorObservations() {
        compose.setContent {
            MojaDietaAiTheme {
                MealSatietyEstimateLine(estimateMealSatiety(ScaledMealNutrition(480, 25, 52, 16)))
            }
        }
        compose.onNodeWithText("Szacunek z porcji: 2 godz. – 3 godz. 30 min").assertExists()
        compose.onNodeWithText("Dla tej porcji: 480 kcal · 25 g białka.").assertExists()
        compose.onNodeWithText("Od końca posiłku.", substring = true).assertExists()
    }

}
