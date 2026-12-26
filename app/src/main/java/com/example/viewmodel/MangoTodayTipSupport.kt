package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.UserProfileEntity
import java.time.LocalDate

/** One read-only recommendation derived from the diary, never from estimated expenditure. */
internal enum class MangoTipDestination(val action: String) {
    MEALS("Jadłospis"), NUTRITION_FIX("Uzupełnij"), SPORT("Trening"), RECOVERY("Regeneracja")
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
                 dietPaused: Boolean, sports: SportsData, workouts: List<WorkoutSession>): MangoTodayTip? {
        val day = SportTodaySupport.build(today, sports, workouts)
        val active = day.activeWorkout
        if (active != null) return MangoTodayTip("Masz rozpoczętą sesję. Możesz wrócić do niej, gdy będziesz gotowa.", MangoTipDestination.SPORT)
        val check = sports.recovery.firstOrNull { it.date == today.toString() }
        // Use the user's own dated check-in, not assumptions from a missing/old watch record.
        if (check != null && (check.energy in 1..2 || check.fatigue in 4..5)) {
            return MangoTodayTip("Dzisiejsze samopoczucie: rozważ odpoczynek lub lżejszą aktywność.", MangoTipDestination.RECOVERY)
        }
        // Do not give nutritional targets, completeness or approval reminders on Diet Break.
        if (!dietPaused && meals != null && !meals.isComplete) {
            return MangoTodayTip("Uzupełnij brakujące dane posiłków, aby sprawdzić bilans dnia.", MangoTipDestination.NUTRITION_FIX)
        }
        day.nextSession?.let {
            return MangoTodayTip("W planie została sesja: ${it.plan.title.take(70)}. Rozpocznij, gdy będziesz gotowa.", MangoTipDestination.SPORT)
        }
        if (day.isRestDay && day.sessions.isEmpty()) {
            return MangoTodayTip("Dziś w planie regeneracja. Dostosuj odpoczynek do samopoczucia.", MangoTipDestination.RECOVERY)
        }
        if (dietPaused || meals == null) return null
        if (meals.loggedCount + meals.remainingCount == 0) {
            return MangoTodayTip("Nie ma zapisanych posiłków na dziś. Możesz ułożyć swój plan.", MangoTipDestination.MEALS)
        }
        // Projection, not actual intake. Only use the explicitly saved targets and complete nutrition.
        val fullProtein = meals.logged.protein!!.toLong() + meals.remaining.protein!!.toLong()
        val fullCalories = meals.logged.calories!!.toLong() + meals.remaining.calories!!.toLong()
        val proteinGap = profile?.targetProtein?.takeIf { it > 0 }?.let { it.toLong() - fullProtein }
        val calorieGap = profile?.targetCalories?.takeIf { it > 0 }?.let { it.toLong() - fullCalories }
        if (proteinGap != null && proteinGap >= 10) {
            return MangoTodayTip("Z zapisanych posiłków brakuje ok. $proteinGap g do celu białka. Sprawdź skład jadłospisu.", MangoTipDestination.MEALS)
        }
        if (calorieGap != null && calorieGap >= 150) {
            return MangoTodayTip("Suma zapisanych posiłków jest o ok. $calorieGap kcal niższa od celu. Możesz przejrzeć plan.", MangoTipDestination.MEALS)
        }
        if (day.sessions.isNotEmpty() && day.sessions.all { it.status == TodaySessionStatus.COMPLETE }) {
            return MangoTodayTip("Zaplanowane sesje zostały zaliczone. Sprawdź podsumowanie treningu.", MangoTipDestination.SPORT)
        }
        return null
    }
}
