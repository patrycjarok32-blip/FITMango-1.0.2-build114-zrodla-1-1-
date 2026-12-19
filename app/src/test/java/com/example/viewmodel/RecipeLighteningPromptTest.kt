package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeLighteningPromptTest {
    private val recipe = RecipeEntity(id = 1, title = "Naleśniki", description = "Porcje: 14 sztuk",
        ingredients = "Mąka pszenna — 350 g\nMleko — 840 g", instructions = "Usmaż na patelni.",
        calories = 186, protein = 7, carbs = 22, fat = 8, category = "Śniadanie", source = "Cookidoo")

    @Test fun savedDraftUsesBatchIngredientsAndPerPortionCalories() {
        val draft = RecipeLighteningPrompt.saved(recipe)
        assertTrue(draft.contains("Naleśniki"))
        assertTrue(draft.contains("14 porcji"))
        assertTrue(draft.contains("350 g"))
        assertTrue(draft.contains("na porcję: 186 kcal"))
    }

    @Test fun plannedDraftUsesScaledIngredientsAndPlannedCalories() {
        val meal = MealPlanEntity(id = 9, dayOfWeek = "2026-12-17", mealType = "Śniadanie",
            recipeId = recipe.id, recipeTitle = recipe.title, servings = 2f, calories = 372)
        val ingredients = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(
            recipe, meal, emptyList())
        val draft = RecipeLighteningPrompt.planned(recipe, meal.servings, ingredients, 372)
        assertTrue(draft.contains("2 porcje"))
        assertTrue(draft.contains("50 g"))
        assertTrue(draft.contains("372 kcal"))
        assertFalse(draft.contains("350 g"))
        assertFalse(RecipeLighteningPrompt.planned(recipe, meal.servings, ingredients, null).contains("kcal"))
    }
    @Test fun proteinDraftUsesPortionNutritionWithoutInventingMissingValues() {
        val meal = MealPlanEntity(id = 9, dayOfWeek = "2026-12-17", mealType = "Śniadanie",
            recipeId = recipe.id, recipeTitle = recipe.title, servings = 2f, calories = 372)
        val ingredients = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(
            recipe, meal, emptyList())
        val draft = RecipeLighteningPrompt.addProtein(recipe, meal.servings, ingredients, 372, 14)
        assertTrue(draft.contains("Zwiększ ilość białka"))
        assertTrue(draft.contains("2 porcje"))
        assertTrue(draft.contains("50 g"))
        assertTrue(draft.contains("372 kcal"))
        assertTrue(draft.contains("tej porcji: 14 g"))
        assertFalse(draft.contains("350 g"))
        val unknown = RecipeLighteningPrompt.addProtein(recipe, meal.servings, ingredients, null, null)
        assertFalse(unknown.contains("Zapisane białko"))
        assertFalse(unknown.contains("Zapisane kalorie"))
    }
}
