package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.UserProfileEntity
import com.example.ui.components.RecompositionCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class RecompositionCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyHistoryDoesNotShowZeroAndOpensExistingProfileControls() {
        var profileOpened = false
        val today = LocalDate.parse("2027-01-03")
        val report = RecompositionSupport.build(today, 30, today.toString(), emptyList(), emptyList(),
            emptyList(), emptyList(), SportsData(), EffectsSettings())
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RecompositionCard(report, UserProfileEntity(goal = "Rekompozycja", targetProtein = 114),
                        { profileOpened = true }, {}, {})
                }
            }
        }
        compose.onNodeWithTag("recomposition_report").assertExists()
        compose.onNodeWithText("Talia: Brak danych").assertExists()
        compose.onNodeWithText("Białko: brak danych / 114 g (aktualny cel)").assertExists()
        compose.onNodeWithText("Cele i makro").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(profileOpened) }
    }
}
