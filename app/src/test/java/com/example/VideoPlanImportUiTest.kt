package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.VideoPlanImportCard
import com.example.ui.components.SportTodayDashboard
import com.example.ui.components.SportWeekPanel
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
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class VideoPlanImportUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun halloweenPreviewOnlySavesAndSchedulesAfterSeparateConfirmations() {
        val today = LocalDate.parse("2026-12-26")
        val saved = mutableStateOf(emptyList<VideoChallenge>())
        compose.setContent { MojaDietaAiTheme {
            CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    VideoPlanImportCard(saved.value, today, false,
                        onSave = { template, done ->
                            saved.value = VideoPlanImport.addTemplate(saved.value, template)
                            done()
                        }, onStart = { id, date, done ->
                            saved.value = VideoPlanImport.startCopy(saved.value, id, date, today)
                            done()
                        })
                }
            }
        } }
        compose.onNodeWithTag("video_plan_import_open").performScrollTo().performClick()
        compose.onNodeWithTag("video_plan_example").performScrollTo().performClick()
        compose.onNodeWithTag("video_plan_preview_5").assertExists()
        compose.onNodeWithTag("video_plan_preview_6").assertExists()
        compose.runOnIdle { assertTrue(saved.value.isEmpty()) }
        compose.onNodeWithTag("video_plan_save").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(6, saved.value.single().workouts.size)
            assertEquals("", saved.value.single().startedOn)
        }
        compose.onNodeWithTag("video_plan_confirm_start").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2, saved.value.size)
            assertEquals(today.toString(), saved.value.last().startedOn)
            assertTrue(saved.value.last().workouts.all { it.completedAt == 0L })
        }
    }

    @Test fun calendarAndTodayShowDatedVideoChecklistWithoutChangingWatchOrStrengthData() {
        val today = LocalDate.parse("2026-12-26")
        val template = VideoPlanImport.create(VideoPlanImport.parseText(VideoPlanImport.exampleText), "Halloween", 7)
        val started = VideoPlanImport.startCopy(listOf(template), template.id, today.minusDays(5), today.minusDays(5))
        val scheduled = started.last()
        val selected = mutableStateOf(today)
        val inPlan = mutableStateOf(started)
        val strength = SportPlan(today.toString(), "PULL", false, listOf(PlannedExercise("Goblet squat", 3, 10)))
        val sport = SportsData(plans = listOf(strength))
        var toggled: Pair<String, String>? = null
        compose.setContent { MojaDietaAiTheme {
            CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportTodayDashboard(today, sport, emptyList(), null, {}, {}, {}, {},
                        videoChallenges = inPlan.value, onToggleVideo = { id, w ->
                            toggled = id to w
                            inPlan.value = inPlan.value.map { c -> if (c.id != id) c else c.copy(workouts = c.workouts.map {
                                if (it.id == w) it.copy(completedAt = 1) else it
                            }) }
                        })
                    SportWeekPanel(today, selected.value, sport, emptyList(), { selected.value = it }, {}, {},
                        videoChallenges = inPlan.value)
                }
            }
        } }
        compose.onAllNodesWithText("Brzuch na stojąco", useUnmergedTree = true).assertCountEquals(2)
        compose.onAllNodesWithText("Przerażająca tabata", useUnmergedTree = true).assertCountEquals(2)
        val video = scheduled.workouts.first { it.day == 6 }
        compose.onAllNodesWithTag("video_plan_complete_${video.id}").onFirst().performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(scheduled.id to video.id, toggled)
            assertEquals(1, sport.plans.size)
            assertTrue(sport.history.isEmpty())
            assertEquals(template, inPlan.value.first())
        }
        compose.onNodeWithTag("video_plan_rest_${today.plusDays(1)}", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("sport_plan_day_${today.plusDays(1)}").performScrollTo().performClick()
        compose.onNodeWithText("Halloween: odpoczynek w tym planie").assertExists()
    }
}
