package com.example

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.health.HealthConnectAvailability
import com.example.health.HealthConnectReader
import com.example.health.HealthSyncResult
import com.example.ui.components.fitMangoDecorativeResource
import com.example.ui.components.sectionArtwork
import com.example.ui.navigation.MainNavigation
import com.example.viewmodel.DietaViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val mealToolArtwork = mapOf(
    "change_history" to R.drawable.fit_clay_clock,
    "nutrition_attention" to R.drawable.fit_clay_document,
    "saved_meal_sets" to R.drawable.fit_clay_favorite,
    "quick_meals" to R.drawable.fit_clay_shopping,
)

class MealToolsSectionArtworkTest {
    @Test fun mealPlannerToolsHaveDistinctOfflineArtworkNotChefHatFallback() {
        val actual = mealToolArtwork.keys.associateWith { fitMangoDecorativeResource(sectionArtwork(it)) }
        assertEquals(mealToolArtwork, actual)
        assertEquals(mealToolArtwork.size, actual.values.toSet().size)
        assertFalse(actual.values.contains(R.drawable.fit_clay_recipes))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MealToolsSectionArtworkUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun mealPlannerToolsExposeTheFourMappedSections() {
        val model = DietaViewModel(ApplicationProvider.getApplicationContext<Application>())
        model.healthConnect.readerOverride = object : HealthConnectReader {
            override suspend fun checkAvailability() = HealthConnectAvailability.Available
            override suspend fun getGrantedPermissions() = emptySet<String>()
            override suspend fun syncAllHealthData() = HealthSyncResult()
        }
        compose.setContent { MainNavigation(model) }
        compose.onNodeWithTag("nav_tab_meal_plan").performClick()
        val planner = compose.onNodeWithTag("meal_plan_lazy_column")
        planner.performScrollToNode(hasText("Narzędzia"))
        compose.onNodeWithText("Narzędzia").performClick()
        mealToolArtwork.keys.forEach { id ->
            planner.performScrollToNode(hasTestTag("section_$id"))
            compose.onNodeWithTag("section_$id").assertExists().assertHasClickAction()
        }
    }
}
