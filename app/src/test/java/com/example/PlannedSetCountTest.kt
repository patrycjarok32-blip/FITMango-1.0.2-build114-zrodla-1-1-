package com.example

import android.os.Bundle
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.PlannedSetCountControl
import com.example.ui.components.TrainingTemplateWeeksDialog
import com.example.ui.components.applyTemplateSetOverrides
import com.example.ui.components.resetTemplateSetOverrides
import com.example.ui.components.setTemplateSetOverride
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
class PlannedSetCountTest {
    @get:Rule val compose = createComposeRule()
    private val program = ImportedTrainingPrograms.all.first()
    private val otherProgram = ImportedTrainingPrograms.all[1]
    private val firstDay = LocalDate.of(2026, 12, 21)

    @Test fun templateControlAddsOneSetAcrossNewWeeksWithoutOverwritingASession() {
        val originalDay = program.days.first()
        val existing = SportPlan(firstDay.toString(), originalDay.title, false,
            originalDay.exercises, sessionId = "existing")
        val existingPlan = SportsData(plans = listOf(existing))
        var updated: SportsData? = null
        compose.setContent {
            MojaDietaAiTheme {
                var draft by remember { mutableStateOf(Bundle()) }
                var preview by remember { mutableStateOf(false) }
                val days = applyTemplateSetOverrides(program, draft)
                val exercise = days.first().exercises.first()
                androidx.compose.foundation.layout.Column {
                    PlannedSetCountControl(exercise, "home_0_0", enabled = true) { count ->
                        draft = setTemplateSetOverride(program, 0, 0, count, draft)
                    }
                    androidx.compose.material3.Button(onClick = { preview = true }) {
                        androidx.compose.material3.Text("Podgląd")
                    }
                }
                if (preview) {
                    TrainingTemplateWeeksDialog(program.name, days, firstDay, existingPlan.plans, false,
                        null, { preview = false }) { weeks ->
                        updated = TrainingTemplateWeeks.apply(
                            existingPlan, TrainingTemplateWeeks.preview(days, firstDay, weeks, existingPlan.plans))
                        preview = false
                    }
                }
            }
        }
        compose.onNodeWithTag("planned_set_count_home_0_0").assertTextEquals("4")
        compose.onNodeWithTag("planned_set_add_home_0_0").performClick()
        compose.onNodeWithTag("planned_set_count_home_0_0").assertTextEquals("5")
        compose.onNodeWithText("Podgląd").performClick()
        compose.onNodeWithTag("training_template_weeks_increase").performClick()
        compose.onNodeWithTag("training_template_add_count").assertTextEquals("Do dodania: 5")
        compose.runOnIdle { assertNull(updated) }
        compose.onNodeWithTag("training_template_confirm").performClick()
        compose.runOnIdle {
            val plans = requireNotNull(updated).plans
            assertEquals(existing, plans.first())
            val next = plans.single { it.date == firstDay.plusWeeks(1).toString() }
            assertEquals(5, next.exercises.first().sets)
            assertEquals(originalDay.exercises.drop(1), next.exercises.drop(1))
            val player = WorkoutSessionStore.create(next, next.date)
            assertEquals((1..5).toList(),
                player.entries.filter { it.exercise == originalDay.exercises.first().name }.map { it.number })
            assertEquals(4, program.days.first().exercises.first().sets)
        }
    }

    @Test fun resetOnlyAffectsTheSelectedTemplateAndBoundsAreEnforced() {
        val a = setTemplateSetOverride(program, 0, 0, 5, Bundle())
        val b = setTemplateSetOverride(otherProgram, 0, 0, 4, a)
        assertSame(b, setTemplateSetOverride(program, 0, 0, 13, b))
        val result = resetTemplateSetOverrides(program.id, b)
        assertEquals(program.days, applyTemplateSetOverrides(program, result))
        assertEquals(4, applyTemplateSetOverrides(otherProgram, result).first().exercises.first().sets)
        assertEquals(5, applyTemplateSetOverrides(program, b).first().exercises.first().sets)
    }

    @Test fun directEditOnlyChangesTheSelectedUnstartedSessionOnTheSameDay() {
        val original = SportPlan(firstDay.toString(), "LEGS", false,
            listOf(PlannedExercise("Przysiad", 4, 10, 60)), sessionId = "legs")
        val another = original.copy(title = "PUSH", sessionId = "push")
        val data = SportsData(plans = listOf(original, another))
        val revised = applyPlannedSetCounts(data, original, listOf(5), emptyList(), firstDay)
        assertEquals(another, revised.plans[1])
        assertEquals(PlannedExercise("Przysiad", 5, 10, 60), revised.plans[0].exercises.single())
        assertTrue(runCatching { applyPlannedSetCounts(
            data, original, listOf(5), listOf(WorkoutSessionStore.create(original, original.date)), firstDay,
        ) }.isFailure)
        assertTrue(runCatching { applyPlannedSetCounts(
            revised, original, listOf(6), emptyList(), firstDay,
        ) }.isFailure)
    }
}
