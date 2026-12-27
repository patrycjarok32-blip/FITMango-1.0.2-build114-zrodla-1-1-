package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.UserProfileEntity
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.Duration

/** Read-only suggestions derived from saved facts, never from estimated expenditure. */
internal enum class MangoTipDestination(val action: String) {
    MEALS("Jadłospis"), NUTRITION_FIX("Uzupełnij"), SPORT("Trening"), RECOVERY("Regeneracja"), WATCH_REVIEW("Aktywności")
}
internal data class MangoTodayTip(val text: String, val destination: MangoTipDestination)

internal data class MangoTipMeals(
    val loggedCount: Int,
    val remainingCount: Int,
    val logged: ScaledMealNutrition,
    val remaining: ScaledMealNutrition,
) {
    private fun complete(nutrition: ScaledMealNutrition) =
        !nutrition.isPartial && listOf(nutrition.calories, nutrition.protein, nutrition.carbs,
            nutrition.fat).all { it != null && it >= 0 }

    val isComplete: Boolean get() = complete(logged) && complete(remaining)
}

internal object MangoTodayTipSupport {
    /** Eaten and remaining are disjoint. Today's plan projection includes only saved portions. */
    fun meals(today: LocalDate, meals: List<MealPlanEntity>, recipes: List<RecipeEntity>,
              ingredients: List<RecipeIngredientEntity>): MangoTipMeals {
        val date = today.toString()
        val scheduled = meals.filter { MealPlannerSupport.matchesDay(it.dayOfWeek, date) }
        val logged = MealQueueSupport.eaten(scheduled, date)
        val remaining = MealQueueSupport.remaining(scheduled, date)
        return MangoTipMeals(logged.size, remaining.size,
            IngredientSubstitutionSupport.totalMealNutrition(logged, recipes, ingredients),
            IngredientSubstitutionSupport.totalMealNutrition(remaining, recipes, ingredients))
    }

    fun evaluate(today: LocalDate, meals: MangoTipMeals?, profile: UserProfileEntity?,
                 dietPaused: Boolean, sports: SportsData, workouts: List<WorkoutSession>): MangoTodayTip? =
        recommendations(today, meals, profile, dietPaused, sports, workouts).firstOrNull()

    /** Show actions, not repeated dashboard facts. At most one tip per destination. */
    fun recommendations(today: LocalDate, meals: MangoTipMeals?, profile: UserProfileEntity?,
                        dietPaused: Boolean, sports: SportsData, workouts: List<WorkoutSession>,
                        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): List<MangoTodayTip> {
        val day = SportTodaySupport.build(today, sports, workouts)
        val tips = mutableListOf<MangoTodayTip>()
        if (day.activeWorkout != null)
            tips.add(MangoTodayTip("Masz rozpoczętą sesję. Wróć do treningu.", MangoTipDestination.SPORT))
        val readiness = SportRecoveryAssessment.estimate(sports, today, workouts, now, zone)
        if (readiness.level == SportRecoveryAssessment.Level.CAUTION) {
            tips.add(MangoTodayTip(
                "${readiness.cautionReason ?: "Regeneracja wymaga ostrożności."} Rozważ lżejszy wysiłek.",
                MangoTipDestination.RECOVERY))
        }
        // Known duplicates are already excluded from the activity projection. Only surface
        // ambiguous overlapping imports rather than asking users to link everything by hand.
        if (ambiguousWatchOverlap(today, sports.history, now, zone)) {
            tips.add(MangoTodayTip("Możliwy podwójny zapis treningu: nakładające się odczyty.", MangoTipDestination.WATCH_REVIEW))
        }
        if (!dietPaused && meals != null) {
            if (!meals.isComplete) {
                tips.add(MangoTodayTip("Brak pełnych danych odżywczych posiłków.", MangoTipDestination.NUTRITION_FIX))
            } else if (meals.loggedCount + meals.remainingCount == 0) {
                if (profile != null) tips.add(MangoTodayTip("Nie ma zapisanych posiłków na dziś.", MangoTipDestination.MEALS))
            } else {
                val fullProtein = meals.logged.protein!!.toLong() + meals.remaining.protein!!.toLong()
                val fullCalories = meals.logged.calories!!.toLong() + meals.remaining.calories!!.toLong()
                val proteinGap = profile?.targetProtein?.takeIf { it > 0 }?.let { it.toLong() - fullProtein }
                val calorieGap = profile?.targetCalories?.takeIf { it > 0 }?.let { it.toLong() - fullCalories }
                val gaps = buildList {
                    if (proteinGap != null && proteinGap >= 10) add("$proteinGap g białka")
                    if (calorieGap != null && calorieGap >= 150) add("$calorieGap kcal")
                }
                if (gaps.isNotEmpty()) tips.add(MangoTodayTip(
                    "W planie dnia brakuje ok. ${gaps.joinToString(" i ")}.", MangoTipDestination.MEALS))
            }
        }
        // Planned and completed totals are already on the tiles, so don't repeat them as tips.
        // A resumed workout remains actionable. On Diet Break, only training/recovery/data checks remain.
        if (tips.isEmpty() && dietPaused) day.nextSession?.let {
            tips.add(MangoTodayTip("Następna sesja: ${it.plan.title.take(70)}.", MangoTipDestination.SPORT))
        }
        return tips.distinctBy { it.destination }.take(3)
    }

    internal fun ambiguousWatchOverlap(today: LocalDate, history: List<SportSession>,
                                       now: Instant, zone: ZoneId): Boolean {
        val rows = history.filter { row ->
            if (ActivityRecoverySupport.manual(row)) return@filter false
            val start = runCatching { Instant.parse(row.start) }.getOrNull() ?: return@filter false
            val end = runCatching { Instant.parse(row.end) }.getOrNull() ?: return@filter false
            val type = SportSessionPresentation.typeKey(row.activityType)
            start.atZone(zone).toLocalDate() == today && end > start && end <= now &&
                type != null && type !in setOf("OTHER_WORKOUT", "UNKNOWN")
        }
        val distinct = ActivityRecoverySupport.unique(rows).sortedBy { Instant.parse(it.start) }
        for ((index, a) in distinct.withIndex()) {
            val aStart = Instant.parse(a.start); val aEnd = Instant.parse(a.end)
            for (j in index + 1 until distinct.size) {
                val b = distinct[j]
                val bStart = Instant.parse(b.start)
                if (bStart >= aEnd) break
                if (a.source == b.source || a.activityType != b.activityType) continue
                val bEnd = Instant.parse(b.end)
                val overlap = Duration.between(maxOf(aStart, bStart), minOf(aEnd, bEnd)).seconds
                val longer = maxOf(Duration.between(aStart, aEnd).seconds, Duration.between(bStart, bEnd).seconds)
                if (longer > 0 && overlap.toDouble() / longer >= 0.8) return true
            }
        }
        return false
    }
}
