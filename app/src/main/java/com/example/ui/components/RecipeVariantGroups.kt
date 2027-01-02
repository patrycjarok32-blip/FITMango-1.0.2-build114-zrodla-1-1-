package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.RecipeDuplicateSupport

/** One library card per name. Matching names are not proof of identical products. */
@Composable
internal fun RecipeVariantGroupCard(versions: List<RecipeEntity>, onOpen: () -> Unit) {
    val display = versions.firstOrNull { it.isFavorite && it.imageUrl.isNotBlank() }
        ?: versions.firstOrNull { it.imageUrl.isNotBlank() } ?: versions.first()
    Card(Modifier.fillMaxWidth().testTag("recipe_variant_group_" + display.title).clickable(onClick = onOpen)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RecipePhoto(display.imageUrl, display.title, Modifier.fillMaxWidth().height(112.dp), showIllustrationLabel = false)
            Text(display.title, style = MaterialTheme.typography.titleMedium)
            Text("${versions.size} zapisane wersje", style = MaterialTheme.typography.bodySmall)
            if (versions.any { it.isFavorite }) Text("♥ Ulubione", style = MaterialTheme.typography.labelSmall)
            OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().testTag("recipe_variant_open_" + display.title)) {
                Text("Wybierz wersję")
            }
        }
    }
}

@Composable
internal fun RecipeVariantChooser(variants: List<RecipeEntity>, ingredients: List<RecipeIngredientEntity>,
    onDismiss: () -> Unit, onOpen: (RecipeEntity) -> Unit, onAdd: (RecipeEntity) -> Unit) {
    val rows = remember(ingredients) { ingredients.groupBy { it.recipeId } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(variants.firstOrNull()?.title ?: "Zapisane wersje") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp).testTag("recipe_variant_list"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text("Wybierz właściwą porcję lub przepis. Historia posiłków nie została zmieniona.") }
                items(variants, key = { it.id }) { recipe ->
                    val basis = RecipeDuplicateSupport.productBasis(recipe, rows[recipe.id].orEmpty())
                    Column(Modifier.fillMaxWidth().testTag("recipe_variant_${recipe.id}")) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecipePhoto(recipe.imageUrl, recipe.title, Modifier.size(52.dp), showIllustrationLabel = false)
                            Column(Modifier.weight(1f)) {
                                Text("${recipe.calories} kcal · B ${recipe.protein} g · W ${recipe.carbs} g · T ${recipe.fat} g")
                                Text(basis?.let { "${it.amount} ${it.unit} na porcję" } ?: "Zapisana porcja")
                                Text(recipe.source, style = MaterialTheme.typography.labelSmall)
                                if (recipe.isFavorite) Text("♥ Ulubione", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        TextButton(onClick = { onOpen(recipe) }, modifier = Modifier.testTag("recipe_variant_details_${recipe.id}")) { Text("Szczegóły") }
                        OutlinedButton(onClick = { onAdd(recipe) }, modifier = Modifier.fillMaxWidth().testTag("recipe_variant_add_${recipe.id}")) { Text("+ Do jadłospisu") }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } }
    )
}


/** Restore archived variants one by one without touching any diary entries. */
@Composable
internal fun HiddenRecipeVariantsDialog(hidden: List<RecipeEntity>, ingredients: List<RecipeIngredientEntity>,
    onDismiss: () -> Unit, onRestore: (Long, (String?) -> Unit) -> Unit) {
    val rows = remember(ingredients) { ingredients.groupBy { it.recipeId } }
    var busy by remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }
    var error by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (busy == null) onDismiss() },
        title = { Text("Ukryte wersje (${hidden.size})") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp).testTag("recipe_hidden_versions"),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text("To zachowane przepisy i produkty. Możesz przywrócić je do biblioteki; historia posiłków i wartości odżywcze pozostaną bez zmian.") }
                if (hidden.isEmpty()) item { Text("Brak ukrytych wersji.") }
                error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                items(hidden.sortedWith(compareBy<RecipeEntity> { it.title.lowercase(java.util.Locale.ROOT) }.thenBy { it.id }), key = { it.id }) { recipe ->
                    val basis = RecipeDuplicateSupport.productBasis(recipe, rows[recipe.id].orEmpty())
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecipePhoto(recipe.imageUrl, recipe.title, Modifier.size(48.dp), showIllustrationLabel = false)
                            Column(Modifier.weight(1f)) {
                                Text(recipe.title, style = MaterialTheme.typography.titleSmall)
                                Text("${recipe.calories} kcal · B ${recipe.protein} g · W ${recipe.carbs} g · T ${recipe.fat} g",
                                    style = MaterialTheme.typography.bodySmall)
                                Text(basis?.let { "${it.amount} ${it.unit} na porcję" } ?: "Zapisana porcja")
                                Text(recipe.source, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        TextButton(enabled = busy == null, onClick = {
                            busy = recipe.id
                            error = null
                            onRestore(recipe.id) { message -> busy = null; error = message }
                        }, modifier = Modifier.testTag("recipe_hidden_restore_${recipe.id}")) { Text("Przywróć do biblioteki") }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = busy == null, onClick = onDismiss) { Text("Zamknij") } })
}
