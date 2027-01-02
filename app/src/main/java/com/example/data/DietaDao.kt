package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt
import com.example.viewmodel.RecipeDuplicateSupport
import com.example.viewmodel.RecipeMergeResult

@Dao
interface DietaDao {
    @Transaction
    suspend fun saveChatRecipeAndPlan(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>, existingId: Long?,
        date: String?, slot: String, portions: Float): Long {
        require(portions.isFinite() && portions in .25f..100f)
        date?.let { java.time.LocalDate.parse(it) }
        val id = existingId?.takeIf { recipeById(it) != null } ?: saveImportedRecipe(recipe, ingredients)
        if (date != null) insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = slot, recipeId = id,
            recipeTitle = recipe.title, servings = portions, calories = (recipe.calories * portions).roundToInt()))
        return id
    }
    @Query("SELECT * FROM meal_plans WHERE id = :id LIMIT 1")
    suspend fun mealById(id: Long): MealPlanEntity?

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun ingredientsByRecipeId(recipeId: Long): List<RecipeIngredientEntity>

    @Transaction
    suspend fun copyMeals(ids: List<Long>, day: String, type: String?): List<Long> {
        require(ids.isNotEmpty())
        return ids.distinct().map { id ->
            val original = mealById(id) ?: error("Posiłek został usunięty.")
            val copiedId = insertMealPlan(com.example.viewmodel.QuickUseSupport.freshCopy(original, day, type ?: original.mealType))
            ingredientsByRecipeId(-id).filterNot { it.foodName == com.example.viewmodel.PlateWeightSupport.RECORD }
                .forEach { insertIngredient(it.copy(id = 0, recipeId = -copiedId)) }
            copiedId
        }
    }
    @Transaction
    suspend fun insertSavedMeals(entries: List<com.example.viewmodel.SavedMealEntry>, day: String?): List<Long> {
        require(entries.isNotEmpty())
        return entries.map { entry ->
        val meal = entry.meal
        require(recipeById(meal.recipeId) != null) { "Przepis z zestawu został usunięty." }
        val id = insertMealPlan(com.example.viewmodel.QuickUseSupport.freshCopy(meal, day ?: meal.dayOfWeek, meal.mealType))
        entry.overrides.filterNot { it.foodName == com.example.viewmodel.PlateWeightSupport.RECORD }
            .forEach { insertIngredient(it.copy(id = 0, recipeId = -id)) }
        id
        }
    }

    @Query("UPDATE recipes SET isFavorite = 1 WHERE id = :id")
    suspend fun markRecipeFavorite(id: Long)

    @Query("UPDATE recipes SET isFavorite = CASE WHEN isFavorite = 1 THEN 0 ELSE 1 END WHERE id = :id")
    suspend fun toggleRecipeFavorite(id: Long)

    @Query("SELECT * FROM beverage_logs ORDER BY timestamp DESC, id DESC")
    fun getBeverageLogs(): Flow<List<BeverageLogEntity>>

    @Insert
    suspend fun insertBeverageLog(log: BeverageLogEntity): Long

    @Query("DELETE FROM beverage_logs WHERE id = :id")
    suspend fun deleteBeverageLog(id: Long)

    @Query("SELECT * FROM creatine_logs ORDER BY date DESC")
    fun getCreatineLogs(): Flow<List<CreatineLogEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCreatineLog(log: CreatineLogEntity): Long

    @Query("DELETE FROM creatine_logs WHERE date = :date")
    suspend fun deleteCreatineLog(date: String)

    @Query("UPDATE recipes SET imageUrl = :imageUrl, description = :description WHERE id = :id")
    suspend fun updateRecipePhoto(id: Long, imageUrl: String, description: String)

    // Compare-and-set prevents a background download from overwriting a user's edit.
    @Query("UPDATE recipes SET imageUrl = :image, description = :description WHERE id = :id AND imageUrl = :oldImage AND title = :title AND ingredients = :ingredients AND description = :oldDescription")
    suspend fun saveAutomaticPhoto(id: Long, oldImage: String, title: String, ingredients: String, oldDescription: String, image: String, description: String): Int

    @Query("SELECT id FROM recipes WHERE title = :title AND ingredients = :ingredients AND instructions = :instructions LIMIT 1")
    suspend fun findImportedRecipe(title: String, ingredients: String, instructions: String): Long?

    @Query("SELECT * FROM recipes WHERE TRIM(title) = TRIM(:title) COLLATE NOCASE ORDER BY id")
    suspend fun importedCandidates(title: String): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    suspend fun recipeById(id: Long): RecipeEntity?

    @Query("SELECT * FROM recipes WHERE title = :title COLLATE NOCASE ORDER BY id LIMIT 1")
    suspend fun legacyRecipeByTitle(title: String): RecipeEntity?

    // SQLite NOCASE does not fold accented Polish letters. Keep the old fallback for legacy rows.
    suspend fun recipeForMeal(meal: MealPlanEntity): RecipeEntity? =
        recipeById(meal.recipeId) ?: legacyRecipeByTitle(meal.recipeTitle)
            ?: getAllRecipes().first().firstOrNull { it.title.equals(meal.recipeTitle, ignoreCase = true) }

    // Public sources can omit preparation; an empty instruction field is valid stored data.
    @Transaction
    suspend fun saveImportedRecipe(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>): Long {
        require(recipe.title.isNotBlank() && recipe.ingredients.isNotBlank()) {
            "Przepis musi zawierać nazwę i składniki."
        }
        for (old in importedCandidates(recipe.title)) {
            if (!RecipeDuplicateSupport.isSameImportedRecipe(recipe, old, ingredients, ingredientsByRecipeId(old.id))) continue
            var updated = old
            if (recipe.calories > 0) {
                updated = old.copy(
                    calories = old.calories.takeIf { it > 0 } ?: recipe.calories,
                    protein = old.protein.takeIf { it > 0 } ?: recipe.protein,
                    carbs = old.carbs.takeIf { it > 0 } ?: recipe.carbs,
                    fat = old.fat.takeIf { it > 0 } ?: recipe.fat)
                if (updated != old) updated = updated.copy(description = old.description + "\nUzupełniono brakujące wartości odżywcze przy ponownym imporcie (wartości szacunkowe).")
            }
            // A legacy 100g record with the same label/photo may acquire verified
            // provenance. Never overwrite an existing conflicting barcode or fibre value.
            val markerLines = recipe.description.lineSequence().filter {
                it.startsWith("Kod produktu OFF: ") || it.startsWith("Błonnik z Open Food Facts (g/100 g): ") ||
                    it.startsWith("Błonnik OFF — produkt: ")
            }.toList()
            if (RecipeDuplicateSupport.code(recipe) != null && RecipeDuplicateSupport.code(old) == null &&
                markerLines.isNotEmpty()) {
                updated = updated.copy(description = updated.description.substringBefore("\n\nZdjęcie: ") +
                    "\n" + markerLines.joinToString("\n") + updated.description.substringAfter("\n\nZdjęcie: ", "")
                    .let { if (it.isBlank()) "" else "\n\nZdjęcie: $it" })
            }
            if (recipe.isFavorite && !updated.isFavorite) updated = updated.copy(isFavorite = true)
            if (updated.imageUrl.isBlank() && recipe.imageUrl.isNotBlank()) updated = updated.copy(imageUrl = recipe.imageUrl)
            if (updated != old) updateRecipe(updated)
            return old.id
        }
        val id = insertRecipe(recipe)
        ingredients.forEach { insertIngredient(it.copy(id = 0, recipeId = id)) }
        return id
    }

    /** A complete labelled product has one 100g/ml library card. The meal stores the amount as a serving fraction. */
    @Transaction
    suspend fun addCanonicalProductMeal(recipe: RecipeEntity, ingredient: RecipeIngredientEntity,
        quantity: Float, calories: Int, day: String, mealType: String): Long {
        require(quantity.isFinite() && quantity > 0f && quantity <= 10000f)
        require(RecipeDuplicateSupport.productBasis(recipe, listOf(ingredient))?.amount == 100f)
        val recipeId = saveImportedRecipe(recipe, listOf(ingredient))
        return insertMealPlan(MealPlanEntity(dayOfWeek = day, mealType = mealType, recipeId = recipeId,
            recipeTitle = recipe.title, servings = quantity / 100f, calories = calories))
    }

    @Transaction
    suspend fun addScannedProductMeal(recipe: RecipeEntity, ingredient: RecipeIngredientEntity, day: String, mealType: String): Long {
        val recipeId = saveImportedRecipe(recipe, listOf(ingredient))
        return insertMealPlan(MealPlanEntity(dayOfWeek = day, mealType = mealType, recipeId = recipeId,
            recipeTitle = recipe.title, servings = 1f, calories = recipe.calories))
    }

    @Transaction
    suspend fun replaceShoppingList(items: List<ShoppingItemEntity>) {
        clearShoppingList()
        items.forEach { insertShoppingItem(it) }
    }

    @Query("DELETE FROM shopping_items WHERE weekStart = :week AND isManual = 0")
    suspend fun clearGeneratedShoppingWeek(week: String)

    @Transaction
    suspend fun replaceShoppingWeek(week: String, items: List<ShoppingItemEntity>) {
        require(items.all { it.weekStart == week && !it.isManual })
        clearGeneratedShoppingWeek(week)
        items.forEach { insertShoppingItem(it) }
    }

    @Transaction
    suspend fun updateRecipeWithIngredients(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>) {
        require(recipe.title.isNotBlank() && recipe.ingredients.isNotBlank())
        updateRecipe(recipe)
        deleteIngredientsForRecipe(recipe.id)
        ingredients.forEach { insertIngredient(it.copy(id = 0, recipeId = recipe.id)) }
    }

    @Transaction
    suspend fun insertMealPlans(meals: List<MealPlanEntity>) {
        meals.forEach { insertMealPlan(it) }
    }
    @Query("SELECT * FROM meal_plans WHERE recipeId = :id")
    suspend fun plannedUses(id: Long): List<MealPlanEntity>

    @Transaction
    suspend fun deleteRecipeAndPlans(recipe: RecipeEntity) {
        for (meal in plannedUses(recipe.id)) {
            deleteIngredientsForRecipe(-meal.id)
            deleteMealPlan(meal)
        }
        deleteIngredientsForRecipe(recipe.id)
        deleteRecipe(recipe)
    }

    @Transaction
    suspend fun mergeDuplicateRecipe(duplicate: RecipeEntity, keeper: RecipeEntity) {
        val result = mergeReviewedRecipes(keeper.id, listOf(duplicate.id), emptySet())
        require(result.removed == 1) { "Nie można bezpiecznie połączyć tych przepisów." }
    }

    /** The preview and write use the same validation, including history and saved references. */
    @Transaction
    suspend fun mergeReviewedRecipes(keeperId: Long, duplicateIds: List<Long>, protectedIds: Set<Long>): RecipeMergeResult {
        val candidates = duplicateIds.distinct().filter { it != keeperId }
        val merged = reviewRecipeCopies(keeperId, candidates, protectedIds, true)
        return RecipeMergeResult(merged.size, candidates.size - merged.size)
    }

    @Transaction
    suspend fun previewReviewedGroups(groups: Map<Long, List<Long>>, protectedIds: Set<Long>): Map<Long, List<Long>> =
        groups.mapValues { (keeper, ids) -> reviewRecipeCopies(keeper, ids, protectedIds, false) }

    @Transaction
    suspend fun reviewRecipeCopies(keeperId: Long, duplicateIds: List<Long>, protectedIds: Set<Long>, apply: Boolean): List<Long> {
        var keeper = recipeById(keeperId) ?: return emptyList()
        val keeperRows = ingredientsByRecipeId(keeperId)
        val merged = mutableListOf<Long>()
        for (id in duplicateIds.distinct().filter { it != keeperId }) {
            val duplicate = recipeById(id)
            if (duplicate == null || id in protectedIds) { continue }
            val rows = ingredientsByRecipeId(id)
            val ratio = RecipeDuplicateSupport.ratio(duplicate, keeper, rows, keeperRows)
            if (ratio == null) { continue }
            val effectiveKeeper = RecipeDuplicateSupport.keeperWithProvenance(keeper, duplicate)
            if (effectiveKeeper == null) { continue }
            val uses = plannedUses(id)
            // Only block when the actual legacy fallback resolves to the copy being removed.
            // A title-only meal already resolving to the keeper is not a use of the copy.
            val titleOnlyUses = mealPlansDirect().filter { it.recipeTitle.equals(duplicate.title, true) &&
                (it.recipeId <= 0L || recipeById(it.recipeId) == null) &&
                recipeForMeal(it)?.id == id }
            // An ambiguous historical entry stays intact if it actually points to this copy.
            if (titleOnlyUses.isNotEmpty()) continue
            val converted = uses.map { meal ->
                RecipeDuplicateSupport.convertedMeal(meal, duplicate, effectiveKeeper, ratio, rows, keeperRows,
                    ingredientsByRecipeId(-meal.id))
            }
            if (converted.any { it == null }) { continue }
            if (apply) converted.filterNotNull().forEach { updateMealPlan(it) }
            // Keep chosen photo and combine favourited status; missing image can be salvaged.
            var updated = effectiveKeeper
            if (duplicate.isFavorite) updated = updated.copy(isFavorite = true)
            if (keeper.imageUrl.isBlank() && duplicate.imageUrl.isNotBlank()) {
                updated = updated.copy(imageUrl = duplicate.imageUrl,
                    description = updated.description.substringBefore("\n\nZdjęcie: ") +
                        duplicate.description.substringAfter("\n\nZdjęcie: ", "").let { if (it.isBlank()) "" else "\n\nZdjęcie: $it" })
            }
            if (updated != keeper) { if (apply) updateRecipe(updated); keeper = updated }
            if (apply) {
                deleteIngredientsForRecipe(id)
                deleteRecipe(duplicate)
            }
            merged.add(id)
        }
        return merged
    }

    @Transaction
    suspend fun mergeReviewedGroups(groups: Map<Long, List<Long>>, protectedIds: Set<Long>): RecipeMergeResult {
        var removed = 0
        var retained = 0
        groups.forEach { (keeper, ids) ->
            val result = mergeReviewedRecipes(keeper, ids, protectedIds)
            removed += result.removed
            retained += result.retained
        }
        return RecipeMergeResult(removed, retained)
    }

    // Recipes
    @Query("SELECT * FROM recipes")
    fun getAllRecipes(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes")
    suspend fun recipesForPlanner(): List<RecipeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipe(recipe: RecipeEntity): Long

    @Delete
    suspend fun deleteRecipe(recipe: RecipeEntity)

    @Update
    suspend fun updateRecipeRecord(recipe: RecipeEntity)

    // An editor may still hold a pre-review snapshot. Its update must not undo a newer visibility choice.
    @Transaction
    suspend fun updateRecipe(recipe: RecipeEntity) {
        val current = recipeById(recipe.id) ?: return
        updateRecipeRecord(recipe.copy(variantHidden = current.variantHidden))
    }

    @Query("UPDATE recipes SET variantHidden = :hidden WHERE id = :id")
    suspend fun setRecipeVariantHidden(id: Long, hidden: Boolean): Int

    /** Reversible library-only choice; no deletes, substitutions, or meal updates. */
    @Transaction
    suspend fun keepReviewedRecipeVersion(keeperId: Long, reviewedIds: List<Long>): Int {
        val keeper = recipeById(keeperId) ?: error("Wybrany przepis już nie istnieje.")
        require(!keeper.variantHidden && keeper.title.isNotBlank())
        val key = RecipeDuplicateSupport.norm(keeper.title)
        val current = recipesForPlanner().filter { !it.variantHidden && RecipeDuplicateSupport.norm(it.title) == key }
        val ids = reviewedIds.toSet()
        require(current.size > 1 && ids == current.map { it.id }.toSet() && keeperId in ids) {
            "Grupa uległa zmianie. Otwórz ponownie przegląd duplikatów."
        }
        return current.filterNot { it.id == keeperId }.sumOf { setRecipeVariantHidden(it.id, true) }
    }

    // Recipe Ingredients
    @Query("SELECT * FROM recipe_ingredients")
    fun getAllRecipeIngredients(): Flow<List<RecipeIngredientEntity>>

    @Query("SELECT * FROM recipe_ingredients")
    suspend fun ingredientsForPlanner(): List<RecipeIngredientEntity>

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId IN (:recipeIds)")
    suspend fun plannerIngredientsByIds(recipeIds: List<Long>): List<RecipeIngredientEntity>

    @Query("""
        SELECT * FROM meal_plans
        WHERE TRIM(dayOfWeek) BETWEEN :fromDay AND :throughDay
           OR TRIM(completedDate) BETWEEN :fromDay AND :throughDay
    """)
    suspend fun mealsForPlanner(fromDay: String, throughDay: String): List<MealPlanEntity>

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId")
    fun getIngredientsForRecipe(recipeId: Long): Flow<List<RecipeIngredientEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredient(ingredient: RecipeIngredientEntity): Long

    @Update
    suspend fun updateIngredient(ingredient: RecipeIngredientEntity)

    @Delete
    suspend fun deleteIngredient(ingredient: RecipeIngredientEntity)

    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun deleteIngredientsForRecipe(recipeId: Long)

    @Query("SELECT * FROM meal_plans WHERE id = :id LIMIT 1")
    suspend fun mealPlanById(id: Long): MealPlanEntity?

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun ingredientsForRecipeDirect(recipeId: Long): List<RecipeIngredientEntity>

    // Meal Plans
    @Query("SELECT * FROM meal_plans")
    fun getAllMealPlans(): Flow<List<MealPlanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMealPlanRecord(meal: MealPlanEntity): Long

    suspend fun insertMealPlan(meal: MealPlanEntity): Long =
        insertMealPlanRecord(com.example.viewmodel.LegacyPlanDates.newEntry(meal))

    @Transaction
    suspend fun insertFreshRecipeMeal(meal: MealPlanEntity): Long {
        require(meal.id == 0L && meal.recipeId > 0L)
        require(recipeById(meal.recipeId) != null) { "Przepis został usunięty." }
        val id = insertMealPlan(meal)
        // Do not inherit old meal-scoped overrides if a restored database reuses an ID.
        check(id > 0L)
        deleteIngredientsForRecipe(-id)
        return id
    }

    /** Add only to slots still empty at commit time. This path never updates saved meals. */
    @Transaction
    suspend fun insertTrainingWeekMeals(proposals: List<MealPlanEntity>): Int {
        require(proposals.isNotEmpty() && proposals.size <= 28)
        val today = java.time.LocalDate.now()
        val occupied = mealPlansDirect().mapNotNull { meal ->
            com.example.viewmodel.LegacyPlanDates.knownDate(meal)?.let {
                it to com.example.viewmodel.MealPlannerSupport.normalizeMealType(meal.mealType)
            }
        }.toMutableSet()
        var saved = 0
        proposals.forEach { proposal ->
            val date = java.time.LocalDate.parse(proposal.dayOfWeek)
            val key = date to proposal.mealType
            if (date >= today && key !in occupied) {
                val recipe = recipeById(proposal.recipeId)
                if (recipe != null && com.example.viewmodel.TrainingWeekMeals.matchesSlot(recipe, proposal.mealType)) {
                    insertFreshRecipeMeal(MealPlanEntity(dayOfWeek = date.toString(), mealType = proposal.mealType,
                        recipeId = recipe.id, recipeTitle = recipe.title, servings = 1f,
                        calories = recipe.calories.coerceAtLeast(0)))
                    occupied += key
                    saved++
                }
            }
        }
        return saved
    }

    @Query("SELECT * FROM meal_plans")
    suspend fun mealPlansDirect(): List<MealPlanEntity>

    @Transaction
    suspend fun repairKnownPlanDates() {
        mealPlansDirect().filter { com.example.viewmodel.MealPlannerSupport.parsePlanDate(it.dayOfWeek) == null &&
            com.example.viewmodel.LegacyPlanDates.knownDate(it) != null }.forEach { meal ->
            updateMealPlan(com.example.viewmodel.LegacyPlanDates.assign(meal, java.time.LocalDate.now()))
        }
    }

    @Transaction
    suspend fun assignLegacyPlanWeek(ids: List<Long>, week: String) {
        val reference = java.time.LocalDate.parse(week)
        ids.distinct().forEach { id ->
            val meal = mealById(id) ?: error("Posiłek został usunięty")
            if (com.example.viewmodel.LegacyPlanDates.needsWeek(meal))
                updateMealPlan(com.example.viewmodel.LegacyPlanDates.assign(meal, reference))
        }
    }

    @Update
    suspend fun updateMealPlan(meal: MealPlanEntity)

    @Delete
    suspend fun deleteMealPlan(meal: MealPlanEntity)

    @Query("DELETE FROM meal_plans")
    suspend fun clearMealPlans()

    // Shopping List
    @Query("SELECT * FROM shopping_items")
    fun getAllShoppingItems(): Flow<List<ShoppingItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShoppingItem(item: ShoppingItemEntity)

    @Update
    suspend fun updateShoppingItem(item: ShoppingItemEntity)

    @Delete
    suspend fun deleteShoppingItem(item: ShoppingItemEntity)

    @Query("DELETE FROM shopping_items")
    suspend fun clearShoppingList()

    // Weight Logs
    @Query("SELECT * FROM weight_logs ORDER BY id DESC")
    fun getAllWeightLogs(): Flow<List<WeightLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeightLog(log: WeightLogEntity)

    @Delete
    suspend fun deleteWeightLog(log: WeightLogEntity)

    // User Profile
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun getUserProfile(): Flow<UserProfileEntity?>

    @Query("SELECT targetCalories FROM user_profile WHERE id = 1")
    suspend fun calorieTargetForPlanner(): Int?

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun profileForPlanner(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveUserProfile(profile: UserProfileEntity)

    // Body Measurements
    @Query("SELECT * FROM body_measurements ORDER BY id DESC")
    fun getAllBodyMeasurements(): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurements ORDER BY id DESC")
    suspend fun getAllBodyMeasurementsDirect(): List<BodyMeasurementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBodyMeasurement(measurement: BodyMeasurementEntity)

    @Delete
    suspend fun deleteBodyMeasurement(measurement: BodyMeasurementEntity)

    // Body Photos
    @Query("SELECT * FROM body_photos ORDER BY id DESC")
    fun getAllBodyPhotos(): Flow<List<BodyPhotoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBodyPhoto(photo: BodyPhotoEntity)

    @Query("SELECT * FROM body_photos WHERE id = :id LIMIT 1")
    suspend fun bodyPhotoById(id: Long): BodyPhotoEntity?

    @Query("SELECT * FROM body_photos ORDER BY id DESC")
    suspend fun getBodyPhotosDirect(): List<BodyPhotoEntity>

    @Update
    suspend fun updateBodyPhoto(photo: BodyPhotoEntity): Int

    @Delete
    suspend fun deleteBodyPhoto(photo: BodyPhotoEntity)

    // Documents
    @Query("SELECT * FROM documents ORDER BY id DESC")
    fun getAllDocuments(): Flow<List<DocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity): Long

    @Delete
    suspend fun deleteDocument(document: DocumentEntity)

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    // Gemini Cache
    @Query("SELECT response FROM gemini_cache WHERE promptHash = :promptHash")
    suspend fun getCachedResponse(promptHash: Int): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCache(cache: GeminiCacheEntity)

    // Health Connect Sync
    @Query("SELECT * FROM health_connect_sync WHERE id = 1")
    fun getHealthConnectSync(): Flow<HealthConnectSyncEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveHealthConnectSync(sync: HealthConnectSyncEntity)

    @Query("SELECT * FROM body_measurements WHERE healthRecordId = :recordId LIMIT 1")
    suspend fun findMeasurementByHealthRecordId(recordId: String): BodyMeasurementEntity?

    @Query("SELECT * FROM body_measurements WHERE date = :date LIMIT 1")
    suspend fun findMeasurementByDate(date: String): BodyMeasurementEntity?
}
