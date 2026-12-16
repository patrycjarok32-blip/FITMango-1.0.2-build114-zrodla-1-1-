package com.example.viewmodel

import android.content.Context
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.security.MessageDigest
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * UI-only, unvalidated heuristic. The energy and protein signals saturate; the result
 * is an overlapping, half-hour-bucketed range, not a minute-by-minute prediction.
 * Only values for the current portion are used, not meal type or time of day.
 */
internal data class MealSatietyEstimate(
    val minimumMinutes: Int,
    val maximumMinutes: Int,
    val calories: Int,
    val proteinGrams: Int,
) {
    val range: String
        get() = if (minimumMinutes % 60 == 0 && maximumMinutes % 60 == 0) {
            "${minimumMinutes / 60}–${maximumMinutes / 60} godz."
        } else "${formatSatietyDuration(minimumMinutes)} – ${formatSatietyDuration(maximumMinutes)}"
}

internal fun formatSatietyDuration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} godz."
    else -> "${minutes / 60} godz. ${minutes % 60} min"
}

private val mealSatietyRanges = listOf(
    30 to 90, 30 to 120, 60 to 150, 90 to 180, 120 to 210, 150 to 240, 180 to 240,
)

internal val MAX_MEAL_SATIETY_MINUTES = mealSatietyRanges.maxOf { it.second }

internal fun estimateMealSatiety(nutrition: ScaledMealNutrition): MealSatietyEstimate? {
    val calories = nutrition.calories ?: return null
    val protein = nutrition.protein ?: return null
    if (nutrition.isPartial || calories <= 0 || protein < 0 || protein.toLong() * 4L > calories.toLong() + 4L)
        return null

    val energySignal = (calories / 650.0).coerceAtMost(1.0)
    val proteinSignal = (protein / 35.0).coerceAtMost(1.0)
    val index = ((energySignal * 0.72 + proteinSignal * 0.28) * mealSatietyRanges.lastIndex).roundToInt()
    val (minimum, maximum) = mealSatietyRanges[index]
    return MealSatietyEstimate(minimum, maximum, calories, protein)
}


/**
 * Selected reference food groups from the international GI tables (Atkinson et al.,
 * AJCN 2021, doi:10.1093/ajcn/nqab233). These are not measurements of the logged meal.
 * Never convert these references to minutes or treat a carb-weighted estimate as a measured mixed-meal GI.
 */
internal object MealGlycemicContext {
    private data class Reference(val label: String, val gi: Int?, val availableCarbsPer100g: Double, val gramsPerMl: Double? = null)
    private data class Entry(val reference: Reference, val aliases: List<String>)
    private fun food(label: String, gi: Int?, carbs: Double, vararg aliases: String) =
        Entry(Reference(label, gi, carbs), aliases.toList())

