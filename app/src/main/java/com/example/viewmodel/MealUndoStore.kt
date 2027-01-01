package com.example.viewmodel

import androidx.room.withTransaction
import com.example.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

/** Up to ten guarded reversible actions from the current session. */
class MealUndoStore(private val database: AppDatabase) {
    private val dao = database.dietaDao()
    private val mutex = PersonalDataGate.mutex
    private data class State(val meal: MealPlanEntity?, val ingredients: List<RecipeIngredientEntity>, val recipe: RecipeEntity?, val baseIngredients: List<RecipeIngredientEntity>)
    private sealed interface Action {
        data class Edit(val id: Long, val recipeId: Long, val before: State, val after: State) : Action
        data class Edits(val changes: List<Edit>) : Action
        data class AddedMeal(val meal: MealPlanEntity) : Action
        data class AddedIngredient(val mealId: Long, val ingredient: RecipeIngredientEntity) : Action
    }
    data class Entry(val id: String, val label: String, val time: Long)
    private val actions = linkedMapOf<String, Action>()
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries = _entries.asStateFlow()
    private val _label = MutableStateFlow<String?>(null)
    val label = _label.asStateFlow()

    fun clear() { actions.clear(); _entries.value = emptyList(); _label.value = null }
    fun dismissLabel() { _label.value = null }

    /** Keep live guarded undo snapshots valid; the same gate prevents a racing edit. */
    internal suspend fun <T> withProtectedRecipeIds(block: suspend (Set<Long>) -> T): T = mutex.withLock {
        val ids = mutableSetOf<Long>()
        actions.values.forEach { action -> when (action) {
            is Action.Edit -> ids.add(action.recipeId)
            is Action.Edits -> ids.addAll(action.changes.map { it.recipeId })
            is Action.AddedMeal -> ids.add(action.meal.recipeId)
            is Action.AddedIngredient -> dao.mealById(action.mealId)?.let { ids.add(it.recipeId) }
        } }
        block(ids)
    }
    private suspend fun state(id: Long, recipeId: Long) = State(dao.mealPlanById(id),
        dao.ingredientsForRecipeDirect(-id).sortedBy { it.id }, dao.recipeById(recipeId), dao.ingredientsForRecipeDirect(recipeId).sortedBy { it.id })

    suspend fun edit(id: Long, label: String, mutation: suspend () -> Unit) = mutex.withLock {
        val change = database.withTransaction {
            val current = dao.mealPlanById(id) ?: error("Posiłek już nie istnieje.")
            val recipeId = dao.recipeForMeal(current)?.id ?: current.recipeId
            val before = state(id, recipeId)
            mutation()
            val after = state(id, recipeId)
            if (before == after) null else Action.Edit(id, recipeId, before, after)
        }
        if (change != null) record(label, change)
    }

    /** Apply bulk completion atomically and record a single guarded undo action. */
    internal suspend fun editMany(ids: List<Long>, label: String, requireAll: Boolean = false, mutation: suspend (Long) -> Boolean): Int = mutex.withLock {
        val changes = database.withTransaction {
            val result = mutableListOf<Action.Edit>()
            for (id in ids.distinct()) {
                val current = dao.mealPlanById(id)
                if (current == null) {
                    if (requireAll) error("Posiłek już nie istnieje.")
                    continue
                }
                val recipeId = dao.recipeForMeal(current)?.id ?: current.recipeId
                val before = state(id, recipeId)
                if (!mutation(id)) {
                    if (requireAll) error("Skład posiłku się zmienił.")
                    continue
                }
                val after = state(id, recipeId)
                if (before != after) result.add(Action.Edit(id, recipeId, before, after))
            }
            result
        }
        if (changes.isNotEmpty()) record(label, Action.Edits(changes))
        changes.size
    }

    suspend fun addMeal(label: String, insert: suspend () -> Long): Long = mutex.withLock {
        val meal = database.withTransaction {
            val id = insert()
            dao.mealPlanById(id) ?: error("Nie udało się odczytać zapisanego posiłku.")
        }
        record(label, Action.AddedMeal(meal))
        meal.id
    }

