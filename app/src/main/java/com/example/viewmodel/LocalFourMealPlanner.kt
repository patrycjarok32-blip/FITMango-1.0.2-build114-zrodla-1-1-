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
    private val categorySeparator = Regex("[/,;|]")

    private data class Candidate(val recipe: RecipeEntity, val key: String, val categories: Set<String>)

    fun generate(start: LocalDate, days: Int, recipes: List<RecipeEntity>,
        existing: List<MealPlanEntity>, targetCalories: Int): List<MealPlanEntity> {
        require(days in setOf(1, 3, 7))
        require(recipes.isNotEmpty()) { "Baza przepisów jest pusta. Dodaj przepisy przed generowaniem jadłospisu." }

        val available = recipes.asSequence().filter { it.id > 0L && it.title.isNotBlank() && it.calories > 0 }
            .map { Candidate(it, RecipeCategories.normalized(it.title), recipeSlots(it.category)) }.toList()
        require(available.isNotEmpty()) { "Brak przepisów z podaną kalorycznością. Uzupełnij kalorie w bazie przepisów." }
        val poolBySlot = SLOTS.associateWith { slot ->
            available.filter { slot in it.categories }.ifEmpty { available }
        }
        val keyById = available.associate { it.recipe.id to it.key }
        val firstDay = start.minusDays(ROTATION_DAYS)
        val lastDay = start.plusDays(days - 1L + ROTATION_DAYS)
        val mealsByDate = mutableMapOf<LocalDate, MutableList<MealPlanEntity>>()
        val usesByKey = mutableMapOf<String, MutableList<Long>>()
        fun keyOf(meal: MealPlanEntity) = keyById[meal.recipeId] ?: RecipeCategories.normalized(meal.recipeTitle)
        for (meal in existing) {
            // Undated legacy entries must not block slots or count as recent on a new week.
            val date = MealPlannerSupport.parsePlanDate(meal.dayOfWeek) ?: continue
            if (date < firstDay || date > lastDay) continue
            mealsByDate.getOrPut(date) { mutableListOf() }.add(meal)
            usesByKey.getOrPut(keyOf(meal)) { mutableListOf() }.add(date.toEpochDay())
        }

        val added = mutableListOf<MealPlanEntity>()
        for (offset in 0 until days) {
            val date = start.plusDays(offset.toLong())
            val day = date.toEpochDay()
            val scheduled = mealsByDate[date].orEmpty()
            val occupied = scheduled.mapTo(mutableSetOf()) { MealPlannerSupport.normalizeMealType(it.mealType) }
            val usedToday = scheduled.mapTo(mutableSetOf()) { keyOf(it) }
            for ((index, slot) in SLOTS.withIndex()) {
                if (slot in occupied) continue
                val pool = poolBySlot.getValue(slot)
                val ideal = targetCalories.coerceAtLeast(1) * shares[index]
                fun difference(candidate: Candidate) = abs(candidate.recipe.calories - ideal)
                val bestDifference = pool.minOf { difference(it) }
                // Rotate between similarly fitting dishes rather than trading away nutrition for variety.
                val viable = pool.filter { difference(it) <= bestDifference + maxOf(50.0, ideal * 0.15) }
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
            tag.contains("obiad") || tag.contains("lunch") ||
                RecipeCategories.canonical(tag) == "Obiad" -> "Obiad"
            tag.contains("kolac") || tag.contains("dinner") || tag.contains("supper") ||
                RecipeCategories.canonical(tag) == "Kolacja" -> "Kolacja"
            tag.contains("przekask") || tag.contains("snack") ||
                RecipeCategories.canonical(tag) == "Przekąska" -> "II śniadanie"
            else -> null
        }
    }.toSet()
}
