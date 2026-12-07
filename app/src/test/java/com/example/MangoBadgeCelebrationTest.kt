package com.example

import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MangoBadgeCelebrationTest {
    private val day = LocalDate.parse("2026-12-07")

    @Test fun firstCompletionEarnsRealBadgeButReloadingAndEditingDoNot() {
        val active = WorkoutSession("session", day.toString(), "Siła", 100L, emptyList())
        val finished = active.copy(ended = 200L)
        fun badges(workouts: List<WorkoutSession>) =
            MangoRewardProgress.badgeTitles(SportsData(), workouts, emptyList(), day)
        assertTrue(MangoRewardProgress.newBadgeTitles(badges(emptyList()), badges(listOf(active))).isEmpty())
        val before = badges(listOf(active))
        val after = badges(listOf(finished))
        assertEquals(listOf("Pierwszy trening"), MangoRewardProgress.newBadgeTitles(before, after))
        assertTrue(MangoRewardProgress.newBadgeTitles(after, badges(listOf(finished.copy(effort = 5)))).isEmpty())
        assertTrue(MangoRewardProgress.newBadgeTitles(after, before).isEmpty())
    }

    @Test fun equalNumberOfBadgesDoesNotMaskAnotherNewAchievement() {
        val before = mapOf("plan:old" to "Plan A")
        val after = mapOf("plan:new" to "Plan B")
        assertEquals(listOf("Plan B"), MangoRewardProgress.newBadgeTitles(before, after))
        assertTrue(MangoRewardProgress.newBadgeTitles(before, before).isEmpty())
    }
}
