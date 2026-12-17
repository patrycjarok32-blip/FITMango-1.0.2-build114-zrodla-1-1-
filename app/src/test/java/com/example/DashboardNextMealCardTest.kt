package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.MealPlanEntity
import com.example.ui.components.DashboardNextMealCard
import com.example.ui.components.dashboardMealArtwork
import com.example.ui.components.nextDashboardMeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w320dp-h640dp")
class DashboardNextMealCardTest {
    @get:Rule val compose = createComposeRule()
    private val today = "2026-12-07"

    private fun meal(id: Long, slot: String, date: String = today, title: String = slot) =
        MealPlanEntity(id = id, dayOfWeek = date, mealType = slot, recipeTitle = title, calories = 300)

    @Test fun picksNextRealSlotForTodayAndItsArtwork() {
        val breakfast = meal(8, "Śniadanie")
        val lunch = meal(2, "Lunch", title = "Gulasz z fasolą")
        val tomorrow = meal(1, "Śniadanie", "2026-12-08")
        val legacy = meal(4, "Śniadanie", "Poniedziałek")
        val dinner = meal(5, "Kolacja")
        assertEquals(breakfast, nextDashboardMeal(listOf(lunch, tomorrow, breakfast, dinner), today))
        val eaten = breakfast.copy(isCompleted = true, completedDate = today)
        val next = nextDashboardMeal(listOf(dinner, legacy, tomorrow, eaten, lunch), today)
        assertEquals(lunch, next)
        assertEquals(R.drawable.fit_clay_breakfast, dashboardMealArtwork(breakfast))
        assertEquals(R.drawable.fit_clay_meal, dashboardMealArtwork(requireNotNull(next)))
        assertEquals(R.drawable.fit_clay_dinner, dashboardMealArtwork(dinner))
        assertNull(nextDashboardMeal(listOf(tomorrow, eaten, legacy), today))
    }

    @Test fun showsMealArtAndKeepsPlannerActionOnNarrowScreen() {
        var opened = false
        val lunch = meal(2, "Lunch", title = "Gulasz z fasolą")
        compose.setContent { MaterialTheme { DashboardNextMealCard(lunch) { opened = true } } }
        compose.onNodeWithTag("home3_next_meal_art").assertIsDisplayed()
        compose.onNodeWithText("Obiad · Plan: 14:00 - 15:30").assertIsDisplayed()
        compose.onNodeWithText("Gulasz z fasolą").assertIsDisplayed()
        compose.onNodeWithTag("home3_open_next_meal").performClick()
        compose.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun noSpecificIllustrationWhenNoMealIsPlanned() {
        compose.setContent { MaterialTheme { DashboardNextMealCard(null) {} } }
        compose.onNodeWithTag("home3_next_meal_art").assertDoesNotExist()
        compose.onNodeWithTag("home3_open_next_meal").assertIsDisplayed()
    }
}
