package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.StrengthProgressDashboard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.SportSet
import com.example.viewmodel.SportsData
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class StrengthProgressCompactUiTest {
    @get:Rule val compose = createComposeRule()
    private val date = LocalDate.parse("2026-12-26")

    @Test fun compactSummaryOpensWeightedExerciseDetailsOnlyOnDemand() {
        val data = SportsData(sets = listOf(
            SportSet("squat", date.toString(), "Przysiad", 10, 15.0, 100L),
            SportSet("core", date.toString(), "Dead bug", 20, 0.0, 200L),
        ))
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StrengthProgressDashboard(data, date)
            }
        } }
        compose.onNodeWithText("Ostatni trening: 2026-12-26 • 2 serii").assertExists()
        compose.onNodeWithTag("strength_progress_summary").assertTextEquals("Przysiad • 15 kg × 10 powt.")
        compose.onNodeWithText("90 dni").assertDoesNotExist()
        compose.onNodeWithText("Wykres maksymalnego ciężaru", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("strength_progress_details").performClick()
        compose.onNodeWithText("Ćwiczenie: Przysiad ▾").assertExists()
        compose.onNodeWithText("Rekord ciężaru: 15 kg").assertExists()
        compose.onNodeWithText("Wykres maksymalnego ciężaru", substring = true).assertExists()
        compose.onNodeWithTag("strength_progress_details").performScrollTo().performClick()
        compose.onNodeWithText("90 dni").assertDoesNotExist()
    }

    @Test fun bodyweightUsesRepetitionsInsteadOfZeroWeightChart() {
        val data = SportsData(sets = listOf(
            SportSet("core", date.toString(), "Dead bug", 20, 0.0, 200L),
        ))
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StrengthProgressDashboard(data, date)
            }
        } }
        compose.onNodeWithTag("strength_progress_summary").assertTextEquals("Dead bug • 20 powt. • masa własna")
        compose.onNodeWithTag("strength_progress_details").performClick()
        compose.onNodeWithText("Masa własna • najwięcej powtórzeń w serii: 20").assertExists()
        compose.onNodeWithText("Wykres maksymalnego ciężaru", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Rekord ciężaru", substring = true).assertDoesNotExist()
        compose.onNodeWithText("▼ Pełna historia ćwiczenia").performScrollTo().performClick()
        compose.onNodeWithText("• 20 powt. • masa własna").assertExists()
    }
}
