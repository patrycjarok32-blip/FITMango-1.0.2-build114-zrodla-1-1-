package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.*
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class ReelWorkoutLibraryUiTest {
    @get:Rule val compose = createComposeRule()
    private val day = LocalDate.parse("2027-01-02")
    private val draft = requireNotNull(InstagramWorkoutImport.treadmill("Marsz z rolki",
        InstagramTreadmillImport.Scheme(listOf(
            InstagramTreadmillImport.Stage(1, 5, InstagramTreadmillImport.Range(0.0, 1.0), InstagramTreadmillImport.Range(3.0, 4.0)),
            InstagramTreadmillImport.Stage(6, 10, InstagramTreadmillImport.Range(2.0, 3.0), InstagramTreadmillImport.Range(3.0, 4.0))
        ), 10, null)))

    @Test fun libraryAfterStrengthSelectsAnExistingSchemeAndShowsTheManualTreadmillTimer() {
        val state = mutableStateOf(ReelWorkoutLibrary.save(SportsData(), draft))
        val id = state.value.reelLibrary.single().id
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ReelWorkoutLibraryCard(state.value, day, false, ReelLibraryActions(
                    use = { selected, date, done ->
                        val (next, plan) = ReelWorkoutLibrary.use(state.value, selected, LocalDate.parse(date))
                        state.value = next; done(plan)
                    }, rename = { _, _, _ -> error("Unexpected rename") },
                    remove = { _, _ -> error("Unexpected removal") },
                    openDay = { error("Treadmill should stay in post-workout panel") }
                ), afterStrength = true, recommendedIncline = 2)
            }
        } }
        compose.onNodeWithTag("reel_library_open").performClick()
        compose.onNodeWithTag("reel_library_search").performScrollTo().performTextInput("Marsz")
        compose.onNodeWithTag("reel_library_item_$id").performScrollTo().performClick()
        compose.onNodeWithTag("reel_library_use").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("imported_treadmill_timer").assertExists()
        compose.onNodeWithText("Maksymalne nachylenie: 2%").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_control").performScrollTo().assertIsEnabled()
        compose.runOnIdle {
            assertEquals(1, state.value.plans.size)
            assertEquals(day.toString(), state.value.plans.single().date)
            assertTrue(state.value.history.isEmpty())
            assertNull(TreadmillTimer.session)
        }
    }

    @Test fun calendarSelectsCalendarDayWithoutTypingAndPreservesUtcDate() {
        val selected = mutableStateOf(LocalDate.parse("2027-03-18"))
        compose.setContent { MojaDietaAiTheme {
            SportCalendarDateButton(selected.value, "Data docelowa", "test_sport_calendar",
                excluded = LocalDate.parse("2027-03-18")) { selected.value = it }
        } }
        compose.onNodeWithTag("test_sport_calendar").performClick()
        compose.onNodeWithTag("test_sport_calendar_picker").assertExists()
        compose.onNodeWithTag("test_sport_calendar_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("test_sport_calendar_day_2027-03-19").performClick()
        compose.onNodeWithTag("test_sport_calendar_confirm").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(LocalDate.parse("2027-03-19"), selected.value) }
        assertEquals(LocalDate.parse("2027-10-31"), SportCalendarDates.date(SportCalendarDates.millis(LocalDate.parse("2027-10-31"))))
    }
}
