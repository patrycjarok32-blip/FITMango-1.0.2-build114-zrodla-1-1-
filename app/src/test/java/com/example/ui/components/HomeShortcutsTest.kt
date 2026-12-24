package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.UsabilityPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class HomeShortcutsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
    private val defaults = HomeShortcutAction.defaults

    @Before fun reset() {
        assertTrue(prefs.edit().clear().commit())
    }

    @Test fun configSurvivesNewStoreAndExistingSettingsBackup() = runBlocking {
        val store = HomeShortcutPreferences(context)
        assertTrue(prefs.edit().putBoolean("home3_layout_v1_water", false).commit())
        val configured = listOf(HomeShortcutAction.SPORT, HomeShortcutAction.RECIPES, HomeShortcutAction.SCAN)
        assertEquals(defaults, store.read())
        assertEquals(defaults, HomeShortcutAction.decode("WATER,REPEAT_MEAL,MEASUREMENT"))
        assertEquals("Dodaj napój", HomeShortcutAction.WATER.label)
        assertTrue(store.save(configured))
        assertFalse(store.save(listOf(HomeShortcutAction.WATER, HomeShortcutAction.WATER, HomeShortcutAction.SCAN)))
        assertEquals(configured, HomeShortcutPreferences(context).read())
        assertFalse(prefs.getBoolean("home3_layout_v1_water", true))
        val backup = UsabilityPreferences.export(context)
        assertTrue(prefs.edit().clear().commit())
        assertEquals(defaults, store.read())
        UsabilityPreferences.restore(context, backup)
        assertEquals(configured, store.shortcuts.first())
        assertEquals(
            listOf(HomeShortcutAction.SPORT, HomeShortcutAction.WATER, HomeShortcutAction.REPEAT_MEAL),
            HomeShortcutAction.decode("SPORT,UNKNOWN,SPORT"),
        )
    }

    @Test fun editorSwapsAssignedSlotsAndDoesNotApplyBeforeSave() {
        var applied: List<HomeShortcutAction>? = null
        compose.setContent {
            MojaDietaAiTheme {
                HomeShortcutEditor(defaults, saving = false, saveError = false, onDismiss = {}, onSave = { applied = it })
            }
        }
        compose.onNodeWithTag("home_shortcuts_slot_0").performClick()
        compose.onNodeWithTag("home_shortcut_choice_MEASUREMENT").performClick()
        compose.onNodeWithText("1. Dodaj pomiar").assertExists()
        compose.onNodeWithText("3. Dodaj napój").assertExists()
        compose.runOnIdle { assertNull(applied) }
        compose.onNodeWithTag("home_shortcuts_save").performClick()
        compose.runOnIdle {
            assertEquals(listOf(HomeShortcutAction.MEASUREMENT, HomeShortcutAction.REPEAT_MEAL, HomeShortcutAction.WATER), applied)
        }
    }

    @Test fun waterChoiceIsNotLoggedUntilExplicitConfirmation() {
        val added = mutableListOf<Pair<String, Int>>()
        var repeatCount = 0
        var measurementCount = 0
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HomeShortcutBar(
                        onAddBeverage = { type, ml, _ -> added.add(type to ml) }, onRepeatMeal = { repeatCount++ },
                        onMeasurement = { measurementCount++ }, onRecipes = {}, onScan = {}, onSport = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("home_shortcut_MEASUREMENT").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_REPEAT_MEAL").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithText("500 ml").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(added.isEmpty()) }
        compose.onNodeWithTag("home_shortcut_water_confirm").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf("Woda" to 500), added)
            assertEquals(1, repeatCount)
            assertEquals(1, measurementCount)
        }
    }

    @Test fun quickDrinkAddsCoffeeTeaAndOtherTypesToHydrationOnlyAfterConfirmation() {
        val added = mutableListOf<Pair<String, Int>>()
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HomeShortcutBar(
                        onAddBeverage = { type, ml, _ -> added.add(type to ml) },
                        onRepeatMeal = {}, onMeasurement = {}, onRecipes = {}, onScan = {}, onSport = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithText("Kawa").performScrollTo().performClick()
        compose.onNodeWithText("150 ml").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(added.isEmpty()) }
        compose.onNodeWithTag("home_shortcut_water_confirm").performScrollTo().performClick()

        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithText("Herbata").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_drink_amount").performScrollTo().performTextReplacement("0")
        compose.onNodeWithTag("home_shortcut_water_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("home_shortcut_drink_amount").performScrollTo().performTextReplacement("375")
        compose.onNodeWithTag("home_shortcut_water_confirm").performScrollTo().performClick()

        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_drink_more").performScrollTo().performClick()
        compose.onNodeWithText("Sok").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_water_confirm").performScrollTo().performClick()

        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_drink_more").performScrollTo().performClick()
        compose.onNodeWithText("Inny").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_water_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("home_shortcut_drink_name").performScrollTo().performTextInput("Kompot")
        compose.onNodeWithTag("home_shortcut_water_confirm").performScrollTo().performClick()

        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithText("Napój zero").performScrollTo().performClick()
        compose.onNodeWithText("Anuluj").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf("Kawa" to 150, "Herbata" to 375, "Sok" to 250, "Kompot" to 250), added)
            val balance = com.example.viewmodel.BeverageBalanceSupport.current(
                listOf(com.example.data.BeverageLogEntity(date = "2026-12-24", type = "Woda", amountMl = 250)) +
                    added.map { (type, ml) -> com.example.data.BeverageLogEntity(date = "2026-12-24", type = type, amountMl = ml) },
            )
            assertEquals(250, balance.waterMl)
            assertEquals(775, balance.otherMl)
            assertEquals(250, balance.unknownMl)
            assertEquals(1275, balance.totalMl)
        }
    }

    @Test fun quickDrinkReportsSaveFailureAndDoesNotRepeatTheWrite() {
        var attempts = 0
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HomeShortcutBar(
                        onAddBeverage = { _, _, reportError -> attempts++; reportError("Nie udało się zapisać napoju.") },
                        onRepeatMeal = {}, onMeasurement = {}, onRecipes = {}, onScan = {}, onSport = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("home_shortcut_WATER").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_water_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("home_shortcut_water_confirm").assertDoesNotExist()
        compose.onNodeWithText("Nie udało się zapisać napoju.").assertExists()
        compose.runOnIdle { assertEquals(1, attempts) }
    }

}
