package com.example.viewmodel

import com.example.data.RecipeEntity
import kotlin.random.Random

/** Only recipes from the local library, with a time filter that never guesses. */
internal object MangoLunchRoulette {
    const val FAST_MINUTES = 20

    fun isLunch(recipe: RecipeEntity): Boolean = RecipeCategories.matches(recipe.category, "Obiad")

    fun knownMinutes(value: Int?): Int? = value?.takeIf { it > 0 }

    fun eligible(
        recipes: List<RecipeEntity>,
        includeAllCategories: Boolean,
        fastOnly: Boolean,
        minutes: (RecipeEntity) -> Int?,
    ): List<RecipeEntity> = recipes.distinctBy { it.id }.filter { recipe ->
        (includeAllCategories || isLunch(recipe)) &&
            (!fastOnly || knownMinutes(minutes(recipe))?.let { it <= FAST_MINUTES } == true)
    }

    fun draw(candidates: List<RecipeEntity>, previousId: Long?, random: Random = Random.Default): RecipeEntity? {
        val next = if (candidates.size > 1) candidates.filter { it.id != previousId } else candidates
        return next.randomOrNull(random)
    }
}
