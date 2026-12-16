package com.example.viewmodel

import com.example.data.RecipeEntity
import java.net.URI
import java.util.Locale

/** Cookidoo saves the ingredient list for the whole batch, but nutrition per portion. */
internal object RecipePortionSupport {
    private val yieldLine = Regex(
        """^Porcje:\s*([0-9]+(?:[.,][0-9]+)?)\s*(?:porcja|porcje|porcji|serving|servings|portion|portions|szt\.?|sztuka|sztuki|sztuk|piece|pieces|naleśnik|naleśniki|naleśników|pancake|pancakes)?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    fun isCookidoo(source: String): Boolean {
        val value = source.trim()
        if (value.equals("Cookidoo", ignoreCase = true)) return true
        val host = runCatching { URI(value).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        return host.startsWith("cookidoo.") || host.contains(".cookidoo.")
    }

    fun cookidooYield(recipe: RecipeEntity?): Float? {
        if (recipe == null || !isCookidoo(recipe.source)) return null
        return recipe.description.lineSequence().mapNotNull { line ->
            yieldLine.matchEntire(line.replace('\u00a0', ' ').replace('\u202f', ' ')
                .substringBefore(" (Źródło:").trim())?.groupValues?.get(1)
                ?.replace(',', '.')?.toFloatOrNull()
                ?.takeIf { it.isFinite() && it in 1f..1000f }
        }.firstOrNull()
    }

    fun batchSize(recipe: RecipeEntity?): Float = cookidooYield(recipe) ?: 1f
}
