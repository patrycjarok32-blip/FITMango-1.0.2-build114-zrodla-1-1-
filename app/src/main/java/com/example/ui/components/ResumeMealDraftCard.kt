package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.MealDraftDestination
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.MealProductDraft
import com.example.viewmodel.MealProductDraftStore
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One shortcut, present only while there is a real unsaved product for a valid destination. */
@Composable
fun ResumeMealDraftCard(viewModel: DietaViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { MealProductDraftStore(context) }
    val drafts by store.drafts.collectAsStateWithLifecycle(initialValue = emptyList())
    val meals by viewModel.mealPlans.collectAsStateWithLifecycle()
    var opened by remember { mutableStateOf<MealDraftDestination?>(null) }
    val draft = drafts.firstOrNull { saved ->
        val target = saved.destination
        if (target.mealId != null) target.findMeal(meals) != null
        else MealPlannerSupport.isPlanDay(target.day) &&
            MealPlannerSupport.MEAL_CATEGORIES.any { it.canonicalName == target.category }
    }
    if (draft != null) MealDraftResumeTile(draft, { opened = draft.destination }, modifier)
    opened?.let { target ->
        val meal = target.findMeal(meals)
        // The slot is immutable for this dialog. An existing meal must still match the stored identity.
        if (target.mealId != null && meal == null) {
            androidx.compose.runtime.LaunchedEffect(target) { opened = null }
        } else key(target) {
            MealProductAdditionDialog(
                viewModel = viewModel,
                mealTitle = target.title,
                onDismiss = { opened = null },
                draftDestination = target,
                onSave = { candidate, quantity, unit, done ->
                    if (meal != null) {
                        viewModel.addMealIngredient(meal, candidate, quantity, unit) { saved, error ->
                            done(if (saved) null else error ?: "Nie udało się zapisać produktu.")
                        }
                    } else {
                        viewModel.addScannedProductToMeal(candidate, quantity, unit, target.day, target.category, done)
                    }
                },
            )
        }
    }
}

@Composable
internal fun MealDraftResumeTile(draft: MealProductDraft, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val target = draft.destination
    val label = remember(target.day) {
        runCatching { LocalDate.parse(target.day).format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("pl"))) }
            .getOrDefault(target.day)
    }
    val item = draft.editor.candidate?.name ?: when (draft.editor.mode) {
        com.example.viewmodel.SubstituteOptionMode.LOCAL_DATABASE -> draft.editor.localQuery
        com.example.viewmodel.SubstituteOptionMode.BARCODE_SCAN -> ""
        else -> draft.editor.query
    }
    OutlinedCard(onClick = onClick, modifier = modifier.fillMaxWidth().testTag("resume_meal_product_draft")) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            MangoMealIcon(MealPlannerSupport.MEAL_CATEGORIES.indexOfFirst { it.canonicalName == target.category }, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text("Wróć do tego, co robiłaś", style = MaterialTheme.typography.titleSmall)
                Text(listOf(item, target.title, label).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text("Wznów", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}
