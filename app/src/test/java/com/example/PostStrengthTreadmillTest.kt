package com.example

import com.example.viewmodel.PostStrengthTreadmill
import com.example.ui.components.treadmillFocus
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Assert.*
import org.junit.Test

class PostStrengthTreadmillTest {
    @Test fun requiresThisSuccessfulSaveAndAtLeastOneDoneSet() {
        val pending = WorkoutSession("legDay", "2026-12-17", "LEGS", 10,
            listOf(WorkoutEntry("Przysiad", 1, 8, 10.0, true)))
        val finished = pending.copy(ended = 100)
        assertFalse(PostStrengthTreadmill.shouldOffer(null, finished))
        assertFalse(PostStrengthTreadmill.shouldOffer("other", finished))
        assertFalse(PostStrengthTreadmill.shouldOffer(pending.id, pending))
        assertFalse(PostStrengthTreadmill.shouldOffer(finished.id, finished.copy(entries = emptyList())))
        assertTrue(PostStrengthTreadmill.shouldOffer(finished.id, finished))
    }

    @Test fun stagesFillExactlyTwentyMinutesAndTimerOnlyCountsWhileRunning() {
        val plan = PostStrengthTreadmill
        assertEquals(1_200_000L, plan.totalMillis)
        assertEquals("Rozgrzewka", plan.suggest(PostStrengthTreadmill.Focus.UPPER, 6).stageAt(239_999L)?.name)
        assertEquals("Marsz", plan.suggest(PostStrengthTreadmill.Focus.UPPER, 6).stageAt(240_000L)?.name)
        assertEquals("Schłodzenie", plan.suggest(PostStrengthTreadmill.Focus.UPPER, 6).stageAt(960_000L)?.name)
        assertNull(plan.suggest(PostStrengthTreadmill.Focus.UPPER, 6).stageAt(1_200_000L))
        assertEquals(75_000L, plan.elapsed(75_000L, -1L, 900_000L))
        assertEquals(80_000L, plan.elapsed(75_000L, 900_000L, 905_000L))
        assertEquals(plan.totalMillis, plan.elapsed(75_000L, 1L, 10_000_000L))
    }
    @Test fun suggestedInclineIsSpecificAndChangesAreTimeBounded() {
        val treadmill = PostStrengthTreadmill
        val lower = treadmill.suggest(PostStrengthTreadmill.Focus.LOWER_OR_FULL, 4)
        val upper = treadmill.suggest(PostStrengthTreadmill.Focus.UPPER, 4)
        assertEquals(listOf("1%", "1%", "1%"), lower.stages.map { it.incline })
        assertEquals(listOf("1%", "1%", "1%"), upper.stages.map { it.incline })
        assertEquals(listOf("1%", "2%", "1%"), treadmill.suggest(PostStrengthTreadmill.Focus.UPPER, 3).stages.map { it.incline })
        assertEquals("1%", treadmill.suggest(PostStrengthTreadmill.Focus.UNKNOWN, 3).stages[1].incline)
        listOf(0, 6, 8).forEach { effort ->
            PostStrengthTreadmill.Focus.values().forEach { focus ->
                assertTrue(treadmill.suggest(focus, effort).stages.all { it.incline == "1%" })
            }
        }
        for (effort in 0..10) {
            PostStrengthTreadmill.Focus.values().forEach { focus ->
                val stages = treadmill.suggest(focus, effort).stages
                assertEquals("1%", stages.first().incline)
                assertEquals("1%", stages.last().incline)
                assertTrue(stages.all { it.incline.removeSuffix("%").toInt() in 1..12 })
            }
        }
        assertNull(lower.recentChange(299_999L))
        assertEquals(lower.stages[1], lower.recentChange(300_000L))
        assertNull(lower.recentChange(330_000L))
        assertEquals(lower.stages[2], lower.recentChange(900_000L))
        assertNull(lower.recentChange(treadmill.totalMillis))
    }

    @Test fun manualLimitsKeepGuidedIntervalsAndNeverIncreaseIntensity() {
        val treadmill = PostStrengthTreadmill
        val plan = treadmill.suggestGuided(PostStrengthTreadmill.Focus.UPPER, 3)
        for (limit in 1..12) {
            val custom = plan.withInclineLimit(limit)
            assertEquals(plan.stages.map { it.name to it.minutes }, custom.stages.map { it.name to it.minutes })
            assertEquals(plan.stages.map { it.speed }, custom.stages.map { it.speed })
            assertEquals(plan.stages.map { "${minOf(limit, it.incline.removeSuffix("%").toInt())}%" }, custom.stages.map { it.incline })
            assertEquals(minOf(3, limit), custom.maximumIncline)
            assertEquals(20, custom.stages.sumOf { it.minutes })
        }
        assertEquals(listOf("1%", "1%", "1%", "1%", "1%", "1%"), plan.withInclineLimit(1).stages.map { it.incline })
        assertEquals("2%", plan.withInclineLimit(2).recentChange(540_000L)?.incline)
        assertEquals(plan, plan.withInclineLimit(12))
        assertSame(plan, plan.withInclineLimit(0))
        assertSame(plan, plan.withInclineLimit(13))
        for (effort in 0..10) {
            val lower = treadmill.suggestGuided(PostStrengthTreadmill.Focus.LOWER_OR_FULL, effort)
            assertEquals(lower, lower.withInclineLimit(12))
        }
    }

