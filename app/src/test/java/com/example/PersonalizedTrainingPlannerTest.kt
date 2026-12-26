package com.example

import com.example.ui.components.StrengthExerciseLibrary
import com.example.viewmodel.*
import com.example.viewmodel.PersonalizedTrainingPlanner.Equipment
import com.example.viewmodel.PersonalizedTrainingPlanner.Focus
import com.example.viewmodel.PersonalizedTrainingPlanner.Place
import com.example.viewmodel.PersonalizedTrainingPlanner.Preferences
import com.example.viewmodel.PersonalizedTrainingPlanner.Split
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PersonalizedTrainingPlannerTest {
    private val start = LocalDate.parse("2026-12-26")
    private val prefs = Preferences(Place.HOME, setOf(Equipment.DUMBBELLS), Split.PPL, Focus.GLUTES, 3, 30)

    @Test fun personalSplitUsesChosenEquipmentAndExistingExerciseCatalogue() {
        val result = PersonalizedTrainingPlanner.suggest(start, prefs, SportsData(), emptyList())
        assertEquals(3, result.plans.size)
        assertTrue(result.plans.map { it.title.substringBefore(" —") } == listOf("PUSH", "PULL", "LEGS"))
        val names = result.plans.flatMap { it.exercises }.map { it.name }
        assertTrue("Wiosłowanie hantlami" in names)
        assertTrue(names.all { name -> StrengthExerciseLibrary.exercises.any { it.name == name } })
        assertFalse(names.any { it.contains("gumą") || it.contains("maszynie") || it.contains("Suwnica") ||
            it.contains("drążka") || it.contains("Podciąganie") })
        assertTrue(result.plans.all { it.exercises.isNotEmpty() && it.targetMinutes == 30 &&
            it.exercises.all { e -> e.sets == 2 } })
        assertTrue(result.plans.all { LocalDate.parse(it.date) >= start })
    }

    @Test fun bodyweightDoesNotInventPullEquipmentAndGymChoicesAreExplicit() {
        val base = prefs.copy(equipment = emptySet(), split = Split.FULL)
        val bodyweight = PersonalizedTrainingPlanner.suggest(start, base, SportsData(), emptyList())
        assertTrue(bodyweight.plans.isNotEmpty())
        assertTrue(bodyweight.notices.any { it.contains("przyciągania") })
        assertTrue(bodyweight.plans.flatMap { it.exercises }.none { it.name.contains("hantl") || it.name.contains("gumą") })
        assertTrue(PersonalizedTrainingPlanner.suggest(start, base.copy(split = Split.PPL), SportsData(), emptyList()).plans.isEmpty())
        val gym = prefs.copy(place = Place.GYM, equipment = setOf(Equipment.CABLE), split = Split.PPL)
        val gymPlan = PersonalizedTrainingPlanner.suggest(start, gym, SportsData(), emptyList())
        assertTrue(gymPlan.plans.flatMap { it.exercises }.any { it.name == "Ściąganie drążka" })
        assertFalse(gymPlan.plans.flatMap { it.exercises }.any { it.name == "Wiosłowanie na maszynie" || it.name == "Suwnica na nogi" })
        assertFalse(Equipment.CABLE in PersonalizedTrainingPlanner.equipmentFor(Place.HOME))
    }

    @Test fun occupiedAndCompletedDatesAreExcludedAndStalePreviewCannotOverwrite() {
        val occupied = SportPlan(start.toString(), "Mój PULL", false, sessionId = "existing", exercises = listOf(PlannedExercise("Wiosłowanie hantlami", 4, 10)))
        val session = WorkoutSessionStore.create(occupied, start.plusDays(2).toString(), 1L).copy(ended = 100L)
        val data = SportsData(plans = listOf(occupied), sets = listOf(SportSet("x", start.minusDays(1).toString(), "Wiosłowanie hantlami", 8, 10.0, 1L)))
        val plans = PersonalizedTrainingPlanner.suggest(start, prefs, data, listOf(session)).plans
        assertEquals(listOf(start.plusDays(4).toString()), plans.map { it.date })
        val edited = plans.first().copy(exercises = plans.first().exercises.mapIndexed { index, e ->
            if (index == 0) e.copy(sets = 3) else e
        })
        val saved = PersonalizedTrainingPlanner.apply(data, listOf(session), listOf(edited), start)
        assertEquals(occupied, saved.plans.first())
        assertEquals(data.sets, saved.sets)
        assertEquals(edited.exercises, saved.plans.last().exercises)
        assertTrue(saved.plans.last().sessionId.isNotBlank())
        assertTrue(runCatching { PersonalizedTrainingPlanner.apply(saved, listOf(session), listOf(edited), start) }.isFailure)
        assertTrue(runCatching { PersonalizedTrainingPlanner.apply(data, listOf(session), listOf(edited), start.plusDays(5)) }.isFailure)
    }
}
