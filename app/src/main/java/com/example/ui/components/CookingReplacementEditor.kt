package com.example.ui.components

import androidx.compose.runtime.*
import com.example.viewmodel.CookingIngredient
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.SubstituteCandidate

/** Reuse the same scanner, product catalogue and explicit portion review as the planner. */
@Composable
fun CookingReplacementEditor(
    viewModel: DietaViewModel,
    recipeTitle: String,
    ingredient: CookingIngredient,
    onDismiss: () -> Unit,
    onApplied: (SubstituteCandidate, Float, String) -> Unit,
    persistInMeal: ((SubstituteCandidate, Float, String, (Boolean, String?) -> Unit) -> Unit)? = null,
) {
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    IngredientReplacementDialog(
        originalIngredientLine = ingredient.lineForReplacement(),
        recipeTitle = recipeTitle,
        isForPlannedMeal = persistInMeal != null,
        viewModel = viewModel,
        onDismiss = { if (!saving) onDismiss() },
        cookingBarcodeMode = true,
        hasOriginalRecipe = false,
        saving = saving,
        saveError = error,
        onConfirmReplacement = { product, amount, unit, _ ->
            if (!saving) {
                if (persistInMeal == null) onApplied(product, amount, unit)
                else {
                    saving = true
                    error = null
                    persistInMeal(product, amount, unit) { saved, message ->
                        saving = false
                        if (saved) onApplied(product, amount, unit)
                        else error = message ?: "Nie udało się zapisać zamiany. Spróbuj ponownie."
                    }
                }
            }
        },
    )
}
