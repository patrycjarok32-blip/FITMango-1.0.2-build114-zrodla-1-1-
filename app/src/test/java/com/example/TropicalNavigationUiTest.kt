package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ui.navigation.MangoBottomNav
import com.example.ui.navigation.Screen
import com.example.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class TropicalNavigationUiTest {
    @get:Rule val compose = createComposeRule()

    @After fun restoreTheme() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences(MangoAppearance.PREFS, 0)
            .edit().remove(MangoAppearance.KEY).commit()
        MangoAppearance.light = true
    }

    @Test fun clickingExistingTabsSelectsTheSectionPaletteAndKeepsTabs() {
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences(MangoAppearance.PREFS, 0)
        prefs.edit().putBoolean(MangoAppearance.KEY, true).commit()
        var screen by mutableStateOf<Screen>(Screen.Dashboard)
        var color = Color.Unspecified
        val tabs = listOf(Screen.Dashboard, Screen.MealPlan, Screen.Recipes, Screen.Sport, Screen.Profile)
        compose.setContent {
            MojaDietaAiTheme {
                Column {
                    TropicalSectionTheme(tropicalSectionForRoute(screen.route)) {
                        val primary = MaterialTheme.colorScheme.primary
                        SideEffect { color = primary }
                        Text("Sekcja")
                    }
                    MangoBottomNav(tabs, screen.route) { screen = it }
                }
            }
        }
        for (tab in tabs) {
            compose.onNodeWithTag("nav_tab_${tab.route}").performClick()
            compose.onNodeWithTag("nav_tab_${tab.route}").assertIsSelected()
            compose.onNodeWithText("Sekcja").assertExists()
            compose.runOnIdle {
                assertEquals(tropicalAccent(tropicalSectionForRoute(tab.route), true).primary, color)
            }
        }
        prefs.edit().putBoolean(MangoAppearance.KEY, false).commit()
        compose.runOnIdle {
            assertEquals(tropicalAccent(TropicalSection.PROFILE, false).primary, color)
        }
    }
}
