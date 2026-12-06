package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.MangoRewardsPanel
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.MangoLegacyBadges
import com.example.viewmodel.MangoRewardShop
import com.example.viewmodel.MangoRewardState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MangoRewardsPanelUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun wardrobeIsCollapsedAndUnlockRequiresConfirmation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val before = MangoRewardState(setOf("cap"), "cap")
        MangoRewardShop.save(context, before)
        var changes = 0
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MangoRewardsPanel(30, 0, MangoLegacyBadges(false, false), 2 to 3,
                        "dni", listOf("bieganie"), {}, { changes++ })
                }
            }
        }
        compose.onNodeWithText("200 pkt do wydania").assertExists()
        compose.onNodeWithText("Twój zapisany ruch: bieganie").assertExists()
        compose.onNodeWithTag("mango_wardrobe_sport").assertDoesNotExist()
        compose.onNodeWithTag("mango_wardrobe_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("mango_wardrobe_sport").performScrollTo().performClick()
        compose.onNodeWithText("Anuluj").performClick()
        compose.runOnIdle {
            assertEquals(before, MangoRewardShop.load(context))
            assertEquals(0, changes)
        }
        compose.onNodeWithTag("mango_wardrobe_sport").performScrollTo().performClick()
        compose.onNodeWithTag("mango_wardrobe_confirm").performClick()
        compose.onNodeWithText("0 pkt do wydania").assertExists()
        compose.onNodeWithText("Poziom 4 • 300 pkt zdobytych").assertExists()
        compose.runOnIdle {
            assertEquals(MangoRewardState(setOf("cap", "sport"), "sport"), MangoRewardShop.load(context))
            assertEquals(1, changes)
        }
    }
}
