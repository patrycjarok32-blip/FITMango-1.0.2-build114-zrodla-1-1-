package com.example

import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class MangoRewardProgressTest {
    @Test fun existingPointsAndOutfitsKeepTheirValueAndTheNextOutfitUsesSpendableBalance() {
        val cap = MangoRewardState(setOf("cap"), "cap")
        val points = MangoDailyTools.rewardPoints(7, 1)
        assertEquals(120, points)
        assertEquals(80, MangoRewardProgress.pointsToNextLevel(points))
        assertEquals(100, MangoRewardProgress.pointsToNextLevel(200))
        val balance = MangoRewardShop.balance(points, cap)
        assertEquals(20, balance)
        val next = requireNotNull(MangoRewardProgress.nextOutfit(cap))
        assertEquals("sport", next.id)
        assertEquals(180, MangoRewardProgress.missingFor(next, balance))
        assertEquals(0, MangoRewardProgress.missingFor(next, 201))
        assertNull(MangoRewardShop.purchase(cap, next.id, points))
        val classic = requireNotNull(MangoRewardShop.purchase(cap, "classic", points))
        assertEquals(cap.purchased, classic.purchased)
        assertEquals(balance, MangoRewardShop.balance(points, classic))
        assertEquals("classic", classic.equipped)
        assertNull(MangoRewardProgress.nextOutfit(MangoRewardState(
            MangoRewardShop.catalog.filter { it.price > 0 }.map { it.id }.toSet(), "royal"
        )))
    }

    @Test fun aRegularityBadgeStaysVisibleInTheFollowingWeek() {
        val monday = LocalDate.parse("2026-11-30")
        val week = (0..2).map { offset ->
            WorkoutSession("id$offset", monday.plusDays(offset.toLong()).toString(),
                "Siłowy", 1000L, emptyList(), ended = 2000L)
        }
        assertFalse(MangoRewardProgress.legacyStrengthBadges(week.take(2), monday.plusWeeks(1)).regularity)
        assertTrue(MangoRewardProgress.legacyStrengthBadges(week, monday.plusDays(2)).regularity)
        assertTrue(MangoRewardProgress.legacyStrengthBadges(week, monday.plusWeeks(1)).regularity)
        assertEquals(10, MangoRewardProgress.nextMilestone(7)?.sessions)
    }

    @Test fun highlightsTrainingFromDifferentDisciplinesWithoutRepeatingLabels() {
        val day = LocalDate.parse("2026-12-06")
        val facts = listOf(CompletedSportKind.RUN, CompletedSportKind.TREADMILL, CompletedSportKind.STRENGTH,
            CompletedSportKind.MOBILITY, CompletedSportKind.WALK).map {
            CompletedSportFact(day, it, 30L, null)
        }
        assertEquals(listOf("siła", "bieganie", "mobilność", "spacery"), MangoRewardProgress.activityHighlights(facts))
        assertTrue(MangoRewardProgress.activityHighlights(emptyList()).isEmpty())
    }
}
