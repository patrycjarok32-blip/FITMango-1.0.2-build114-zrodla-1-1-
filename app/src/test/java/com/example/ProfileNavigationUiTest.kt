package com.example

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.ProfileAppearanceSettings
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DietaViewModel
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class ProfileNavigationUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var app: Application
    @Before fun setup() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("FITMangoProfileNavigation", 0).edit().clear().commit()
        app.getSharedPreferences("FITMangoMotion", 0).edit().putBoolean("reduced", true).commit()
    }
    private fun open() {
        val vm = ViewModelProvider(compose.activity)[DietaViewModel::class.java]
        compose.setContent { MojaDietaAiTheme { ProfileScreen(vm) } }
    }
    @Test fun appearanceHasBothThemeAndMotionControlsWithoutAnExtraExpansionStep() {
        // Test the same appearance UI used by ProfileScreen without starting unrelated
        // Room/backup flows while Robolectric settles the first measurement pass.
        compose.setContent { MojaDietaAiTheme { ProfileAppearanceSettings() } }
        compose.onNodeWithTag("theme_light").assertIsDisplayed()
        compose.onNodeWithTag("profile_content").performScrollToNode(hasTestTag("reduce_animations"))
        val motion = compose.onNodeWithTag("reduce_animations")
        motion.assertIsDisplayed().assertIsOn()
        compose.onNodeWithTag("section_motion").assertDoesNotExist()
        motion.performClick().assertIsOff()
        compose.runOnIdle {
            org.junit.Assert.assertFalse(app.getSharedPreferences("FITMangoMotion", 0).getBoolean("reduced", true))
        }
    }

    @Test fun detailBackRestoresTheSelectedTabAndItsScrollPosition() {
        open()
        compose.onNodeWithTag("profile_tab_settings").performClick()
        compose.onNodeWithTag("profile_content").performScrollToNode(hasTestTag("profile_tile_about"))
        compose.onNodeWithTag("profile_tile_about").performClick()
        compose.onNodeWithTag("installed_build_label").assertExists()
        compose.onNodeWithTag("profile_detail_back").performClick()
        compose.onNodeWithTag("profile_tab_settings").assertIsSelected()
        compose.onNodeWithTag("profile_tile_about").assertIsDisplayed()
        compose.onNodeWithTag("profile_tab_progress").performClick()
        compose.onNodeWithTag("profile_tile_body_photos").assertExists()
        compose.onNodeWithTag("profile_tab_settings").performClick()
        compose.onNodeWithTag("profile_tile_about").assertIsDisplayed()
    }
    @Test fun quickPhotoActionOpensTheNewSetFormAndReturnsToTheOriginalTab() {
        open()
        compose.onNodeWithTag("profile_quick_body_photos_new").performClick()
        // Standalone profile details show their contents without a collapsible section.
        // Verify the actual new-set form instead of the old section tag/heading.
        compose.onNodeWithTag("profile_content").performScrollToNode(hasText("Nowy zestaw zdjęć sylwetki"))
        compose.onNodeWithText("Nowy zestaw zdjęć sylwetki").assertIsDisplayed()
        compose.onNodeWithTag("body_photo_date_picker").assertExists()
        compose.onNodeWithTag("profile_detail_back").performClick()
        compose.onNodeWithTag("profile_tab_profile").assertIsSelected()
    }
    @Test fun selectedTabAndDetailReturnSurviveStateRecreation() {
        val vm = ViewModelProvider(compose.activity)[DietaViewModel::class.java]
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MojaDietaAiTheme { ProfileScreen(vm) } }
        compose.onNodeWithTag("profile_tab_settings").performClick()
        compose.onNodeWithTag("profile_tile_appearance").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("theme_light").assertExists()
        compose.onNodeWithTag("profile_detail_back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("profile_tab_settings").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("profile_tab_settings").assertIsSelected()
    }
    @Test fun aSavedTabIsUsedOnOpeningTheProfile() {
        app.getSharedPreferences("FITMangoProfileNavigation", 0).edit().putString("tab", "progress").commit()
        open()
        compose.onNodeWithTag("profile_tab_progress").assertIsSelected()
        compose.onNodeWithTag("profile_tile_measurements").assertExists()
        compose.onNodeWithTag("profile_tile_calculator").assertDoesNotExist()
    }
}