    // GI: Atkinson et al., Diabetes Care 2008, table 1 (glucose = 100).
    // Approximate available carbs: USDA FoodData Central SR Legacy (total minus fiber).
    // Aliases are exact on purpose: unknown preparation or bread type can change GI.
    private val entries = listOf(
        food("Gotowana soczewica: zwykle niższy IG", 32, 12.2, "gotowana soczewica", "soczewica gotowana", "cooked lentils", "boiled lentils"),
        food("Płatki kukurydziane: często wyższy IG", 81, 80.8, "platki kukurydziane", "cornflakes", "corn flakes"),
        food("Biały chleb pszenny: często wyższy IG", 75, 46.7, "bialy chleb pszenny", "chleb pszenny bialy", "biale pieczywo pszenne", "white wheat bread"),
        food("Gotowany biały ryż: często wyższy IG", 73, 27.8, "gotowany bialy ryz", "bialy ryz gotowany", "cooked white rice", "boiled white rice"),
        food("Gotowane ziemniaki: często wyższy IG", 78, 18.3, "ziemniaki gotowane", "gotowane ziemniaki", "boiled potatoes"),
        food("Surowe jabłko: zwykle niższy IG", 36, 11.4, "jablko", "jablka", "surowe jablko", "raw apple"),
        food("Surowy banan: zwykle niższy IG", 51, 20.2, "banan", "banany", "surowy banan", "raw banana"),
        food("Surowa pomarańcza: zwykle niższy IG", 43, 9.4, "pomarancza", "pomarancze", "raw orange"),
        food("Gotowana marchew: zwykle niższy IG", 39, 5.2, "marchew gotowana", "gotowana marchew", "boiled carrots"),
        // Ordinary oats are a proxy based on cooked rolled-oat porridge (GI 55).
        // Use the dry oats' available carbohydrates (USDA FDC 173904) for ingredient weights.
        food("Płatki owsiane: orientacyjnie jak owsianka z płatków", 55, 57.6,
            "platki owsiane", "platkow owsianych", "platki owsiane zwykle", "platki owsiane gorskie",
            "platkow owsianych gorskich", "rolled oats", "old fashioned rolled oats", "oat flakes"),
        food("Błyskawiczne płatki owsiane: orientacyjnie jak owsianka błyskawiczna", 79, 57.6,
            "platki owsiane blyskawiczne", "platkow owsianych blyskawicznych", "instant oats", "instant oatmeal"),
        // Skim-milk GI is a reference proxy for plain lower-fat cow's milk.
        // Do not match unresolved alternatives, e.g. "mleko 1.5% lub napój roślinny".
        Entry(Reference("Mleko krowie o obniżonej zawartości tłuszczu: zwykle niższy IG", 37, 5.0, 1.03),
            listOf("mleko 1.5%", "mleko 1,5%", "mleko 1.5 %", "mleko 1,5 %", "mleka 1.5%", "mleka 1,5%",
                "mleko odtluszczone", "mleka odtluszczonego", "skimmed milk", "skim milk", "semi-skimmed milk")),
        food("Miód: referencyjny IG", 61, 82.2, "miod", "miodu", "honey"),
        food("Pomidor", null, 2.7, "pomidor", "pomidory", "pomidor surowy", "raw tomato"),
        food("Feta", null, 4.1, "feta", "ser feta", "feta cheese"),
        food("Jajko", null, 1.0, "jajko", "jajka", "jajo", "whole egg"),
        food("Oliwa", null, 0.0, "oliwa", "oliwa z oliwek", "olive oil"),
        food("Woda", null, 0.0, "woda", "water"),
    )
    private val catalog = entries.flatMap { entry -> entry.aliases.map { it to entry.reference } }.toMap()

    internal data class Result(
        val index: Int?,
        val coveragePercent: Int?,
        val wholeDish: Boolean,
        val missing: List<String>,
        val hints: List<String>,
        val noCarbs: Boolean,
    )

    fun referenceLabels(names: Iterable<String>): List<String> =
        names.mapNotNull { catalog[RecipeCategories.normalized(it)]?.takeIf { ref -> ref.gi != null }?.label }.distinct()

