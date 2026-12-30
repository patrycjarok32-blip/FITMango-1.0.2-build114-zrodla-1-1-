package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.example.data.RecipeEntity
import com.example.ui.theme.*
import com.example.viewmodel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.platform.LocalUriHandler

@Composable
fun RecipePhotoDialog(recipe: RecipeEntity, viewModel: DietaViewModel, fromMealPlan: Boolean = false, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val links = LocalUriHandler.current
    var usePixabay by remember { mutableStateOf(RecipePhotoSettings(context).token("pixabay").isNotBlank()) }
    var pendingReplace by remember(recipe.id, recipe.imageUrl) { mutableStateOf<(() -> Unit)?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val polishDefault = remember(recipe.title) { RecipePhotoMatching.polishTitleQuery(recipe.title) }
    val englishDefault = remember(recipe.title, recipe.ingredients) { RecipePhotoMatching.pickerQuery(recipe.title, recipe.ingredients) }
    var query by remember(recipe.id) { mutableStateOf(if (usePixabay) polishDefault else englishDefault) }
    fun selectProvider(pixabay: Boolean) {
        if (pixabay == usePixabay) return
        // Switch the suggested title only, never replace an edited search phrase.
        if (query == (if (usePixabay) polishDefault else englishDefault)) {
            query = if (pixabay) polishDefault else englishDefault
        }
        usePixabay = pixabay
    }
    var candidates by remember(recipe.id) { mutableStateOf<RecipePhotoMatching.PickerMatches?>(null) }
    var showOther by remember(recipe.id) { mutableStateOf(false) }
    var selected by remember(recipe.id) { mutableStateOf<RecipePhotoCandidate?>(null) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var visualCheck by remember(recipe.id, selected?.imageUrl) { mutableStateOf<RecipeVisualCheck.Result?>(null) }
    var checkingImage by remember { mutableStateOf(false) }
    val onSaved: (Boolean, String?) -> Unit = { success, error ->
        loading = false
        if (success) onDismiss() else message = error
    }
    fun replaceIfNeeded(action: () -> Unit) {
        if (recipe.imageUrl.isBlank()) action() else pendingReplace = action
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) replaceIfNeeded {
            loading = true
            viewModel.setRecipePhotoFromPhone(context, recipe, uri, onSaved)
        }
    }
    suspend fun searchPhotos() {
        candidates = null
        selected = null
        showOther = false
        message = null
        loading = true
        try {
            val ranked = if (usePixabay) {
                RecipePhotoService(cacheDirectory = File(context.cacheDir, "pixabay_search_cache"))
                    .findPixabayPhotos(recipe.title, recipe.ingredients, RecipePhotoSettings(context).token("pixabay"),
                        searchTitle = query, translate = { title -> translateRecipePhotoTitle(context, title) })
            } else {
                val english = RecipePhotoMatching.englishSearchQuery(query)
                    ?: error("Wpisz krótką nazwę potrawy po angielsku lub wybierz zdjęcie z telefonu.")
                suspend fun find(term: String) = RecipePhotoSearch.search(term)
                val terms = RecipePhotoMatching.titleFirstQueries(recipe.title, recipe.ingredients)
                val found = find(english)
                var ranked = withContext(Dispatchers.Default) {
                    RecipePhotoMatching.pickerMatches(recipe.title, recipe.ingredients, english, found)
                }
                val fallback = terms.getOrNull(1)?.takeIf { english == terms.firstOrNull() }
                if (ranked.close.isEmpty() && fallback != null) {
                    val more = try { find(fallback) } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { emptyList() }
                    ranked = withContext(Dispatchers.Default) {
                        RecipePhotoMatching.pickerMatches(recipe.title, recipe.ingredients, english, found + more)
                    }
                }
                ranked
            }
            candidates = ranked
            if (ranked.close.isEmpty() && ranked.other.isEmpty()) {
                message = "Nie znaleziono zdjęć. Spróbuj innego hasła lub źródła."
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.message ?: "Sprawdź połączenie z internetem." }
        finally { loading = false }
    }
    val sourceAvailable = remember(recipe.source) {
        runCatching { val uri = java.net.URI(recipe.source); uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() }.getOrDefault(false)
    }
    LaunchedEffect(recipe.id, usePixabay) {
        if (!fromMealPlan) searchPhotos()
        else { candidates = null; selected = null; message = null; showOther = false }
    }
    pendingReplace?.let { action ->
        AlertDialog(onDismissRequest = { pendingReplace = null },
            title = { Text("Zastąpić zapisane zdjęcie?") },
            text = { Text("Zmieni się zdjęcie przepisu w bibliotece i tam, gdzie ten przepis jest użyty w jadłospisie. Składniki, porcje i kalorie pozostaną bez zmian.") },
            confirmButton = { TextButton(onClick = { pendingReplace = null; action() }) { Text("Zastąp zdjęcie") } },
            dismissButton = { TextButton(onClick = { pendingReplace = null }) { Text("Anuluj") } })
    }
    val title: @Composable () -> Unit = {
        Text(if (fromMealPlan) "Dopasuj zdjęcie potrawy" else "Zdjęcie potrawy",
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("recipe_photo_picker"))
    }
    val photoContent: @Composable () -> Unit = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = if (fromMealPlan) 340.dp else 460.dp).testTag("recipe_photo_scroll"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("recipe_photo_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(recipe.title, style = MaterialTheme.typography.titleMedium)
                    if (fromMealPlan) {
                        Text("Zdjęcie jest wspólne dla tego przepisu. Nic nie zmieni się bez zapisania.",
                            style = MaterialTheme.typography.bodySmall)
                        if (recipe.imageUrl.isNotBlank()) {
                            Text("Obecne zdjęcie", style = MaterialTheme.typography.labelLarge)
                            RecipePhoto(recipe.imageUrl, recipe.title, Modifier.fillMaxWidth().height(105.dp))
                        }
                    }
                    selected?.let { photo ->
                        RecipePhoto(photo.imageUrl, photo.title, Modifier.fillMaxWidth().height(170.dp))
                        Text("Podgląd — sprawdź, czy potrawa i główne składniki pasują. Dopiero „Zapisz zdjęcie” zatwierdzi wybór.", color = MaterialTheme.colorScheme.primary)
                        TextButton(enabled = !loading, onClick = { selected = null }) { Text("Wybierz inne") }
                    }
                    val imageToCheck = selected?.imageUrl ?: recipe.imageUrl
                    if (imageToCheck.isNotBlank()) {
                        OutlinedButton(enabled = !checkingImage, onClick = {
                            checkingImage = true
                            visualCheck = null
                            scope.launch {
                                try {
                                    visualCheck = RecipeVisualCheck.inspect(context, recipe.title, imageToCheck)
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) {
                                    visualCheck = RecipeVisualCheck.Result("Nie można sprawdzić zdjęcia: ${e.message ?: "błąd odczytu"}", emptyList(), true)
                                } finally { checkingImage = false }
                            }
                        }) { Text(if (checkingImage) "Analizowanie zdjęcia…" else "Sprawdź zgodność zdjęcia (AI na urządzeniu)") }
                        visualCheck?.let { result ->
                            Text(result.summary, color = MaterialTheme.colorScheme.onSurface)
                            if (result.labels.isNotEmpty()) Text("Rozpoznano: " + result.labels.joinToString(", "),
                                style = MaterialTheme.typography.bodySmall)
                            Text("Wynik orientacyjny. Zdjęcie nie jest automatycznie zmieniane.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = usePixabay, enabled = !loading, onClick = { selectProvider(true) }, label = { Text("Pixabay") })
                        FilterChip(selected = !usePixabay, enabled = !loading, onClick = { selectProvider(false) }, label = { Text("Wikimedia") })
                    }
                    Text(if (usePixabay) "Zdjęcia z Pixabay. Darmowy klucz dodaj w Profilu. Wybierz zdjęcie pasujące do potrawy; autor i licencja zostaną zapisane przy przepisie." else "Bezpłatne zdjęcia z Wikimedia Commons, bez klucza. Wybierz zdjęcie pasujące do potrawy.", color = MaterialTheme.colorScheme.onSurface)
                    if (usePixabay) TextButton(onClick = { links.openUri("https://pixabay.com") }) { Text("Zdjęcia: Pixabay", color = MaterialTheme.colorScheme.primary) }
                    OutlinedTextField(query, {
                        query = it.take(if (usePixabay) 100 else 120)
                        candidates = null; selected = null; showOther = false; message = null
                    }, label = { Text("Hasło do zdjęcia") }, enabled = !loading,
                        modifier = Modifier.fillMaxWidth().testTag("recipe_photo_query"))
                    Text(if (usePixabay) "Najpierw szukamy po polsku, potem po angielsku i po składnikach. Zdjęcia są poglądowe." else "Szukamy po angielsku. Zdjęcia z bazy są poglądowe.", color = MaterialTheme.colorScheme.primary)
                    if (sourceAvailable) {
                        TextButton(enabled = !loading, onClick = {
                            keyboard?.hide()
                            replaceIfNeeded {
                                loading = true; message = null
                                viewModel.refreshRecipePhotoFromSource(recipe, onSaved)
                            }
                        }) { Text("Użyj zdjęcia ze strony przepisu", color = MaterialTheme.colorScheme.primary) }
                    }
                    TextButton(enabled = !loading, onClick = {
                        keyboard?.hide()
                        loading = true
                        scope.launch { searchPhotos() }
                    }) { Text("Szukaj zdjęć", color = MaterialTheme.colorScheme.primary) }
                    TextButton(enabled = !loading, onClick = { gallery.launch("image/*") }) { Text("Wybierz zdjęcie z telefonu", color = MaterialTheme.colorScheme.primary) }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    val matches = candidates
                    if (matches != null && matches.close.isNotEmpty()) {
                        Text("Najbliższe według opisów zdjęć", style = MaterialTheme.typography.labelLarge)
                    }
                    if (matches != null && matches.other.isNotEmpty()) {
                        if (matches.close.isEmpty()) Text("Opisy zdjęć nie potwierdzają dopasowania do tej potrawy.")
                        TextButton(onClick = { showOther = !showOther }, enabled = !loading) {
                            Text(if (showOther) "Ukryj podobne" else "Pokaż podobne (${matches.other.size})")
                        }
                    }
                }
            }
            val visible = candidates?.let { it.close + if (showOther) it.other else emptyList() }.orEmpty()
            items(visible, key = { it.imageUrl }) { photo ->
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).clickable(enabled = !loading) {
                        keyboard?.hide()
                        selected = photo; message = null
                    }.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RecipePhoto(photo.imageUrl, photo.title, Modifier.fillMaxWidth().height(120.dp))
                        Text(photo.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                        Text("${photo.author} • ${photo.license}", color = MaterialTheme.colorScheme.primary, maxLines = 2)
                        Text(if (selected?.imageUrl == photo.imageUrl) "Wybrane — zatwierdź poniżej" else "Pokaż podgląd", color = MaterialTheme.colorScheme.primary)
                    }
                }
        }
    }
    val saveButton: @Composable () -> Unit = {
            selected?.let { photo ->
                Button(enabled = !loading, onClick = {
                    replaceIfNeeded {
                        loading = true; message = null
                        viewModel.setRecipePhoto(context, recipe, photo, onSaved)
                    }
                }) { Text("Zapisz zdjęcie") }
            }
    }
    val closeButton: @Composable () -> Unit = {
        TextButton(enabled = !loading, onClick = onDismiss) {
            Text("Zamknij", color = MaterialTheme.colorScheme.onSurface)
        }
    }
    if (fromMealPlan) {
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                title()
                photoContent()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    closeButton()
                    saveButton()
                }
            }
        }
    } else {
        AlertDialog(onDismissRequest = { if (!loading) onDismiss() }, title = title, text = photoContent,
            confirmButton = saveButton, dismissButton = closeButton)
    }
}
