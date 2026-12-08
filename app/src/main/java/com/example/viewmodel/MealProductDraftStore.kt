package com.example.viewmodel

import android.content.Context
import android.content.SharedPreferences
import com.example.data.MealPlanEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONObject

/** A product draft targets either a calendar slot or the identity of an existing meal. */
data class MealDraftDestination(
    val day: String,
    val category: String,
    val title: String,
    val mealId: Long? = null,
    val recipeId: Long? = null,
) {
    internal val key: String get() = if (mealId == null) "slot:$day:$category" else "meal:$mealId"

    internal fun findMeal(meals: List<MealPlanEntity>): MealPlanEntity? = meals.firstOrNull {
        mealId != null && it.id == mealId && it.dayOfWeek == day && it.recipeId == recipeId &&
            it.mealType == category && it.recipeTitle == title
    }

    companion object {
        fun slot(day: String, category: String) = MealDraftDestination(day, category, category)
        fun meal(meal: MealPlanEntity) = MealDraftDestination(
            meal.dayOfWeek, meal.mealType, meal.recipeTitle, meal.id, meal.recipeId
        )
    }
}

data class MealProductEditorState(
    val mode: SubstituteOptionMode = SubstituteOptionMode.OPEN_FOOD_FACTS,
    val showMoreSources: Boolean = false,
    val query: String = "",
    val localQuery: String = "",
    val barcode: String = "",
    val quantity: String = "100",
    val unit: String = "g",
    val candidate: SubstituteCandidate? = null,
) {
    internal val hasContent: Boolean get() = candidate != null || query.isNotBlank() ||
        localQuery.isNotBlank() || barcode.isNotBlank()
}

internal data class MealProductDraft(
    val destination: MealDraftDestination,
    val editor: MealProductEditorState,
    val updatedAt: Long,
)

/** Local-only scratch data. It is intentionally not restored onto a different meal database. */
internal class MealProductDraftStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("FITMangoMealProductDrafts", Context.MODE_PRIVATE)

    fun read(destination: MealDraftDestination): MealProductEditorState? = readEntry(prefs.all[destination.key])
        ?.takeIf { it.destination == destination }?.editor

    fun readAll(): List<MealProductDraft> = prefs.all.values.mapNotNull(::readEntry).sortedByDescending { it.updatedAt }

    val drafts = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.map { readAll() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun update(destination: MealDraftDestination, editor: MealProductEditorState) {
        val previous = readEntry(prefs.all[destination.key])
        if (!editor.hasContent) {
            if (previous?.destination == destination) remove(destination)
        } else if (previous == null || previous.destination != destination || previous.editor != editor) {
            // apply() updates the process immediately; the small preference write runs off the UI thread.
            val draft = MealProductDraft(destination, editor, System.currentTimeMillis())
            prefs.edit().putString(destination.key, encode(draft)).apply()
        }
    }

    fun remove(destination: MealDraftDestination) {
        if (readEntry(prefs.all[destination.key])?.destination == destination) prefs.edit().remove(destination.key).apply()
    }

    private fun readEntry(value: Any?): MealProductDraft? = (value as? String)?.let { raw ->
        runCatching {
            val j = JSONObject(raw)
            val destination = MealDraftDestination(
                j.getString("day"), j.getString("category"), j.getString("title"),
                if (j.has("mealId")) j.getLong("mealId") else null,
                if (j.has("recipeId")) j.getLong("recipeId") else null,
            )
            val saved = MealProductEditorState(
                mode = mode(j.optString("mode")),
                showMoreSources = j.optBoolean("more"),
                query = j.optString("query"),
                localQuery = j.optString("localQuery"),
                barcode = j.optString("barcode"),
                quantity = j.getString("quantity"),
                unit = j.getString("unit"),
                candidate = j.optJSONObject("candidate")?.let(::decodeCandidate),
            )
            MealProductDraft(destination, saved, j.getLong("updatedAt")).takeIf { saved.hasContent }
        }.getOrNull()
    }

    private fun encode(draft: MealProductDraft): String = JSONObject().apply {
        val target = draft.destination
        val editor = draft.editor
        put("day", target.day)
        put("category", target.category)
        put("title", target.title)
        put("mealId", target.mealId)
        put("recipeId", target.recipeId)
        put("mode", editor.mode.name)
        put("more", editor.showMoreSources)
        put("query", editor.query.take(256))
        put("localQuery", editor.localQuery.take(256))
        put("barcode", editor.barcode.take(64))
        put("quantity", editor.quantity.take(40))
        put("unit", editor.unit)
        put("candidate", editor.candidate?.let(::encodeCandidate))
        put("updatedAt", draft.updatedAt)
    }.toString()

    private fun mode(raw: String) = SubstituteOptionMode.entries.firstOrNull { it.name == raw }
        ?: SubstituteOptionMode.OPEN_FOOD_FACTS

    private fun encodeCandidate(candidate: SubstituteCandidate): JSONObject = JSONObject().apply {
        put("name", candidate.name)
        put("brand", candidate.brand)
        put("barcode", candidate.barcode)
        put("photo", candidate.imageUrl)
        put("kcal", candidate.caloriesPer100g?.takeIf { it.isFinite() }?.toDouble())
        put("protein", candidate.proteinPer100g?.takeIf { it.isFinite() }?.toDouble())
        put("carbs", candidate.carbsPer100g?.takeIf { it.isFinite() }?.toDouble())
        put("fat", candidate.fatPer100g?.takeIf { it.isFinite() }?.toDouble())
        put("quantity", candidate.defaultQuantity.takeIf { it.isFinite() }?.toDouble())
        put("unit", candidate.defaultUnit)
        put("reason", candidate.aiReason)
        put("source", candidate.source.name)
    }

    private fun decodeCandidate(j: JSONObject): SubstituteCandidate {
        fun number(key: String) = j.optDouble(key).toFloat().takeIf { it.isFinite() }
        return SubstituteCandidate(
            name = j.getString("name"),
            brand = j.optString("brand"),
            barcode = j.optString("barcode"),
            imageUrl = j.optString("photo"),
            caloriesPer100g = number("kcal"),
            proteinPer100g = number("protein"),
            carbsPer100g = number("carbs"),
            fatPer100g = number("fat"),
            defaultQuantity = number("quantity") ?: 100f,
            defaultUnit = j.optString("unit", "g"),
            aiReason = j.optString("reason"),
            source = mode(j.optString("source")),
        )
    }
}