    @Test fun guidedWalkUsesStrengthEffortForAlternatingStagesAndNextCue() {
        val treadmill = PostStrengthTreadmill
        val easyUpper = treadmill.suggestGuided(PostStrengthTreadmill.Focus.UPPER, 3)
        assertEquals(listOf("1%", "2%", "1%", "3%", "1%", "1%"), easyUpper.stages.map { it.incline })
        val atStart = requireNotNull(easyUpper.stepAt(0))
        assertEquals(240_000L, atStart.endsAt)
        assertEquals("Wejście", atStart.next?.name)
        assertEquals("2%", easyUpper.recentChange(240_000L)?.incline)
        assertEquals("1%", easyUpper.recentChange(420_000L)?.incline)
        assertEquals("3%", easyUpper.recentChange(540_000L)?.incline)
        for (effort in 0..10) {
            PostStrengthTreadmill.Focus.values().forEach { focus ->
                val guided = treadmill.suggestGuided(focus, effort)
                assertEquals(20, guided.stages.sumOf { it.minutes })
                assertEquals(guided.stages.size, guided.stages.map { it.name }.distinct().size)
                assertNull(guided.stepAt(treadmill.totalMillis))
                if (focus != PostStrengthTreadmill.Focus.UPPER || effort !in 1..5) {
                    assertTrue(guided.stages.all { it.incline == "1%" })
                }
            }
        }
    }

    @Test fun progressAndPauseAreBasedOnElapsedTimeNotScreenTicks() {
        val support = PostStrengthTreadmill
        val plan = support.suggest(PostStrengthTreadmill.Focus.UPPER, 6)
        val running = TreadmillTimer.Session("test", plan, 0, 1_000L)
        val paused = running.toggle(601_000L)
        assertFalse(paused.running)
        assertEquals(0.5f, support.progress(paused.elapsed(6_000_000L)), 0.001f)
        val resumed = paused.toggle(7_000_000L)
        assertEquals("10:01", support.formatTime(resumed.elapsed(7_001_000L)))
        assertEquals("0:01", support.formatTime(1L, roundUp = true))
        assertEquals(1f, support.progress(resumed.elapsed(9_000_000L)), 0.001f)
    }

    @Test fun actualCompletedSetsDriveThePlanAndHighEffortOverridesIntensity() {
        val upper = WorkoutSession("custom", "2026-12-17", "Mój trening", 10, listOf(
            WorkoutEntry("Floor press", 1, 8, 10.0, true),
            WorkoutEntry("Goblet squat", 1, 8, 10.0, false)
        ), ended = 100, effort = 6)
        val lower = upper.copy(title = "PUSH", entries = upper.entries.map { it.copy(done = true) })
        val unknown = upper.copy(entries = listOf(WorkoutEntry("Własna odmiana ćwiczenia", 1, 10, 5.0, true)))

        val upperPlan = PostStrengthTreadmill.suggest(treadmillFocus(upper), 5)
        val lowerPlan = PostStrengthTreadmill.suggest(treadmillFocus(lower), lower.effort)
        val intense = PostStrengthTreadmill.suggest(treadmillFocus(upper), 8)
        assertEquals(PostStrengthTreadmill.Variant.UPPER, upperPlan.variant)
        assertEquals(PostStrengthTreadmill.Variant.LOWER, lowerPlan.variant)
        assertEquals(PostStrengthTreadmill.Variant.HARD, intense.variant)
        assertEquals(PostStrengthTreadmill.Variant.EASY,
            PostStrengthTreadmill.suggest(treadmillFocus(unknown), 6).variant)
        assertEquals(PostStrengthTreadmill.Variant.EASY,
            PostStrengthTreadmill.suggest(treadmillFocus(upper), 0).variant)
        assertEquals("Rozgrzewka", lowerPlan.stageAt(299_999L)?.name)
        assertEquals("Marsz", lowerPlan.stageAt(300_000L)?.name)
        assertEquals("Schłodzenie", lowerPlan.stageAt(900_000L)?.name)
        val steady = PostStrengthTreadmill.suggest(treadmillFocus(upper), upper.effort)
        assertEquals(PostStrengthTreadmill.Variant.UPPER_STEADY, steady.variant)
        assertEquals("1%", steady.stages[1].incline)
        assertEquals("1%", intense.stages[1].incline)
        assertEquals("2–3", intense.stages[1].speed)
        assertEquals("2,5–3,5", upperPlan.stages[1].speed)
        assertEquals("1%", upperPlan.stages[1].incline)
        assertTrue(upperPlan.stages[1].cue.contains("1%"))
        assertTrue(lowerPlan.stages[1].cue.contains("1%"))
        listOf(upperPlan, lowerPlan, intense).forEach { plan ->
            assertEquals(20, plan.stages.sumOf { it.minutes })
            assertNull(plan.stageAt(PostStrengthTreadmill.totalMillis))
        }
    }
}
