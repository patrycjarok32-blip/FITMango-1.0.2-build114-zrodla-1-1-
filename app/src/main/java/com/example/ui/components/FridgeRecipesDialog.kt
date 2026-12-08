package com.example.ui.components

import com.example.ui.components.FitMangoIcon as Icon

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.RecipeEntity
import com.example.ui.theme.*
import com.example.viewmodel.FridgeRecipeMatch
import com.example.viewmodel.FridgeRecipeSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
fun FridgeRecipesDialog(recipes: List<RecipeEntity>, contents: String, onContentsChange: (String) -> Unit,
    onDismiss: () -> Unit, onRecipeClick: (RecipeEntity) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    var opened by remember { mutableStateOf(false) }
    var selectedProducts by remember { mutableStateOf<Set<String>?>(null) }
    val entered = remember(contents) { FridgeRecipeSupport.enteredProducts(contents) }
    val activeSelection = selectedProducts?.intersect(entered.toSet())
    val searchContents = activeSelection?.let { chosen -> entered.filter { it in chosen }.joinToString(", ") } ?: contents
    var onlyComplete by remember { mutableStateOf(false) }
    var showResults by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf(emptyList<FridgeRecipeMatch>()) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var settledInput by remember { mutableStateOf<String?>(null) }
    var searchRequest by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf(false) }
    LaunchedEffect(searchContents, searchRequest, recipes) {
        settledInput = null
        searching = true
        searchError = false
        if (searchRequest == 0 || searchContents.isBlank()) { searching = false; return@LaunchedEffect }
        try {
        val result = kotlinx.coroutines.withTimeout(15000L) {
            withContext(Dispatchers.Default) {
                val job = kotlinx.coroutines.currentCoroutineContext()
                FridgeRecipeSupport.find(recipes, searchContents) { job.ensureActive() }
            }
        }
        matches = result
        suggestions = emptyList()
        settledInput = searchContents
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) { matches = emptyList(); searchError = true }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { matches = emptyList(); suggestions = emptyList(); searchError = true }
        finally { searching = false }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxWidth(0.95f).imePadding().heightIn(max = 560.dp),
            shape = RoundedCornerShape(24.dp), color = DarkBackground) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Co masz w lodówce?", style = MaterialTheme.typography.titleLarge, color = Cream)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CeramicFridgeShelf(entered, activeSelection, opened,
                        onDoorClick = { keyboard?.hide(); opened = !opened },
                        onToggleProduct = { product ->
                            val current = activeSelection.orEmpty()
                            selectedProducts = if (product in current) current - product else current + product
                            keyboard?.hide(); showResults = true; searchRequest++
                        },
                        onUseAll = { selectedProducts = null; showResults = true; searchRequest++ },
                    )
                    fun updateContents(value: String) {
                        if (selectedProducts != null) selectedProducts = selectedProducts?.intersect(
                            FridgeRecipeSupport.enteredProducts(value).toSet(),
                        )?.takeUnless { it.isEmpty() }
                        onContentsChange(value)
                    }
                    OutlinedTextField(value = contents, onValueChange = ::updateContents,
                        label = { Text("Wpisz produkty") }, placeholder = { Text("np. jajka, ryż, pomidor") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = { if (contents.isNotEmpty()) IconButton(onClick = { updateContents("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Wyczyść produkty")
                        } }, minLines = 1, maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); showResults = true; searchRequest++ }),
                        modifier = Modifier.fillMaxWidth().testTag("fridge_contents_input"))
                    Text("Oddziel produkty przecinkami, a następnie naciśnij Znajdź przepisy.",
                        style = MaterialTheme.typography.bodySmall, color = GoldAccent)
                    if (entered.isNotEmpty()) {
                        Text("Dodane produkty: ${entered.size}", style = MaterialTheme.typography.labelMedium)
                        entered.forEach { product ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(product, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { updateContents(FridgeRecipeSupport.removeProduct(contents, product)) }) {
                                    Text("Usuń")
                                }
                            }
                        }
                        Button(onClick = { keyboard?.hide(); showResults = true; searchRequest++ },
                            enabled = !searching && searchContents.isNotBlank(), modifier = Modifier.fillMaxWidth().testTag("fridge_search_button")) {
                            Text("🔎 Znajdź przepisy")
                        }
                    }
                    if (activeSelection != null && activeSelection.isEmpty()) {
                        Text("Stuknij produkt na półce albo wybierz „Użyj wszystkich”.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (searching && searchContents.isNotBlank()) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Wyszukiwanie w bazie przepisów…") }
                    if (searchError) Text("Nie udało się przeszukać bazy. Naciśnij Znajdź przepisy ponownie.", color = MaterialTheme.colorScheme.error)
                    if (recipes.isEmpty()) Text("Baza przepisów jest pusta lub jeszcze się ładuje.")
                    if (!searching && settledInput == searchContents && (showResults || matches.isNotEmpty() || suggestions.isNotEmpty())) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = onlyComplete, onCheckedChange = { onlyComplete = it },
                                modifier = Modifier.testTag("fridge_complete_only"))
                            Text("Tylko przepisy bez brakujących składników")
                        }
                        val displayed = if (onlyComplete) matches.filter { it.missing.isEmpty() } else matches
                        Text("Znaleziono ${displayed.size} przepisów" +
                            if (onlyComplete) " z kompletem składników" else " (w tym ${matches.count { it.missing.isEmpty() }} z kompletem)",
                            style = MaterialTheme.typography.titleSmall)

                        suggestions.forEach { name ->
                            SuggestionChip(onClick = { onContentsChange(FridgeRecipeSupport.completeSuggestion(contents, name)) },
                                label = { Text(name) }, modifier = Modifier.fillMaxWidth())
                        }
                        if (searchContents.trim().length >= 2 && matches.isEmpty()) {
                            Text("Brak dopasowań. Spróbuj innej nazwy produktu.", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (displayed.isNotEmpty()) Text("Sprawdź ilości składników w przepisie.",
                            style = MaterialTheme.typography.bodySmall, color = GoldAccent)
                        displayed.take(30).forEach { match ->
                            OutlinedCard(onClick = { onRecipeClick(match.recipe) }, modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.outlinedCardColors(containerColor = MutedSurface1)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(match.recipe.title, fontWeight = FontWeight.SemiBold)
                                    Text(if (match.available.isEmpty()) "Podobne składniki — sprawdź rodzaj produktu" else "Masz: ${match.available.joinToString(", ")}", color = LeafGreen, style = MaterialTheme.typography.bodySmall)
                                    Text(if (match.missing.isEmpty()) "Masz wszystkie składniki — sprawdź ilości." else "Brakuje: ${match.missing.joinToString(", ")}",
                                        color = if (match.missing.isEmpty()) LeafGreen else OrangeInk, style = MaterialTheme.typography.bodySmall)
                                    if (match.missing.isNotEmpty()) {
                                        val context = androidx.compose.ui.platform.LocalContext.current
                                        TextButton(onClick = {
                                            val manager = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                                as android.content.ClipboardManager
                                            manager.setPrimaryClip(android.content.ClipData.newPlainText(
                                                "FITMango — lista zakupów", match.missing.joinToString("\n")))
                                            android.widget.Toast.makeText(context, "Skopiowano brakujące produkty",
                                                android.widget.Toast.LENGTH_SHORT).show()
                                        }) { Text("📋 Kopiuj brakujące produkty") }
                                    }
                                    Text("${match.recipe.calories} kcal • Otwórz przepis", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Zamknij") }
            }
        }
    }
}
