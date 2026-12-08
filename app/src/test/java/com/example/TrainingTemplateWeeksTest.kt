package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.TrainingTemplateWeeksDialog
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
class TrainingTemplateWeeksTest {
    @get:Rule val compose = createComposeRule()
    private val first = LocalDate.of(2026, 12, 29)
    private val session = ImportedWorkoutTemplate("PUSH", listOf(PlannedExercise("Pompki", 3, 8)))
    private val templates = listOf(session, session.copy(title = "PULL"), session.copy(title = "LEGS"))

    @Test fun schedulesTheSamePatternAcrossYearsAndPreservesExistingSessionsAndHistory() {
        val run = SportPlan(first.toString(), "Bieg", false, category = "Cardio", sessionId = "run")
        val already = SportPlan(first.plusDays(7).toString(), session.title, false, session.exercises, sessionId = "old")
        val rest = SportPlan(first.plusDays(9).toString(), "Odpoczynek", true)
        val history = listOf(SportSession("watch", "Bieg", "2026-12-28T10:00:00Z", "2026-12-28T10:30:00Z", "Health Connect"))
        val old = SportsData(plans = listOf(run, already, rest), history = history, linkedActivities = mapOf("run" to "watch"))
        val p = TrainingTemplateWeeks.preview(templates, first, 3, old.plans)
        assertEquals(first.plusDays(20), p.end)
        assertEquals(7, p.additions.size)
        assertEquals(1, p.duplicates)
        assertEquals(1, p.restDaysSkipped)
        assertEquals(first.toString(), p.additions.first().date)
        assertEquals(first.plusDays(18).toString(), p.additions.last().date)
        val merged = TrainingTemplateWeeks.apply(old, p)
        assertEquals(old.plans, merged.plans.take(3))
        val newIds = merged.plans.drop(3).map { it.sessionId }
        assertEquals(7, newIds.toSet().size)
        assertTrue(newIds.all { it.isNotBlank() })
        assertEquals(old.history, merged.history)
        assertEquals(old.linkedActivities, merged.linkedActivities)
        assertTrue(TrainingTemplateWeeks.preview(templates, first, 3, merged.plans).additions.isEmpty())
    }

    @Test fun longerImportsKeepTheirSpacingAndRepeatInWholeBlocks() {
        val imported = List(7) { index -> session.copy(title = "Trening ${index + 1}") }
        assertEquals(2, TrainingTemplateWeeks.blockWeeks(imported))
        val p = TrainingTemplateWeeks.preview(imported, first, 4, emptyList())
        assertEquals(14, p.additions.size)
        assertEquals(first.plusDays(12).toString(), p.additions[6].date)
        assertEquals(first.plusDays(14).toString(), p.additions[7].date)
    }

    @Test fun dialogShowsNewCountAndAppliesOnlyTheChosenNumberOfWeeks() {
        var chosen: Int? = null
        compose.setContent {
            MojaDietaAiTheme {
                TrainingTemplateWeeksDialog("Dom", templates, first, emptyList(), false, null, {}, { chosen = it })
            }
        }
        compose.onNodeWithTag("training_template_weeks_count").assertTextEquals("1")
        compose.onNodeWithTag("training_template_weeks_increase").performClick()
        compose.onNodeWithTag("training_template_weeks_increase").performClick()
        compose.onNodeWithTag("training_template_add_count").assertTextEquals("Do dodania: 9")
        compose.runOnIdle { assertNull(chosen) }
        compose.onNodeWithTag("training_template_confirm").performClick()
        compose.runOnIdle { assertEquals(3, chosen) }
    }
}