    // Every import is a saved RecipeEntity. Source labels are not part of the calculation.
    fun estimateSavedRecipe(recipe: RecipeEntity, rows: List<RecipeIngredientEntity>): Result {
        val portion = MealPlanEntity(dayOfWeek = "", mealType = "", recipeId = recipe.id,
            recipeTitle = recipe.title, calories = recipe.calories)
        val ingredients = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, portion, rows)
        return estimateForMeal(ingredients, recipe.carbs.takeIf { it >= 0 }, recipe, portion, rows)
    }

    fun estimateForMeal(
        ingredients: List<ResolvedMealIngredientItem>,
        mealCarbs: Int?,
        recipe: RecipeEntity?,
        meal: MealPlanEntity,
        rows: List<RecipeIngredientEntity>,
    ): Result = estimate(withSavedQuantities(ingredients, recipe, meal, rows), mealCarbs)

    // Some imports keep an ingredient name in the text and its quantity in the
    // matching structured row. Use it only for this estimate, never for saved meals/macros.
    internal fun withSavedQuantities(
        ingredients: List<ResolvedMealIngredientItem>,
        recipe: RecipeEntity?,
        meal: MealPlanEntity,
        rows: List<RecipeIngredientEntity>,
    ): List<ResolvedMealIngredientItem> {
        if (recipe == null || recipe.id <= 0L || recipe.id != meal.recipeId ||
            ingredients.none { it.quantityForMeal == null && it.substitution == null }) return ingredients
        val rowsByName = rows.filter { it.recipeId == recipe.id }
            .groupBy { RecipeCategories.normalized(it.foodName) }
        val nameCounts = ingredients.groupingBy { RecipeCategories.normalized(it.ingredientName) }.eachCount()
        val scale = MealPlannerSupport.safeServings(meal.servings) / RecipePortionSupport.batchSize(recipe)
        return ingredients.map { item ->
            if (item.quantityForMeal != null || item.substitution != null) return@map item
            val name = RecipeCategories.normalized(item.ingredientName)
            if (name.isBlank() || nameCounts[name] != 1) return@map item
            val row = rowsByName[name]?.singleOrNull() ?: return@map item
            val portion = (row.quantity * scale).takeIf { it.isFinite() && it > 0f } ?: return@map item
            if (row.unit.isBlank()) return@map item
            item.copy(quantityForMeal = portion, unit = row.unit)
        }
    }

    fun estimate(ingredients: List<ResolvedMealIngredientItem>, mealCarbs: Int?): Result {
        val missing = linkedSetOf<String>()
        val hints = linkedSetOf<String>()
        var quantifiedCarbs = 0.0
        var withGi = 0.0
        var weightedGi = 0.0
        var allQuantified = ingredients.isNotEmpty()
        for (ingredient in ingredients) {
            val name = ingredient.ingredientName
            if (IngredientSubstitutionSupport.isIgnoredSeasoning(name)) continue
            val reference = catalog[RecipeCategories.normalized(name)]
            if (reference?.gi != null) hints += reference.label

            // A stored substitution may use total rather than net carbs; use it only
            // in the denominator for unclassified foods, never to assign them GI.
            val per100 = reference?.availableCarbsPer100g ?: ingredient.substitution?.carbsPer100g
                ?.takeIf { it.isFinite() && it in 0f..100f }?.toDouble()
            if (per100 == 0.0) continue
            val amount = ingredient.quantityForMeal?.takeIf { it.isFinite() && it > 0f }?.toDouble()
            val grams = when (RecipeCategories.normalized(ingredient.unit)) {
                "g", "gram", "grams", "gramy", "gramow" -> amount
                "kg" -> amount?.times(1000.0)
                "mg" -> amount?.div(1000.0)
                "ml", "mililitr", "mililitry", "mililitrow" -> reference?.gramsPerMl?.let { density -> amount?.times(density) }
                "l", "litr", "litry", "litrow" -> reference?.gramsPerMl?.let { density -> amount?.times(1000.0 * density) }
                else -> null
            }
            if (per100 == null || grams == null) {
                allQuantified = false
                missing += name
                continue
            }
            val carbs = grams * per100 / 100.0
            quantifiedCarbs += carbs
            val gi = reference?.gi
            if (gi == null) missing += name else {
                withGi += carbs
                weightedGi += gi * carbs
            }
        }
        val knownMealCarbs = mealCarbs?.takeIf { it > 0 }?.toDouble()
        val denominator = if (allQuantified || knownMealCarbs != null) {
            maxOf(quantifiedCarbs, knownMealCarbs ?: 0.0)
        } else null
        val fraction = denominator?.takeIf { it > 0.0 }?.let { (withGi / it).coerceIn(0.0, 1.0) }
        val result = if (withGi > 0.0) ((weightedGi / withGi) / 5.0).roundToInt() * 5 else null
        val reliableCoverage = allQuantified && fraction != null && fraction >= 0.9
        return Result(result, fraction?.let { (it * 100).toInt() }, reliableCoverage,
            missing.toList(), hints.toList(), ingredientHasNoCarbs(allQuantified, denominator))
    }

    private fun ingredientHasNoCarbs(allQuantified: Boolean, denominator: Double?) =
        allQuantified && denominator == 0.0
}

