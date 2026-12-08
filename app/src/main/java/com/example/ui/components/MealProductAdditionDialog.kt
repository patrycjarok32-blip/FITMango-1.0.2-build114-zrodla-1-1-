package com.example.ui.components

import androidx.compose.runtime.*
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.MealDraftDestination
import com.example.viewmodel.MealProductDraftStore
import com.example.viewmodel.SubstituteCandidate

/** Keep the picker open until the database confirms the save. */
@Composable
fun MealProductAdditionDialog(
    viewModel: DietaViewModel,
    mealTitle: String,
    onDismiss: () -> Unit,
    draftDestination: MealDraftDestination? = null,
    onSave: (SubstituteCandidate, Float, String, (String?) -> Unit) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val draftStore = remember(context, draftDestination) { draftDestination?.let { MealProductDraftStore(context) } }
    val restoredDraft = remember(draftStore, draftDestination) { draftDestination?.let { draftStore?.read(it) } }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    IngredientReplacementDialog(
        originalIngredientLine = "",
        recipeTitle = mealTitle,
        isForPlannedMeal = true,
        viewModel = viewModel,
        isAddition = true,
        additionActionLabel = "Dodaj do posiłku",
        saving = saving,
        saveError = error,
        restoredProductDraft = restoredDraft,
        onProductDraftChanged = if (draftStore != null && draftDestination != null) {
            { draft -> draftStore.update(draftDestination, draft) }
        } else null,
        onDiscardProductDraft = if (draftStore != null && draftDestination != null) {
            { draftStore.remove(draftDestination); onDismiss() }
        } else null,
        onDismiss = { if (!saving) onDismiss() },
        onConfirmReplacement = { candidate, quantity, unit, _ ->
            if (!saving) {
                saving = true
                error = null
                onSave(candidate, quantity, unit) { result ->
                    saving = false
                    error = result
                    if (result == null) {
                        draftDestination?.let { draftStore?.remove(it) }
                        android.widget.Toast.makeText(context, "Produkt zapisany w jadłospisie", android.widget.Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                }
            }
        }
    )
}
