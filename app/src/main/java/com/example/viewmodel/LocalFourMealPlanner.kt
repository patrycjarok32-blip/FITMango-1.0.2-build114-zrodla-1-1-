package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Generates only references to recipes already present in the user's local database. */
object LocalFourMealPlanner {
    val SLOTS = listOf("Śniadanie", "II śniadanie", "Obiad", "Kolacja")
    private val shares = listOf(0.25, 0.15, 0.35, 0.25)
    private const val ROTATION_DAYS = 7L
    private val categorySeparator = Regex("[/,;|&]|\\s+(?:lub|and|or)\\s+", RegexOption.IGNORE_CASE)
    private val mainMealTags = Regex("\\b(?:dani[ae] glowne|danie obiadowe|main (?:courses?|dish(?:es)?|meals?)|entrees?|soups?|zup[ay])\\b")

    private val mainDishTitle = Regex("\\b(?:gulasz\\w*|zup[ay]|risotto|zapiekank\\w*|curry|leczo|stew|soup|casserole|casseroles|chili con carne|bigos)\\b")
    private val portionSizes = listOf(0.75f, 1.25f, 1.5f)

    /** Use the same occupancy rules for the dialog and the transactional generator. */
    fun missingSlots(date: LocalDate, existing: List<MealPlanEntity>): List<String> =
        missingSlots(existing.filter { LegacyPlanDates.knownDate(it) == date })

    private fun missingSlots(scheduled: List<MealPlanEntity>): List<String> {
        val occupied = scheduled.mapTo(mutableSetOf()) { MealPlannerSupport.normalizeMealType(it.mealType) }
        return SLOTS.filterNot { it in occupied }
    }

    private data class Candidate(val recipe: RecipeEntity, val key: String, val categories: Set<String>)

    private data class Choice(val candidate: Candidate, val servings: Float, val calories: Int) {
        val key get() = candidate.key
    }

    fun generate(start: LocalDate, days: Int, recipes: List<RecipeEntity>,
        existing: List<MealPlanEntity>, targetCalories: Int, pausedDates: Set<LocalDate> = emptySet(),
        lastGenerated: Map<String, String> = emptyMap()): List<MealPlanEntity> {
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
                val ideal = targetCalories.coerceAtLeast(1) * shares[index]
                val preferred = available.filter { slot in it.categories }
                val adjacent = available.filter { slot !in it.categories && compatibleAdjacent(slot, it) }
                val base = preferred.ifEmpty { adjacent.ifEmpty { available } }
                val bestDifference = base.minOf { abs(it.recipe.calories - ideal) }
                val safeTolerance = if (slot == "Obiad") ideal * 0.35 else maxOf(50.0, ideal * 0.22)
                val limit = maxOf(bestDifference + 50.0, safeTolerance)
                fun choices(pool: List<Candidate>, initialLimit: Double): List<Choice> =
                    pool.mapNotNull { candidate ->
                        val kcal = candidate.recipe.calories
                        if (abs(kcal - ideal) <= initialLimit) Choice(candidate, 1f, kcal)
                        else portionSizes.map { size -> Choice(candidate, size, (kcal.toDouble() * size).roundToInt()) }
                            .minByOrNull { abs(it.calories - ideal) }
                            ?.takeIf { abs(it.calories - ideal) <= safeTolerance }
                    }

                val preferredChoices = choices(base, limit)
                val adjacentChoices = if (preferred.isEmpty()) emptyList() else choices(adjacent, safeTolerance)
                val viable = preferredChoices + adjacentChoices
                val baseIds = base.mapTo(mutableSetOf()) { it.recipe.id }
                val recent = viable.associate { candidate ->
                    candidate.key to usesByKey[candidate.key].orEmpty().map { abs(day - it) }
                        .filter { it in 1L..ROTATION_DAYS }
                }
                val last = lastGenerated[historyKey(date, slot)]
                val selected = viable.minWithOrNull(
                    compareBy<Choice> { it.key in usedToday }
                        .thenBy { it.key == last }
                        .thenBy { recent.getValue(it.key).isNotEmpty() }
                        .thenBy { it.candidate.recipe.id !in baseIds }
                        .thenBy { recent.getValue(it.key).size }
                        .thenByDescending { recent.getValue(it.key).minOrNull() ?: Long.MAX_VALUE }
                        .thenBy { it.servings != 1f }
                        .thenBy { abs(it.calories - ideal) }
                        .thenBy { it.candidate.recipe.id }
                )!!
                val recipe = selected.candidate.recipe
                added += MealPlanEntity(dayOfWeek = date.toString(), mealType = slot, recipeId = recipe.id,
                    recipeTitle = recipe.title, servings = selected.servings, calories = selected.calories)
                usedToday += selected.key
                usesByKey.getOrPut(selected.key) { mutableListOf() }.add(day)
            }
        }
        return added
    }

    internal fun historyKey(date: LocalDate, slot: String) = "$date|$slot"

    private fun compatibleAdjacent(slot: String, candidate: Candidate): Boolean {
        val tags = candidate.categories
        return when (slot) {
            // Do not consume dinner-only recipes while planning lunch.
            "Obiad" -> tags.isEmpty() && mainDishTitle.containsMatchIn(candidate.key)
            "II śniadanie" -> "Śniadanie" in tags
            else -> false
        }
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