internal enum class SatietyBand(val label: String) {
    UNDER_ONE("Mniej niż godzinę"),
    ONE_TO_TWO("1–2 godz."),
    TWO_TO_THREE("2–3 godz."),
    THREE_TO_FOUR("3–4 godz."),
    FOUR_PLUS("4 godz. lub dłużej");

    companion object {
        fun fromMinutes(minutes: Int): SatietyBand = when {
            minutes < 60 -> UNDER_ONE
            minutes < 120 -> ONE_TO_TWO
            minutes < 180 -> TWO_TO_THREE
            minutes < 240 -> THREE_TO_FOUR
            else -> FOUR_PLUS
        }
    }
}

internal data class MealSatietyNote(
    val occurrence: String,
    val comparable: String?,
    val band: SatietyBand,
    val exactMinutes: Int? = null,
) {
    val durationLabel: String get() = exactMinutes?.let(::formatSatietyDuration) ?: band.label
}

internal data class SatietySummary(
    val count: Int, val typical: SatietyBand?, val last: SatietyBand? = null,
    val lastExactMinutes: Int? = null,
    val observedRange: IntRange? = null,
    val exactCount: Int = 0,
)

internal object MealSatietySupport {
    fun durationMinutes(hours: String, minutes: String): Int? {
        if (hours.isBlank() && minutes.isBlank()) return null
        val h = hours.ifBlank { "0" }.toIntOrNull()?.takeIf { it in 0..24 } ?: return null
        val m = minutes.ifBlank { "0" }.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return (60 * h + m).takeIf { it in 1..1440 }
    }

    /** Tie a note to the logged portion, not the displayed day or the recipe name alone. */
    fun occurrence(meal: MealPlanEntity): String? {
        val day = meal.completedDate ?: return null
        if (!meal.isCompleted || meal.id <= 0 || runCatching { LocalDate.parse(day) }.isFailure) return null
        return fingerprint(listOf(meal.id, day, meal.recipeId, meal.recipeTitle, meal.servings, meal.calories))
    }

    /** Compare only the same recipe and portion without meal-specific overrides. */
    fun comparable(meal: MealPlanEntity, recipe: RecipeEntity?, rows: List<RecipeIngredientEntity>): String? {
        if (recipe == null || meal.recipeId <= 0L || recipe.id != meal.recipeId ||
            !meal.servings.isFinite() || meal.servings <= 0f ||
            rows.any { meal.id > 0 && it.recipeId == -meal.id }) return null
        val ingredients = rows.filter { it.recipeId == recipe.id }
            .map { it.copy(id = 0).toString() }.sorted()
        if (ingredients.isEmpty() && recipe.ingredients.isBlank()) return null
        return fingerprint(listOf(recipe.id, recipe.ingredients, meal.servings, meal.calories) + ingredients)
    }

