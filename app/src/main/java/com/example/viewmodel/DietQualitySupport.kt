package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.time.LocalDate

/** Read-only daily advice. A slot is a meal, not a recipe/component. */
internal object DietQualitySupport {
    data class Meal(
        val category: String,
        val components: Int,
        val eatenComponents: Int,
        val protein: Int?,
        val eatenProtein: Int?,
    ) {
        val finished get() = eatenComponents == components
    }

    data class Report(
        val meals: List<Meal>,
        val targetProtein: Int?,
        val eatenProtein: Int?,
        val recordedProtein: Int?,
        val produceGrams: Int?,
        val produceKnownEntries: Int,
        val produceEntries: Int,
        val fiberEaten: MealFiberSupport.Summary,
        val fiberRecorded: MealFiberSupport.Summary,
        val fiberKnownMeals: Int,
        val advice: String,
    ) {
        val completeMeals get() = meals.count { it.protein != null }
        val finishedMeals get() = meals.count { it.finished }
    }

    fun assess(
        date: LocalDate,
        rows: List<MealPlanEntity>,
        recipes: List<RecipeEntity>,
        ingredients: List<RecipeIngredientEntity>,
        targetProtein: Int?,
        paused: Boolean = false,
    ): Report? {
        if (paused) return null
        val iso = date.toString()
        val relevant = rows.filter { MealPlannerSupport.parsePlanDate(it.dayOfWeek) == date }
        if (relevant.isEmpty()) return null
        val duplicated = relevant.groupingBy { it.id }.eachCount().filterValues { it != 1 }.keys
        val meals = relevant.distinctBy { it.id }
        val byId = recipes.associateBy { it.id }
        fun validEaten(meal: MealPlanEntity) =
            meal.isCompleted && meal.completedDate == iso
        fun validStatus(meal: MealPlanEntity) =
            if (meal.isCompleted) meal.completedDate == iso else meal.completedDate.isNullOrBlank()
        fun category(meal: MealPlanEntity) = if (meal.mealType.isBlank()) "Inny posiłek"
            else MealPlannerSupport.normalizeMealType(meal.mealType)
        val nutrition = meals.associateWith { meal ->
            if (meal.id <= 0 || meal.id in duplicated || !validStatus(meal) ||
                !meal.servings.isFinite() || meal.servings <= 0f) null
            else IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                meal, byId[meal.recipeId], ingredients
            ).takeIf { n -> !n.isPartial &&
                n.calories != null && n.calories > 0 &&
                listOf(n.protein, n.carbs, n.fat).all { it != null && it >= 0 } }
        }
        fun total(components: List<MealPlanEntity>): Int? {
            var sum = 0L
            for (row in components) sum += nutrition[row]?.protein ?: return null
            return sum.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt()
        }
        val order = MealPlannerSupport.MEAL_CATEGORIES.map { it.canonicalName }
        val grouped = meals.groupBy(::category).entries.sortedWith(
            compareBy({ order.indexOf(it.key).let { idx -> if (idx == -1) order.size else idx } }, { it.key })
        )
        val mealRows = grouped.map { (name, components) ->
            val eaten = components.filter(::validEaten)
            Meal(name, components.size, eaten.size, total(components), total(eaten))
        }
        val eatenRows = meals.filter(::validEaten)
        val fibre = meals.associateWith { meal ->
            if (meal.id <= 0 || meal.id in duplicated || !validStatus(meal)) MealFiberSupport.Evidence()
            else MealFiberSupport.evidence(meal, byId[meal.recipeId], ingredients)
        }
        val fiberEaten = MealFiberSupport.summarize(eatenRows.map { fibre.getValue(it) })
        val fiberRecorded = MealFiberSupport.summarize(meals.map { fibre.getValue(it) })
        val fiberKnownMeals = grouped.count { (_, entries) -> entries.any { fibre.getValue(it).knownItems > 0 } }
        val consumed = total(eatenRows)
        val recorded = total(meals)
        val target = targetProtein?.takeIf { it > 0 }
        val pending = mealRows.filterNot { it.finished }
        // This is recognised produce with saved quantities, not all produce and
        // emphatically NOT a fibre total. Unknown quantities stay unknown.
        val produce = ProduceSupport.entries(eatenRows.filter { it.id > 0L && it.id !in duplicated &&
            it.servings.isFinite() && it.servings > 0f }, recipes, ingredients)
            .filter { it.category in setOf("vegetable", "fruit") }
        val measured = produce.mapNotNull { it.grams?.takeIf { grams -> grams.isFinite() && grams > 0 } }
        val grams = measured.takeIf { it.isNotEmpty() }?.sumOf { it.toDouble() }
            ?.takeIf { it in 0.0..Int.MAX_VALUE.toDouble() }?.toInt()
        val weakestPending = pending.filter { it.protein != null }.minByOrNull { it.protein!! }
        val mainMeals = mealRows.filter { it.category in setOf("Śniadanie", "Obiad", "Kolacja") }
        val highest = mainMeals.filter { it.protein != null }.maxByOrNull { it.protein!! }
        val lowest = mainMeals.filter { it.protein != null }.minByOrNull { it.protein!! }
        // Qualitative cue for a clearly concentrated *recorded* plan, not a
        // claimed ideal amount per meal nor a mandatory nutrition target.
        val concentrated = recorded != null && recorded > 0 && mainMeals.size == 3 &&
            highest?.protein != null && lowest?.protein != null &&
            highest.protein > recorded * .60 && lowest.protein < highest.protein * .25
        val advice = when {
            recorded == null -> {
                val firstMissing = mealRows.firstOrNull { it.protein == null }?.category
                if (firstMissing != null) "W posiłku „$firstMissing” sprawdź zapis porcji lub wartości odżywczych; nie zakładamy brakującego białka jako zera."
                else "Nie można bezpiecznie zsumować zapisanych wartości odżywczych."
            }
            target != null && recorded < target -> {
                val where = weakestPending?.category?.let { " w posiłku „$it”" } ?: " przy kolejnym planowaniu"
                "Aktualny zapis: $recorded/$target g celu białka. Planując pozostałe posiłki, rozważ źródło białka$where, np. skyr, tofu lub strączki."
            }
            concentrated -> {
                val lower = mainMeals.filter { it.category != highest?.category && !it.finished }.minByOrNull { it.protein!! }
                    ?: lowest!!
                "Większość zapisanego białka przypada na „${highest!!.category}”. Przy planowaniu rozważ bardziej równomierny rozkład, np. źródło białka w „${lower.category}”."
            }
            else -> "Przy kolejnym posiłku rozważ źródło błonnika, np. pełne ziarna, warzywa lub strączki. " +
                if (fiberRecorded.hasData) "Dane o błonniku dotyczą rozpoznanych źródeł." else "Brak odczytu ilości błonnika."
        }
        return Report(mealRows, target, consumed, recorded, grams, measured.size, produce.size,
            fiberEaten, fiberRecorded, fiberKnownMeals, advice)
    }
}
