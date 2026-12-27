package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.MangoCompactAdviceCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MangoCompactAdviceCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyOneHintVisibleUntilExpandedAndNoEmptyCard() {
        val tips = mutableStateOf(listOf(
            MangoTodayTip("Krótki sen", MangoTipDestination.RECOVERY),
            MangoTodayTip("Brak białka", MangoTipDestination.MEALS),
            MangoTodayTip("Możliwe duplikaty", MangoTipDestination.WATCH_REVIEW),
            MangoTodayTip("Czwarta wskazówka", MangoTipDestination.SPORT)))
        var opened: MangoTipDestination? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MangoCompactAdviceCard(tips.value) { opened = it }
                }
            }
        }
        compose.onNodeWithTag("mango_daily_tip_text").assertExists()
        compose.onNodeWithText("Brak białka").assertDoesNotExist()
        compose.onNodeWithTag("mango_daily_tip_expand").performScrollTo().performClick()
        compose.onNodeWithText("Brak białka").assertExists()
        compose.onNodeWithText("Możliwe duplikaty").assertExists()
        compose.onNodeWithText("Czwarta wskazówka").assertDoesNotExist()
        compose.onNodeWithTag("mango_daily_tip_action_2").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(MangoTipDestination.WATCH_REVIEW, opened) }
        compose.onNodeWithTag("mango_daily_tip_expand").performScrollTo().performClick()
        compose.onNodeWithText("Brak białka").assertDoesNotExist()
        compose.runOnIdle { tips.value = emptyList() }
        compose.onNodeWithTag("mango_daily_coach").assertDoesNotExist()
    }
}
