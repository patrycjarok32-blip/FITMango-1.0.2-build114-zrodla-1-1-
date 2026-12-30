package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.RecoveryCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MuscleRecoveryMapUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun existingRecoveryCardShowsAutomaticPartMapAndCollapsesWithoutManualInput() {
        val today = LocalDate.now()
        val end = Instant.now().minusSeconds(3600)
        val done = WorkoutSession("logged", end.atZone(ZoneId.systemDefault()).toLocalDate().toString(), "LEGS",
            end.minusSeconds(3600).toEpochMilli(), listOf(WorkoutEntry("Goblet squat", 1, 10, 15.0, true)),
            ended = end.toEpochMilli())
        val plan = SportPlan(today.toString(), "Dół", false,
            listOf(PlannedExercise("Goblet squat", 3, 10), PlannedExercise("Floor press", 2, 8)), sessionId = "next")
        val data = SportsData(plans = listOf(plan))
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) { RecoveryCard(data, today, listOf(done)) }
        } }
        compose.onNodeWithTag("mango_recovery_art").assertIsDisplayed()
        compose.onNodeWithTag("muscle_recovery_map").assertExists()
        compose.onNodeWithTag("muscle_recovery_next").assertTextContains("Dół", substring = true)
        compose.onNodeWithTag("muscle_recovery_overlap").assertTextContains("Uda", substring = true)
        compose.onNodeWithTag("muscle_recovery_row_THIGHS").assertDoesNotExist()
        compose.onNodeWithTag("muscle_recovery_expand").performScrollTo().performClick()
        compose.onNodeWithTag("muscle_recovery_row_THIGHS").assertExists()
        compose.onNodeWithTag("muscle_recovery_row_CHEST").assertExists()
        compose.onNodeWithTag("muscle_recovery_selected").assertTextEquals("Uda")
        compose.onNodeWithTag("muscle_recovery_sets").assertTextContains("Ostatnie 14 dni: 1 seria", substring = true)
        compose.onNodeWithTag("muscle_recovery_back").performScrollTo().performClick()
        compose.onNodeWithTag("muscle_recovery_silhouette_back").performScrollTo().performTouchInput {
            click(Offset(width * .42f, height * .317f))
        }
        compose.onNodeWithTag("muscle_recovery_selected").assertTextEquals("Plecy")
        compose.onNodeWithTag("muscle_recovery_status").assertTextEquals("Brak danych o obciążeniu")
        compose.onNodeWithTag("muscle_recovery_front").performScrollTo().performClick()
        compose.onNodeWithTag("muscle_recovery_silhouette_front").performScrollTo().performTouchInput {
            click(Offset(width * .426f, height * .632f))
        }
        compose.onNodeWithTag("muscle_recovery_selected").assertTextEquals("Uda")
        compose.onNodeWithText("Brak zapisu nie oznacza odpoczynku", substring = true).assertExists()
        compose.onNodeWithText("Dodaj / popraw samopoczucie", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("muscle_recovery_expand").performScrollTo().performClick()
        compose.onNodeWithTag("muscle_recovery_row_THIGHS").assertDoesNotExist()
    }
}
