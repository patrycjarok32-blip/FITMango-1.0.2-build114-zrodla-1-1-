package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** A read-only, local projection. The key of one day never depends on another date. */
internal object TrainingWeekMeals {
    enum class Focus(val label: String) {
        REGULAR("Zwykły dzień"),
        CARDIO("Cardio: pierwszeństwo dla przepisów z większym udziałem węglowodanów"),
        STRENGTH("Siłowy: pierwszeństwo dla przepisów z większym udziałem białka"),
        MIXED("Cardio i siłowy: uwzględniono oba rodzaje treningu")
    }

    data class Suggestion(val slot: String, val recipe: RecipeEntity)
    data class Day(val date: LocalDate, val plans: List<SportPlan>, val saved: List<MealPlanEntity>,
        val closed: Boolean, val focus: Focus, val suggestions: List<Suggestion>)
    data class Week(val monday: LocalDate, val days: List<Day>,
        val library: List<RecipeEntity>, val targetCalories: Int?)

    private val slots = listOf("Śniadanie" to .25, "II śniadanie" to .15, "Obiad" to .35, "Kolacja" to .25)
    private val runWords = Regex("\\b(run|bieganie|bieg|cardio|rower|cycling|plywanie|swim)\\b")
    private val strengthWords = Regex("\\b(silowy|silownia|strength|kalistenika|calisthenics|wzmacnianie)\\b")

    fun monday(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private val secondBreakfastNames = setOf("ii sniadanie", "drugie sniadanie", "second breakfast")
    private val categoryBreak = Regex("[/,;|]")

    fun matchesSlot(recipe: RecipeEntity, slot: String): Boolean {
        if (recipe.id <= 0 || recipe.title.isBlank() || recipe.source == QuickUseSupport.PRODUCT_SOURCE ||
            recipe.source == "Etykieta produktu" || recipe.source.startsWith("https://world.openfoodfacts.org/product/")) return false
        return recipe.category.split(categoryBreak).any { category ->
            val secondBreakfast = RecipeCategories.normalized(category) in secondBreakfastNames
            when (slot) {
                "Śniadanie" -> !secondBreakfast && RecipeCategories.matches(category, slot)
                "II śniadanie" -> secondBreakfast || RecipeCategories.matches(category, "Przekąska")
                "Obiad", "Kolacja" -> RecipeCategories.matches(category, slot)
                else -> false
            }
        }
    }

    private fun focus(plans: List<SportPlan>): Focus {
        val active = plans.filterNot { it.rest }
        val cardio = active.any { runWords.containsMatchIn(RecipeCategories.normalized("${it.category} ${it.title}")) }
        val strength = active.any { it.exercises.isNotEmpty() ||
            strengthWords.containsMatchIn(RecipeCategories.normalized("${it.category} ${it.title}")) }
        return when {
            cardio && strength -> Focus.MIXED
            cardio -> Focus.CARDIO
            strength -> Focus.STRENGTH
            else -> Focus.REGULAR
        }
    }

    fun project(week: LocalDate, today: LocalDate, plans: List<SportPlan>, meals: List<MealPlanEntity>,
        recipes: List<RecipeEntity>, targetCalories: Int?, closedDates: Set<String> = emptySet(),
        previous: Week? = null): Week {
        val monday = monday(week)
        val available = recipes.filter { recipe -> slots.any { matchesSlot(recipe, it.first) } }.distinctBy { it.id }
            .sortedBy { it.id }
        val target = targetCalories?.takeIf { it > 0 }
        val priorDays = previous?.takeIf { it.library == available && it.targetCalories == target }
            ?.days.orEmpty().associateBy { it.date }
        val byDate = plans.groupBy { it.date }
        val savedByDate = meals.groupBy { LegacyPlanDates.knownDate(it) }
        val pools by lazy { slots.associate { (slot, _) -> slot to available.filter { matchesSlot(it, slot) } } }
        val days = (0L..6L).map { offset ->
            val date = monday.plusDays(offset)
            val sessions = byDate[date.toString()].orEmpty()
            val saved = savedByDate[date].orEmpty().sortedBy { it.id }
            val closed = date < today || date.toString() in closedDates
            val prior = priorDays[date]
            if (prior != null && prior.plans == sessions && prior.saved == saved && prior.closed == closed) {
                prior
            } else {
                val mode = focus(sessions)
                val used = saved.mapTo(mutableSetOf()) { it.recipeId }
                val suggestions = if (closed) emptyList() else slots.mapNotNull { (slot, share) ->
                    if (saved.any { MealPlannerSupport.matchesMealCategory(it.mealType, slot) }) return@mapNotNull null
                    val candidates = pools.getValue(slot)
                    val distinct = candidates.filterNot { it.id in used }.ifEmpty { candidates }
                    val recipe = choose(distinct, mode, slot, date, target?.times(share)) ?: return@mapNotNull null
                    used += recipe.id
                    Suggestion(slot, recipe)
                }
                Day(date, sessions, saved, closed, mode, suggestions)
            }
        }
        return Week(monday, days, available, target)
    }

    private fun choose(pool: List<RecipeEntity>, focus: Focus, slot: String, date: LocalDate, ideal: Double?): RecipeEntity? {
        fun band(recipe: RecipeEntity): Int {
            if (recipe.calories <= 0) return 3
            if (ideal == null) return 0
            val delta = abs(recipe.calories - ideal)
            return when {
                delta <= ideal * .25 -> 0
                delta <= ideal * .5 -> 1
                else -> 2
            }
        }
        val highlightCarbs = focus == Focus.CARDIO || (focus == Focus.MIXED && slot != "Kolacja")
        val highlightProtein = focus == Focus.STRENGTH || (focus == Focus.MIXED && slot == "Kolacja")
        fun share(recipe: RecipeEntity): Double {
            if (recipe.calories <= 0 || !highlightCarbs && !highlightProtein) return 0.0
            val grams = if (highlightCarbs) recipe.carbs else recipe.protein
            return (grams * 4.0 / recipe.calories).takeIf { it in 0.0..1.0 } ?: 0.0
        }
        return pool.minWithOrNull(compareBy<RecipeEntity>(::band)
            .thenByDescending(::share)
            .thenBy { if (ideal != null && it.calories > 0) abs(it.calories - ideal) else 0.0 }
            // Tie-breakers are predictable after reopening; no neighboring day can reshuffle this date.
            .thenBy { Math.floorMod(it.id - date.toEpochDay(), 997L) }
            .thenBy { it.id })
    }
}
