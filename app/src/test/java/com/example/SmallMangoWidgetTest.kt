package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.DietaRepository
import com.example.data.MealPlanEntity
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportsData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmallMangoWidgetTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val todayText = today.toString()

    @Test fun choosesUneatenMealBeforeLaterSlots() {
        val entries = listOf(
            MealPlanEntity(id = 1, dayOfWeek = todayText, mealType = "Śniadanie",
                recipeTitle = "Owsianka", calories = 100, isCompleted = true, completedDate = todayText),
            MealPlanEntity(id = 2, dayOfWeek = todayText, mealType = "Kolacja",
                recipeTitle = "Tosty", calories = 200),
            MealPlanEntity(id = 3, dayOfWeek = todayText, mealType = "Obiad",
                recipeTitle = "Sałatka", calories = 300),
        )
        assertEquals(SmallMangoNext("Sałatka", today, meal = true),
            SmallMangoWidgetData.next(today, entries, SportsData(), emptyList()))
    }

    @Test fun noInventedPlansAndEarlierTrainingWinsOverTomorrowMeal() {
        val tomorrow = today.plusDays(1)
        val meal = MealPlanEntity(dayOfWeek = tomorrow.toString(), mealType = "Obiad",
            recipeTitle = "Zupa", calories = 100)
        val rest = SportPlan(date = todayText, title = "Odpoczynek", rest = true)
        val run = SportPlan(date = todayText, title = "Bieg", rest = false, category = "Cardio")
        assertNull(SmallMangoWidgetData.next(today, emptyList(), SportsData(plans = listOf(rest)), emptyList()))
        assertEquals(SmallMangoNext("Bieg", today, meal = false), SmallMangoWidgetData.next(today, listOf(meal),
            SportsData(plans = listOf(rest, run)), emptyList()))
        assertEquals(SmallMangoNext("Zupa", tomorrow, meal = true),
            SmallMangoWidgetData.next(today, listOf(meal), SportsData(plans = listOf(rest)), emptyList()))
    }

    @Test fun waterIsWrittenToLiveDiaryAndOneTapRemainsBusyUntilFeedbackEnds() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = DietaRepository(database.dietaDao())
            val gate = SmallMangoWaterTapGate()
            assertTrue(gate.begin())
            assertFalse(gate.begin())
            assertTrue(SmallMangoWidgetData.addWater(repository, today) > 0)
            val log = repository.beverageLogs.first().single()
            assertEquals(todayText, log.date)
            assertEquals("Woda", log.type)
            assertEquals(250, log.amountMl)
            assertFalse(gate.begin())
            gate.end()
            assertTrue(gate.begin())
        } finally {
            database.close()
        }
    }
}