    /** Slot additions are one meal: find the actual entry and save under the same ID atomically.
     *  Older multi-dish slots prefer the unfinished main entry; completed entries are corrections.
     */
    internal suspend fun addProductToSlot(day: String, category: String, product: SubstituteCandidate,
        quantity: Float, unit: String, create: suspend () -> Long): Long = mutex.withLock {
        val change = database.withTransaction {
            val target = dao.getAllMealPlans().first().filter {
                MealPlannerSupport.matchesDay(it.dayOfWeek, day) &&
                    MealPlannerSupport.matchesMealCategory(it.mealType, category)
            }.sortedWith(compareBy<MealPlanEntity> { it.isCompleted && it.completedDate == day }
                .thenBy { it.id }).firstOrNull()
            if (target == null) {
                val id = create()
                Action.AddedMeal(dao.mealPlanById(id) ?: error("Nie udało się zapisać posiłku."))
            } else {
                val id = dao.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                    mealPlanId = target.id,
                    originalIngredientName = IngredientSubstitutionSupport.EXTRA_PREFIX + java.util.UUID.randomUUID(),
                    originalBaseQuantity = 0f, originalUnit = unit, candidate = product,
                    baseQuantityPerServing = quantity / MealPlannerSupport.safeServings(target.servings), unit = unit))
                val ingredient = dao.ingredientsForRecipeDirect(-target.id).single { it.id == id }
                refreshCalories(target)
                Action.AddedIngredient(target.id, ingredient)
            }
        }
        record("Składnik zapisany w posiłku", change)
        when (change) {
            is Action.AddedMeal -> change.meal.id
            is Action.AddedIngredient -> change.mealId
            else -> error("Nieprawidłowa zmiana posiłku.")
        }
    }

    suspend fun addIngredient(id: Long, label: String, insert: suspend (MealPlanEntity) -> Long) = mutex.withLock {
        val ingredient = database.withTransaction {
            val meal = dao.mealPlanById(id) ?: error("Posiłek już nie istnieje.")
            val ingredientId = insert(meal)
            val created = dao.ingredientsForRecipeDirect(-id).single { it.id == ingredientId }
            require(IngredientSubstitutionSupport.getSubstitutionsForMeal(id, listOf(created))
                .singleOrNull()?.let(IngredientSubstitutionSupport::isExtra) == true)
            refreshCalories(meal)
            created
        }
        record(label, Action.AddedIngredient(id, ingredient))
    }

    private fun record(label: String, change: Action) {
        val entry = Entry(java.util.UUID.randomUUID().toString(), label, System.currentTimeMillis())
        actions[entry.id] = change
        _entries.value = (listOf(entry) + _entries.value).take(10)
        actions.keys.retainAll(_entries.value.map { it.id }.toSet())
        _label.value = label
    }

    private suspend fun refreshCalories(meal: MealPlanEntity) {
        val recipe = dao.recipeById(meal.recipeId)
            ?: dao.getAllRecipes().first().find { it.title == meal.recipeTitle }
        val base = recipe?.let { dao.ingredientsForRecipeDirect(it.id) }.orEmpty()
        val rows = base + dao.ingredientsForRecipeDirect(-meal.id)
        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, rows)
        nutrition.calories?.let { dao.updateMealPlan(meal.copy(calories = it)) }
    }

    suspend fun undo(entryId: String? = null): Boolean = mutex.withLock {
        val id = entryId ?: _entries.value.firstOrNull()?.id ?: return@withLock false
        val saved = actions[id] ?: return@withLock false
        database.withTransaction {
            when (saved) {
                is Action.AddedMeal -> {
                    val current = dao.mealPlanById(saved.meal.id)
                    if (current != null) {
                        require(current == saved.meal && dao.ingredientsForRecipeDirect(-current.id).isEmpty()) {
                            "Ten posiłek został później zmieniony. Nie można bezpiecznie cofnąć dodania."
                        }
                        // The recipe may be reused separately. Undo only the new plan entry.
                        dao.deleteMealPlan(current)
                    }
                }
                is Action.AddedIngredient -> {
                    val meal = dao.mealPlanById(saved.mealId)
                    val ingredient = dao.ingredientsForRecipeDirect(-saved.mealId).find { it.id == saved.ingredient.id }
                    if (meal != null && ingredient != null) {
                        require(ingredient == saved.ingredient) {
                            "Ten składnik został później zmieniony. Nie można bezpiecznie cofnąć dodania."
                        }
                        dao.deleteIngredient(ingredient)
                        refreshCalories(meal)
                    }
                }
                is Action.Edit -> restoreEdit(saved)
                is Action.Edits -> saved.changes.forEach { restoreEdit(it) }
            }
            Unit
        }
        actions.remove(id); _entries.value = _entries.value.filterNot { it.id == id }
        _label.value = _entries.value.firstOrNull()?.label; true
    }
    private suspend fun restoreEdit(saved: Action.Edit) {
        val current = state(saved.id, saved.recipeId)
        // Keep a later edit from another screen/background writer intact.
        require(current.meal == saved.after.meal && current.ingredients == saved.after.ingredients && current.baseIngredients == saved.after.baseIngredients &&
            comparable(current.recipe) == comparable(saved.after.recipe)) {
            "Posiłek lub jego przepis zmienił się ponownie. Nie można bezpiecznie cofnąć tej zmiany."
        }
        if (saved.before.recipe != saved.after.recipe) {
            val recipe = saved.before.recipe ?: error("Brak przepisu.")
            require(current.recipe?.description == saved.after.recipe?.description && current.recipe?.imageUrl == saved.after.recipe?.imageUrl) {
                "Przepis zmienił się ponownie. Nie można bezpiecznie cofnąć tej zmiany."
            }
            dao.updateRecipe(recipe.copy(isFavorite = current.recipe?.isFavorite ?: recipe.isFavorite))
        }
        if (saved.before.baseIngredients != saved.after.baseIngredients) {
            dao.deleteIngredientsForRecipe(saved.recipeId)
            saved.before.baseIngredients.forEach { dao.insertIngredient(it) }
        }
        saved.before.meal?.let { dao.insertMealPlan(it) }
        dao.deleteIngredientsForRecipe(-saved.id)
        saved.before.ingredients.forEach { dao.insertIngredient(it) }
    }
    private fun comparable(recipe: RecipeEntity?) = recipe?.copy(imageUrl = "", description = "", isFavorite = false)
}
