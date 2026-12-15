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
 * Never convert these bands to minutes or infer mixed-meal GI from ingredient names.
 */
internal object MealGlycemicContext {
    private data class Reference(val label: String, val aliases: Set<String>)
    private val references = listOf(
        Reference("Gotowana soczewica: zwykle niższy IG", setOf("gotowana soczewica", "soczewica gotowana", "cooked lentils", "boiled lentils")),
        Reference("Płatki kukurydziane: często wyższy IG", setOf("platki kukurydziane", "cornflakes", "corn flakes")),
        Reference("Biały chleb pszenny: często wyższy IG", setOf("bialy chleb pszenny", "chleb pszenny bialy",
            "biale pieczywo pszenne", "white wheat bread")),
        Reference("Gotowany biały ryż: często wyższy IG", setOf("gotowany bialy ryz", "bialy ryz gotowany", "cooked white rice", "boiled white rice")),
    )

    fun referenceLabels(names: Iterable<String>): List<String> {
        val normalized = names.mapTo(mutableSetOf(), RecipeCategories::normalized)
        return references.filter { reference -> reference.aliases.any { it in normalized } }.map { it.label }
    }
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