    /** Only already-observed, comparable meals may inform the estimate for this meal. */
    fun priorSummary(
        meal: MealPlanEntity,
        recipe: RecipeEntity?,
        rows: List<RecipeIngredientEntity>,
        meals: List<MealPlanEntity>,
        notes: List<MealSatietyNote>,
    ): SatietySummary {
        if (notes.isEmpty()) return SatietySummary(0, null)
        val comparable = comparable(meal, recipe, rows) ?: return SatietySummary(0, null)
        val date = runCatching { LocalDate.parse(meal.completedDate ?: meal.dayOfWeek) }.getOrNull()
            ?: return SatietySummary(0, null)
        val active = meals.asSequence().filter { other ->
            if (!other.isCompleted || other.id == meal.id || other.recipeId != meal.recipeId) false
            else {
                val otherDay = runCatching { LocalDate.parse(other.completedDate ?: other.dayOfWeek) }.getOrNull()
                val earlierSameDay = if (otherDay == date) {
                    val cutoff = meal.completedAtMillis
                    val previousEnd = other.completedAtMillis
                    cutoff != null && previousEnd != null && previousEnd < cutoff
                } else false
                (earlierSameDay || (otherDay != null && otherDay.isBefore(date)))
            }
        }.mapNotNull(::occurrence).toSet()
        return summarize(notes, comparable, active)
    }

    fun summarize(notes: List<MealSatietyNote>, comparable: String?, active: Set<String>): SatietySummary {
        if (comparable == null) return SatietySummary(0, null)
        val recent = notes.filter { it.comparable == comparable && it.occurrence in active }
            .distinctBy { it.occurrence }.take(8)
        val values = recent.map { it.band }.sortedBy { it.ordinal }
        // A typical band needs repeated observations; widely separated values are shown as varying.
        val typical = values.takeIf { it.size >= 3 && it.last().ordinal - it.first().ordinal <= 1 }
            ?.let {
                val lower = it[(it.size - 1) / 2]
                lower.takeIf { band -> band == it[it.size / 2] }
            }
        // Old self-reported ranges stay ranges: never use their midpoints as minute observations.
        val exact = recent.mapNotNull { it.exactMinutes }
        val observed = if (exact.size >= 3) exact.min()..exact.max() else null
        val last = recent.firstOrNull()
        return SatietySummary(values.size, typical, last?.band, last?.exactMinutes, observed, exact.size)
    }

    private fun fingerprint(parts: List<Any>): String {
        val input = parts.joinToString(separator = "") { part ->
            val value = part.toString()
            "${value.length}:$value"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}

/** A small, private on-device journal. No network or nutrition/plan writes. */
internal class MealSatietyJournal(context: Context) {
    private val app = context.applicationContext

    suspend fun read(): List<MealSatietyNote> = withContext(Dispatchers.IO) { mutex.withLock { readLocked() } }

    suspend fun record(
        occurrence: String, comparable: String?, band: SatietyBand?, exactMinutes: Int? = null,
    ): List<MealSatietyNote> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val old = readLocked().filterNot { it.occurrence == occurrence }
                require(exactMinutes == null || exactMinutes in 1..1440)
                val savedBand = exactMinutes?.let { SatietyBand.fromMinutes(it) } ?: band
                val rows = if (savedBand == null) old
                    else (listOf(MealSatietyNote(occurrence, comparable, savedBand, exactMinutes)) + old).take(300)
                val body = JSONArray().apply {
                    rows.forEach { row -> put(JSONObject().put("entry", row.occurrence)
                        .put("meal", row.comparable ?: JSONObject.NULL).put("band", row.band.name)
                        .put("minutes", row.exactMinutes ?: JSONObject.NULL)) }
                }
                check(app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, body.toString()).commit())
                rows
            }
        }

    private fun readLocked(): List<MealSatietyNote> {
        val saved = app.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        val body = JSONArray(saved)
        return (0 until body.length()).map { index ->
            val row = body.getJSONObject(index)
            MealSatietyNote(row.getString("entry"), if (row.isNull("meal")) null else row.getString("meal"),
                SatietyBand.valueOf(row.getString("band")),
                row.optInt("minutes", -1).takeIf { it in 1..1440 })
        }
    }

    companion object {
        private val mutex = Mutex()
        private const val FILE = "FITMangoMealSatiety"
        private const val KEY = "journal_v1"
    }
}
