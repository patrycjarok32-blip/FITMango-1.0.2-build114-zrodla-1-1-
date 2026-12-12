package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import java.time.LocalDate
import kotlin.math.abs

/** Generates only references to recipes already present in the user's local database. */
object LocalFourMealPlanner {
    val SLOTS = listOf("Śniadanie", "II śniadanie", "Obiad", "Kolacja")
    private val shares = listOf(0.25, 0.15, 0.35, 0.25)
    private const val ROTATION_DAYS = 7L
    private val categorySeparator = Regex("[/,;|&]|\\s+(?:lub|and|or)\\s+", RegexOption.IGNORE_CASE)
    private val mainMealTags = Regex("\\b(?:dani[ae] glowne|danie obiadowe|main (?:courses?|dish(?:es)?|meals?)|entrees?|soups?|zup[ay])\\b")

    /** Use the same occupancy rules for the dialog and the transactional generator. */
    fun missingSlots(date: LocalDate, existing: List<MealPlanEntity>): List<String> =
        missingSlots(existing.filter { LegacyPlanDates.knownDate(it) == date })

    private fun missingSlots(scheduled: List<MealPlanEntity>): List<String> {
        val occupied = scheduled.mapTo(mutableSetOf()) { MealPlannerSupport.normalizeMealType(it.mealType) }
        return SLOTS.filterNot { it in occupied }
    }

    private data class Candidate(val recipe: RecipeEntity, val key: String, val categories: Set<String>)

    fun generate(start: LocalDate, days: Int, recipes: List<RecipeEntity>,
        existing: List<MealPlanEntity>, targetCalories: Int, pausedDates: Set<LocalDate> = emptySet()): List<MealPlanEntity> {
        require(days in setOf(1, 3, 7))
        // A complete plan is a no-op even when its original recipes are no longer in the library.
        val lastPlannedDay = start.plusDays(days - 1L)
        val firstDay = start.minusDays(ROTATION_DAYS)
        val lastDay = lastPlannedDay.plusDays(ROTATION_DAYS)
        val mealsByDate = existing.mapNotNull { meal ->
            // Only dates recoverable from the entry itself are allowed to occupy slots.
            LegacyPlanDates.knownDate(meal)?.takeIf { it in firstDay..lastDay }?.let { it to meal }
        }.groupBy({ it.first }, { it.second })
        val gapsByDate = (0 until days).map { start.plusDays(it.toLong()) }.filterNot { it in pausedDates }
            .associateWith { date -> missingSlots(mealsByDate[date].orEmpty()) }
        if (gapsByDate.values.all { it.isEmpty() }) return emptyList()
        require(recipes.isNotEmpty()) { "Baza przepisów jest pusta. Dodaj przepisy przed generowaniem jadłospisu." }

        val available = recipes.asSequence().filter { it.id > 0L && it.title.isNotBlank() && it.calories > 0 }
            .map { Candidate(it, RecipeCategories.normalized(it.title), recipeSlots(it.category)) }.toList()
        require(available.isNotEmpty()) { "Brak przepisów z podaną kalorycznością. Uzupełnij kalorie w bazie przepisów." }
        val poolBySlot = SLOTS.associateWith { slot ->
            available.filter { slot in it.categories }.ifEmpty { available }
        }
        val keyById = available.associate { it.recipe.id to it.key }
        val usesByKey = mutableMapOf<String, MutableList<Long>>()
        fun keyOf(meal: MealPlanEntity) = keyById[meal.recipeId] ?: RecipeCategories.normalized(meal.recipeTitle)
        mealsByDate.forEach { (date, meals) ->
            meals.forEach { usesByKey.getOrPut(keyOf(it)) { mutableListOf() }.add(date.toEpochDay()) }
        }

        val added = mutableListOf<MealPlanEntity>()
        for ((date, gaps) in gapsByDate) {
            val day = date.toEpochDay()
            val usedToday = mealsByDate[date].orEmpty().mapTo(mutableSetOf()) { keyOf(it) }
            for (slot in gaps) {
                val index = SLOTS.indexOf(slot)
                val pool = poolBySlot.getValue(slot)
                val ideal = targetCalories.coerceAtLeast(1) * shares[index]
                fun difference(candidate: Candidate) = abs(candidate.recipe.calories - ideal)
                val bestDifference = pool.minOf { difference(it) }
                // Lunch portions vary more. Admit sensible alternates even if one recipe
                // matches the calorie target exactly; do not relax the range around an outlier.
                val limit = if (slot == "Obiad") maxOf(bestDifference + 50.0, ideal * 0.35)
                    else bestDifference + maxOf(50.0, ideal * 0.15)
                val viable = pool.filter { difference(it) <= limit }
                val recent = viable.associate { candidate ->
                    candidate.key to usesByKey[candidate.key].orEmpty().map { abs(day - it) }
                        .filter { it in 1L..ROTATION_DAYS }
                }
                val selected = viable.minWithOrNull(
                    compareBy<Candidate> { it.key in usedToday }
                        .thenBy { recent.getValue(it.key).size }
                        .thenByDescending { recent.getValue(it.key).minOrNull() ?: Long.MAX_VALUE }
                        .thenBy { difference(it) }
                        .thenBy { it.recipe.id }
                )!!
                val recipe = selected.recipe
                added += MealPlanEntity(dayOfWeek = date.toString(), mealType = slot, recipeId = recipe.id,
                    recipeTitle = recipe.title, servings = 1f, calories = recipe.calories)
                usedToday += selected.key
                usesByKey.getOrPut(selected.key) { mutableListOf() }.add(day)
            }
        }
        return added
    }

    private fun recipeSlots(category: String): Set<String> = category.split(categorySeparator).mapNotNull { part ->
        val tag = RecipeCategories.normalized(part).trim('"', '[', ']').trim()
        when {
            tag.startsWith("ii sniad") || tag.startsWith("drugie sniad") || tag.contains("second breakfast") ||
                tag.endsWith("breakfast ii") || tag.endsWith("breakfast 2") || tag.endsWith("sniadanie ii") -> "II śniadanie"
            tag.contains("sniadan") || tag.contains("breakfast") ||
                RecipeCategories.canonical(tag) == "Śniadanie" -> "Śniadanie"
            tag.contains("obiad") || tag.contains("lunch") || mainMealTags.containsMatchIn(tag) ||
                RecipeCategories.canonical(tag) == "Obiad" -> "Obiad"
            tag.contains("kolac") || tag.contains("dinner") || tag.contains("supper") ||
                RecipeCategories.canonical(tag) == "Kolacja" -> "Kolacja"
            tag.contains("przekask") || tag.contains("snack") ||
                RecipeCategories.canonical(tag) == "Przekąska" -> "II śniadanie"
            else -> null
        }
    }.toSet()
}
