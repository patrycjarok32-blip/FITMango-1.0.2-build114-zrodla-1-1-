package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.HomeDashboardVisibilitySettings
import com.example.ui.components.MangoDayPhase
import com.example.ui.components.mangoPhaseAtHour
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.HomeDashboardLayout
import com.example.viewmodel.HomeDashboardOption
import com.example.viewmodel.HomeDashboardPreferences
import com.example.viewmodel.UsabilityPreferences
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class HomeDashboardPreferencesTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun reset() {
        assertTrue(context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE).edit().clear().commit())
        assertTrue(context.getSharedPreferences("FITMangoPremium", Context.MODE_PRIVATE).edit().remove("automaticDayPhase").commit())
    }

    @Test fun layoutPreferencesReachDiskBeforeReturningAndKeepLegacyOrder() = runBlocking {
        val old = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        assertTrue(old.edit().putString("order", "week,calories,water").putStringSet("hidden", setOf("ai")).commit())
        val store = HomeDashboardPreferences(context)
        assertTrue(store.read()[HomeDashboardOption.WATER])
        assertTrue(store.read()[HomeDashboardOption.CREATINE])
        assertTrue(store.save(HomeDashboardOption.CREATINE, false))
        assertFalse(HomeDashboardPreferences(context).read()[HomeDashboardOption.CREATINE])
        assertFalse(store.read()[HomeDashboardOption.PROGRESS])
        assertFalse(store.read()[HomeDashboardOption.MACRO_DETAILS])
        assertTrue(store.save(HomeDashboardOption.WATER, false))
        assertTrue(store.save(HomeDashboardOption.PROGRESS, true))
        assertTrue(store.save(HomeDashboardOption.CLASSIC, true))
        assertTrue(store.save(HomeDashboardOption.MACRO_DETAILS, true))
        val reloaded = HomeDashboardPreferences(context).read()
        assertFalse(reloaded[HomeDashboardOption.WATER])
        assertTrue(reloaded[HomeDashboardOption.PROGRESS])
        assertTrue(reloaded[HomeDashboardOption.CLASSIC])
        assertTrue(reloaded[HomeDashboardOption.MACROS])
        assertTrue(reloaded[HomeDashboardOption.MACRO_DETAILS])
        assertEquals("week,calories,water", old.getString("order", null))
        assertEquals(setOf("ai"), old.getStringSet("hidden", null))
        val persisted = File(context.applicationInfo.dataDir, "shared_prefs/FITMangoUsability.xml").readText()
        assertTrue(persisted.contains(HomeDashboardOption.WATER.key))
        assertTrue(persisted.contains(HomeDashboardOption.CLASSIC.key))
    }

    @Test fun exportedLayoutRestoresIntoAnAlreadyCreatedStore() = runBlocking {
        val store = HomeDashboardPreferences(context)
        assertTrue(store.save(HomeDashboardOption.MASCOT, false))
        assertTrue(store.save(HomeDashboardOption.CREATINE, true))
        val backup = UsabilityPreferences.export(context)
        assertTrue(context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE).edit().clear().commit())
        assertTrue(store.read()[HomeDashboardOption.MASCOT])
        UsabilityPreferences.restore(context, backup)
        val restored = withTimeout(2_000) { store.layouts.first() }
        assertFalse(restored[HomeDashboardOption.MASCOT])
        assertTrue(restored[HomeDashboardOption.CREATINE])
        assertFalse(restored[HomeDashboardOption.CLASSIC])
    }

    @Test fun customizationCheckboxWritesTheActualNamedOptionWithoutChangingOthers() {
        var changed: Pair<HomeDashboardOption, Boolean>? = null
        val layout = mutableStateOf(HomeDashboardLayout())
        compose.setContent {
            MojaDietaAiTheme {
                HomeDashboardVisibilitySettings(layout.value, { option, enabled ->
                    changed = option to enabled
                    layout.value = HomeDashboardLayout(mapOf(option to enabled))
                }, {})
            }
        }
        compose.onNodeWithTag("home3_layout_WATER").assertIsOn().performClick()
        compose.onNodeWithTag("home3_layout_WATER").assertIsOff()
        compose.onNodeWithTag("home3_layout_MACROS").assertIsOn()
        compose.runOnIdle { assertEquals(HomeDashboardOption.WATER to false, changed) }
    }

    @Test fun dayColorsMigrateAndSurviveNewStoreBackupAndExplicitOff() = runBlocking {
        val legacy = context.getSharedPreferences("FITMangoPremium", Context.MODE_PRIVATE)
        assertTrue(legacy.edit().putBoolean("automaticDayPhase", true).commit())
        val option = HomeDashboardOption.DAY_COLORS
        val store = HomeDashboardPreferences(context)
        assertTrue(store.read()[option])
        store.migrateLegacyDayColors()
        val archive = UsabilityPreferences.export(context)
        assertTrue(archive.contains(option.key))
        assertTrue(legacy.edit().remove("automaticDayPhase").commit())
        assertTrue(context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE).edit().clear().commit())
        assertFalse(HomeDashboardPreferences(context).read()[option])
        UsabilityPreferences.restore(context, archive)
        assertTrue(HomeDashboardPreferences(context).read()[option])
        assertTrue(legacy.edit().putBoolean("automaticDayPhase", true).commit())
        assertTrue(store.save(option, false))
        store.migrateLegacyDayColors()
        assertFalse(HomeDashboardPreferences(context).read()[option])
        assertTrue(store.read()[HomeDashboardOption.WATER])
    }

    @Test fun phaseChangesAtExpectedLocalHours() {
        assertEquals(MangoDayPhase.NIGHT, mangoPhaseAtHour(4))
        assertEquals(MangoDayPhase.MORNING, mangoPhaseAtHour(5))
        assertEquals(MangoDayPhase.DAY, mangoPhaseAtHour(11))
        assertEquals(MangoDayPhase.EVENING, mangoPhaseAtHour(17))
        assertEquals(MangoDayPhase.NIGHT, mangoPhaseAtHour(21))
    }

    @Test fun dayColorSwitchInCustomizeUsesPersistedLayoutOption() {
        val layout = mutableStateOf(HomeDashboardLayout(mapOf(HomeDashboardOption.DAY_COLORS to true)))
        compose.setContent {
            MojaDietaAiTheme {
                HomeDashboardVisibilitySettings(layout.value, { option, enabled ->
                    layout.value = HomeDashboardLayout(mapOf(option to enabled))
                }, {})
            }
        }
        compose.onNodeWithTag("home_day_colors").assertIsOn().performClick()
        compose.onNodeWithTag("home_day_colors").assertIsOff()
        compose.onNodeWithTag("home3_layout_WATER").assertIsOn()
    }
}
