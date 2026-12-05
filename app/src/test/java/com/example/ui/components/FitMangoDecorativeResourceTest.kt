package com.example.ui.components

import com.example.R
import com.example.ui.navigation.Screen
import com.example.ui.navigation.navigationArtwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FitMangoDecorativeResourceTest {
    @Test
    fun eachMainDestinationGetsDistinctOfflineArtwork() {
        val destinations = listOf(Screen.Dashboard, Screen.MealPlan, Screen.Recipes, Screen.Documents,
            Screen.AiCoach, Screen.Shopping, Screen.Progress, Screen.Sport, Screen.Profile)
        val artwork = destinations.map { fitMangoDecorativeResource(navigationArtwork(it)) }
        artwork.forEach { assertNotNull(it) }
        assertEquals(destinations.size, artwork.distinct().size)
        assertEquals(R.drawable.sport_clay_strength, fitMangoDecorativeResource(navigationArtwork(Screen.Sport)))
    }

    @Test
    fun buttonControlsKeepStandardLineIcons() {
        listOf(R.drawable.fit_icon_add, R.drawable.fit_icon_edit, R.drawable.fit_icon_delete,
            R.drawable.fit_icon_close, R.drawable.fit_icon_check).forEach { assertNull(fitMangoDecorativeResource(it)) }
    }
}
