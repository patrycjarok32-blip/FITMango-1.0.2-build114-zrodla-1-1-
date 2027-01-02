package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.callGemini
import com.example.data.AppDatabase
import com.example.data.DietaRepository
import com.example.data.DocumentEntity
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.ShoppingItemEntity
import com.example.data.UserProfileEntity
import com.example.data.WeightLogEntity
import com.example.data.BodyMeasurementEntity
import com.example.data.BodyPhotoEntity
import com.example.api.OpenFoodFactsClient
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.jsoup.Jsoup
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

sealed class PdfAnalysisState {
    object Idle : PdfAnalysisState()
    object Extracting : PdfAnalysisState()
    data class Analyzing(val current: Int, val total: Int, val foundCount: Int = 0) : PdfAnalysisState()
    data class RateLimited(val current: Int, val total: Int, val foundCount: Int = 0) : PdfAnalysisState()
    data class Completed(val recipeCount: Int) : PdfAnalysisState()
    data class Failed(val error: String, val foundCount: Int = 0) : PdfAnalysisState()
}

data class ChatMessage(val role: String, val content: String, val savedMeal: MealPlanEntity? = null)
data class DashboardNutritionSnapshot(val date: String, val nutrition: ScaledMealNutrition)

data class ParsedRecipe(
    val title: String,
    val servings: String,
    val ingredients: String,
    val instructions: String,
    val calories: Int,
    val protein: Int,
    val carbs: Int,
    val fat: Int,
    val source: String,
    val sourcePageOrChunk: String = ""
)

class DietaViewModel internal constructor(
    application: Application,
    private val plannerSearchMillis: Long,
    private val plannerRefreshMillis: Long,
    private val chatGeminiCaller: suspend (String, String) -> Result<String> = { prompt, system ->
        callGemini(prompt, systemPrompt = system, interactive = true)
    },
    private val chatRequestMillis: Long = 45_000L,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, 7_000L, 2_000L)

    val usability = UsabilityPreferences(application)
    internal val dietBreaks = DietBreakStore(application)
    internal val reductionPhases = ReductionPhaseStore(application)
    private val shoppingMutex = Mutex()
    private val repository: DietaRepository

    fun toggleRecipeFavorite(recipeId: Long) {
        viewModelScope.launch { repository.toggleRecipeFavorite(recipeId) }
    }

    init {
        val dao = AppDatabase.getDatabase(application).dietaDao()
        repository = DietaRepository(dao)
        viewModelScope.launch {
            repository.repairKnownPlanDates()
            repository.seedInitialData()
            repository.allRecipes.collect { items ->
                RecipePhotoQueue.enqueue(application, items)
            }
        }
    }

    val recipes: StateFlow<List<RecipeEntity>> = repository.allRecipes
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recipeIngredients: StateFlow<List<RecipeIngredientEntity>> = repository.allRecipeIngredients
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val mealPlans: StateFlow<List<MealPlanEntity>> = repository.allMealPlans
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val shoppingItems: StateFlow<List<ShoppingItemEntity>> = repository.allShoppingItems
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val weightLogs: StateFlow<List<WeightLogEntity>> = repository.allWeightLogs
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val bodyMeasurements: StateFlow<List<BodyMeasurementEntity>> = repository.allBodyMeasurements
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val bodyPhotos: StateFlow<List<BodyPhotoEntity>> = repository.allBodyPhotos
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val userProfile: StateFlow<UserProfileEntity?> = repository.userProfile
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val documents: StateFlow<List<DocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val healthConnect: HealthConnectCoordinator by lazy {
        HealthConnectCoordinator(repository, application, viewModelScope, userProfile)
    }

    val backup by lazy {
        com.example.backup.BackupCoordinator(getApplication<Application>(), viewModelScope, usability) {
            healthConnect.setAutomaticSync(false)
            refreshSavedMealSets()
            usability.changed()
            viewModelScope.launch { repository.repairKnownPlanDates() }
            clearMealUndo()
        }
    }

    private val mealUndoStore by lazy { MealUndoStore(AppDatabase.getDatabase(getApplication<Application>())) }
    val mealUndoLabel get() = mealUndoStore.label
    val mealChangeHistory get() = mealUndoStore.entries
    private val _mealStatusBusy = MutableStateFlow<Set<Long>>(emptySet())
    val mealStatusBusy = _mealStatusBusy.asStateFlow()
    data class MealMotionEvent(val mealId: Long, val date: String, val completed: Boolean?, val undo: Boolean = false)
    private val _mealMotionEvents = kotlinx.coroutines.flow.MutableSharedFlow<MealMotionEvent>(extraBufferCapacity = 8)
    val mealMotionEvents = _mealMotionEvents.asSharedFlow()
    private val _mealUndoMessage = MutableStateFlow<String?>(null)
    val mealUndoMessage = _mealUndoMessage.asStateFlow()
    private fun clearMealUndo() { mealUndoStore.clear(); MeasurementChangeHistory.clear(); _mealUndoMessage.value = null }
    fun dismissMealUndo() { mealUndoStore.dismissLabel(); _mealUndoMessage.value = null }
    fun undoLastMealChange(entryId: String? = null) = viewModelScope.launch {
        try {
            if (mealUndoStore.undo(entryId)) {
                _mealUndoMessage.value = "Zmiana została cofnięta."
                _mealMotionEvents.tryEmit(MealMotionEvent(0L, "", null, undo = true))
                refreshShoppingAfterProductChange("Zmiana cofnięta. Nie udało się odświeżyć listy zakupów.")
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { _mealUndoMessage.value = e.message ?: "Nie udało się cofnąć zmiany." }
    }
    private suspend fun undoableMealEdit(id: Long, label: String, onCommitted: (() -> Unit)? = null, edit: suspend () -> Unit): Boolean {
        return try {
            withContext(kotlinx.coroutines.Dispatchers.IO) { mealUndoStore.edit(id, label, edit) }
            _mealUndoMessage.value = null
            onCommitted?.invoke()
            viewModelScope.launch {
                try { rebuildShoppingListInternal() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { _mealUndoMessage.value = "Posiłek zapisano. Nie udało się odświeżyć listy zakupów." }
            }
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { _mealUndoMessage.value = e.message ?: "Nie udało się zapisać zmiany."; false }
    }

    // Chat AI State
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(
        listOf(ChatMessage("assistant", "Cześć! Jestem Twoim osobistym asystentem i dietetykiem MangoFit. W czym mogę Ci dzisiaj pomóc?"))
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isLoadingAi = MutableStateFlow(false)
    val isLoadingAi: StateFlow<Boolean> = _isLoadingAi.asStateFlow()
    // PDF and recipe imports have their own existing loading flag; do not let
    // one operation disable or cancel the other when navigating between screens.
    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading = _isChatLoading.asStateFlow()
    private val _chatRetryPrompt = MutableStateFlow<String?>(null)
    val chatRetryPrompt = _chatRetryPrompt.asStateFlow()
    private var chatRequestJob: Job? = null
    private var currentChatPrompt: String? = null

    fun cancelChatRequest() {
        val job = chatRequestJob ?: return
        if (!job.isActive || !_isChatLoading.value) return
        _chatRetryPrompt.value = currentChatPrompt
        _chatMessages.value = _chatMessages.value + ChatMessage("assistant", "Przerwano oczekiwanie na odpowiedź.")
        job.cancel()
    }

    fun retryChatRequest() {
        val prompt = _chatRetryPrompt.value ?: return
        sendChatMessage(prompt)
    }

    private fun startChatRequest(request: String, operation: suspend () -> List<ChatMessage>) {
        if (!_isChatLoading.compareAndSet(false, true)) return
        currentChatPrompt = request
        _chatRetryPrompt.value = null
        _chatMessages.value = _chatMessages.value +
            ChatMessage("user", request.removePrefix("FITMANGO_FULL_ANALYSIS:").trim())
        chatRequestJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try {
                // Bound the complete chat operation (including context and product lookup).
                val replies = withTimeoutOrNull(chatRequestMillis) { operation() }
                coroutineContext.ensureActive()
                if (replies == null) {
                    _chatRetryPrompt.value = request
                    _chatMessages.value = _chatMessages.value + ChatMessage("assistant",
                        "Mango AI nie odpowiedziało w przewidzianym czasie. Możesz ponowić zapytanie.")
                } else {
                    _chatMessages.value = _chatMessages.value + replies
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                _chatRetryPrompt.value = request
                _chatMessages.value = _chatMessages.value + ChatMessage("assistant",
                    "Błąd: ${e.message ?: "Nie udało się uzyskać odpowiedzi od AI."}")
            } finally {
                currentChatPrompt = null
                _isChatLoading.value = false
            }
        }
    }

    private val _mealPlanError = MutableStateFlow<String?>(null)
    val mealPlanError: StateFlow<String?> = _mealPlanError.asStateFlow()
    private val _mealPlanNotice = MutableStateFlow<String?>(null)
    val mealPlanNotice: StateFlow<String?> = _mealPlanNotice.asStateFlow()

    fun dismissMealPlanNotice() { _mealPlanNotice.value = null; _mealPlanError.value = null }

    private val _isGeneratingMealPlan = MutableStateFlow(false)
    val isGeneratingMealPlan = _isGeneratingMealPlan.asStateFlow()
    private val _isSavingGeneratedPlan = MutableStateFlow(false)
    val isSavingGeneratedPlan = _isSavingGeneratedPlan.asStateFlow()
    private var mealGenerationJob: Job? = null

    fun cancelMealPlanGeneration() {
        if (!_isGeneratingMealPlan.value || _isSavingGeneratedPlan.value) return
        mealGenerationJob?.cancel()
        _mealPlanNotice.value = "Przerwano generowanie jadłospisu."
    }

    private val _pdfNextChunkIndex = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val pdfNextChunkIndex: StateFlow<Map<Long, Int>> = _pdfNextChunkIndex.asStateFlow()

    private val _pdfFoundRecipes = MutableStateFlow<Map<Long, List<ParsedRecipe>>>(emptyMap())
    val pdfFoundRecipes: StateFlow<Map<Long, List<ParsedRecipe>>> = _pdfFoundRecipes.asStateFlow()

    private val _pdfRawFoundRecipes = MutableStateFlow<Map<Long, List<ParsedRecipe>>>(emptyMap())
    private val _pdfChunksCache = MutableStateFlow<Map<Long, List<PdfTextChunk>>>(emptyMap())
    private val _pdfChunkRecipeCounts = MutableStateFlow<Map<Long, Map<Int, Int>>>(emptyMap())
    val pdfChunkRecipeCounts: StateFlow<Map<Long, Map<Int, Int>>> = _pdfChunkRecipeCounts.asStateFlow()

    private val _pdfAnalysisStates = MutableStateFlow<Map<Long, PdfAnalysisState>>(emptyMap())
    val pdfAnalysisStates: StateFlow<Map<Long, PdfAnalysisState>> = _pdfAnalysisStates.asStateFlow()

    fun suggestSavedMealsToday(question: String = "Pomysły na dziś z moich przepisów") {
        startChatRequest(question) {
            val today = java.time.LocalDate.now()
            val available = repository.allRecipes.first()
            val existing = repository.allMealPlans.first()
            val profile = repository.userProfile.first()
            val ingredients = repository.allRecipeIngredients.first()
            val paused = dietBreaks.read().any { today in it }
            val hour = java.time.LocalTime.now().hour
            val preview = withContext(kotlinx.coroutines.Dispatchers.Default) {
                val scope = coroutineContext
                MangoMealAdviceSupport.preview(today, hour, available, existing, ingredients, profile, paused,
                    checkActive = { scope.ensureActive() })
            }
            if (preview.meals.isEmpty())
                listOf(ChatMessage("assistant", preview.message ?: "Brak dopasowanych propozycji."))
            else preview.meals.map { meal ->
                ChatMessage("assistant", "${meal.mealType}: ${meal.recipeTitle} • ${meal.calories} kcal • ${MealPlannerSupport.formatServingsLabel(meal.servings)}.", meal)
            }
        }
    }

    fun addChatSavedMeal(meal: MealPlanEntity, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock {
                    val today = java.time.LocalDate.now()
                    require(meal.dayOfWeek == today.toString()) { "Propozycja jest nieaktualna. Wygeneruj pomysły ponownie." }
                    require(dietBreaks.read().none { today in it }) { "Przerwa od diety — propozycja nie jest już aktualna." }
                    require(meal.servings.isFinite() && meal.servings > 0f && meal.servings <= 2f) { "Nieprawidłowa porcja." }
                    val allRecipes = repository.allRecipes.first()
                    val recipe = allRecipes.find { it.id == meal.recipeId } ?: error("Przepis został usunięty.")
                    require(LocalFourMealPlanner.primarySlot(recipe.category) == meal.mealType) { "Kategoria przepisu zmieniła się. Odśwież propozycje." }
                    val current = repository.allMealPlans.first().filter { MealPlannerSupport.matchesDay(it.dayOfWeek, meal.dayOfWeek) }
                    require(current.none { LocalFourMealPlanner.mealSlot(it) == meal.mealType }) { "Ten posiłek jest już zaplanowany." }
                    val allIngredients = repository.allRecipeIngredients.first()
                    val target = repository.userProfile.first()?.targetCalories ?: error("Brak celu kalorii.")
                    val base = withContext(kotlinx.coroutines.Dispatchers.Default) {
                        IngredientSubstitutionSupport.totalMealNutrition(current, allRecipes, allIngredients)
                    }
                    val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, allIngredients)
                    val kcal = nutrition.calories ?: error("Brak danych o porcji.")
                    require(!base.isPartial && base.calories != null && !nutrition.isPartial && kcal == meal.calories &&
                        base.calories.toLong() + kcal <= target.toLong() + 25L) {
                        "Bilans lub przepis się zmienił. Odśwież propozycje."
                    }
                    repository.insertMealPlan(meal.copy(recipeTitle = recipe.title, calories = kcal))
                }
                onResult(null)
                viewModelScope.launch {
                    try { rebuildShoppingListInternal() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { _mealUndoMessage.value = "Posiłek zapisano. Nie udało się odświeżyć listy zakupów." }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać posiłku.") }
        }
    }

    fun sendChatMessage(prompt: String) {
        if (prompt.isBlank() || _isChatLoading.value) return
        if (Regex("(?i)(z moich przepisów|z mojej bazy|z zapisanych przepisów|uzupełni.{0,20}jadłospis|uzupełni.{0,20}posiłk|uzupelni.{0,20}jadlospis|zaplanuj.{0,20}posiłk|co.{0,15}zjeść.{0,15}dzisiaj)").containsMatchIn(prompt)) { suggestSavedMealsToday(prompt); return }
        startChatRequest(prompt) {
            // Room/sports decoding, analysis and key storage/network calls do not
            // belong on the UI thread. Preserve the same dated evidence and prompt.
            withContext(Dispatchers.IO) {
                // Enrich prompt if barcode scanned
                val enrichedPrompt = if (prompt.startsWith("Zeskanowano produkt o kodzie kreskowym: ")) {
                    val barcode = prompt.substringAfter("Zeskanowano produkt o kodzie kreskowym: ").substringBefore(".")
                    val offProductResult = try {
                        withTimeoutOrNull(4_000L) { OpenFoodFactsClient.service.getProductByBarcode(barcode) }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) {
                        null
                    }
                    if (offProductResult?.status == 1 && offProductResult.product != null) {
                        val p = offProductResult.product
                        """
                        Użytkownik zeskanował produkt o kodzie $barcode za pomocą skanera.
                        Dane produktu pobrane z Open Food Facts:
                        Nazwa: ${p.productName ?: "Nieznana"}
                        Marka: ${p.brands ?: "Nieznana"}
                        Wartości odżywcze na 100g:
                        Kalorie: ${p.nutriments?.energyKcal100g ?: "Brak danych"} kcal
                        Białko: ${p.nutriments?.proteins100g ?: "Brak danych"} g
                        Węglowodany: ${p.nutriments?.carbohydrates100g ?: "Brak danych"} g
                        Tłuszcz: ${p.nutriments?.fat100g ?: "Brak danych"} g
                        
                        Przeanalizuj ten produkt jako dietetyk AI. Skomentuj jego skład, profil makroskładników, czy jest odpowiedni w diecie użytkownika oraz zaproponuj jego zdrowe i mniej przetworzone alternatywy/zamienniki (jeśli to możliwe). Odpowiedz w języku polskim.
                        """.trimIndent()
                    } else {
                        prompt
                    }
                } else {
                    prompt
                }

                val todayForAi = java.time.LocalDate.now().toString()
                val currentMealsForAi = repository.allMealPlans.first()
                    .filter { MealPlannerSupport.matchesDay(it.dayOfWeek, todayForAi) }
                    .map { Triple(it.recipeTitle, it.calories, it.isCompleted) }
                val currentWorkoutsForAi = SportsSupport.read(getApplication<Application>()).plans
                    .filter { it.date == todayForAi && !it.rest }.map { it.title }
                val currentProfileForAi = repository.userProfile.first()
                val dailyContext = MangoAiDailyContext.build(
                    date = todayForAi,
                    calorieTarget = currentProfileForAi?.targetCalories,
                    meals = currentMealsForAi,
                    workouts = currentWorkoutsForAi,
                    healthLastSyncMillis = healthConnect.healthConnectSync.value?.lastSyncTimeMillis
                )
                val fullAnalysisRequested = prompt.startsWith("FITMANGO_FULL_ANALYSIS:")
                val analysisFloor = DietBreak.analysisFloor(dietBreaks.read(), java.time.LocalDate.now(), reductionPhases.read())
                if (fullAnalysisRequested && analysisFloor?.let { it >= java.time.LocalDate.now() } == true) {
                    return@withContext listOf(ChatMessage("assistant", "Przerwa od diety lub pierwszy dzień po przerwie: poczekaj na zakończone dni nowego etapu. Nie musisz zatwierdzać dni przerwy."))
                }
                val analysisContext = if (fullAnalysisRequested) {
                    val profileSnapshot = repository.userProfile.first()
                    val weightSnapshot = repository.allWeightLogs.first()
                    val measurementSnapshot = repository.allBodyMeasurements.first()
                    val daysSnapshot = habits.days.value.toList()
                    val confirmationSnapshot = healthConnect.weeklyEnergy.confirmations.value.toList()
                    val energySnapshot = healthConnect.weeklyEnergy.energy.value.toList()
                    val syncSnapshot = healthConnect.healthConnectSync.value
                    val sportsSnapshot = SportsSupport.read(getApplication<Application>())
                    val scaleSnapshot = ScaleMeasurementsSupport.read(getApplication<Application>())
                    val todaySnapshot = java.time.LocalDate.now()
                    val reportSnapshot = EffectsSupport.analyze(
                        ScaleMeasurementsSupport.withScaleWeights(weightSnapshot, scaleSnapshot),
                        measurementSnapshot, daysSnapshot, confirmationSnapshot, profileSnapshot,
                        sportsSnapshot, EffectsSupport.read(getApplication<Application>()),
                        todaySnapshot, 7, EnergyCalculatorSupport.read(getApplication<Application>()), analysisFloor
                    )
                    ProgressAiContext.build(profileSnapshot, daysSnapshot, confirmationSnapshot,
                        sportsSnapshot, energySnapshot, syncSnapshot, reportSnapshot,
                        todaySnapshot, 7, scaleSnapshot)
                } else null
                val contextualPrompt = if (analysisContext != null) analysisContext +
                    "\n\nPYTANIE UŻYTKOWNIKA:\n" + prompt.removePrefix("FITMANGO_FULL_ANALYSIS:")
                    else "$dailyContext\n\nPYTANIE UŻYTKOWNIKA:\n$enrichedPrompt"
                val recipeFormat = "Odpowiadaj po polsku. Gdy podajesz kilka przepisów, każdy rozpocznij osobnym nagłówkiem " +
                    "Kategoria: nazwa potrawy, np. Śniadanie: Owsianka. Kategorie: Śniadanie, II śniadanie, Obiad, Przekąska, Kolacja. " +
                    "Pod każdym nagłówkiem podaj liczbę porcji, osobną sekcję Składniki z ilościami i sekcję Przygotowanie z krokami. " +
                    "Tak samo formatuj pojedynczy przepis; gdy nie ma uzasadnionej kategorii, podaj samą nazwę. " +
                    "Wartości kcal/B/W/T na jedną porcję oznacz jako szacunek, jeżeli są dostępne; nie wymyślaj brakujących danych. " +
                    "W zwykłej rozmowie nie stosuj szablonu przepisu. Odpowiedz konkretnie: maksymalnie trzy krótkie zalecenia, " +
                    "bez powtarzania danych i bez ankiet, jeśli zapisane dane wystarczą. Nie zgaduj brakujących odczytów. " +
                    "Szczegóły podaj na życzenie. Nie zmieniaj celu lub planu bez zgody."
                val response = chatGeminiCaller(contextualPrompt, if (fullAnalysisRequested) ProgressAiContext.SYSTEM else recipeFormat).getOrThrow()
                listOf(ChatMessage("assistant", response))
            }
        }
    }

    private suspend fun saveAiGeneratedMeal(day: String, type: String, json: org.json.JSONObject): MealPlanEntity {
        val title = json.getString("recipeTitle").trim()
        val calories = json.getInt("calories")
        val protein = json.getInt("protein")
        val carbs = json.getInt("carbs")
        val fat = json.getInt("fat")
        val ingredientsJson = json.getJSONArray("ingredients")
        require(title.isNotBlank() && title.length <= 180 && calories in 1..3000 &&
            protein in 0..500 && carbs in 0..700 && fat in 0..400 &&
            protein + carbs + fat > 0 && ingredientsJson.length() > 0) {
            "AI zwróciło niepełne dane odżywcze posiłku."
        }
        val ingredients = (0 until ingredientsJson.length()).map { index ->
            ingredientsJson.getString(index).trim().also { require(it.isNotBlank()) }
        }.joinToString("\n")
        val recipe = RecipeEntity(
            title = title, description = "Jadłospis AI • 1 porcja • wartości szacunkowe",
            ingredients = ingredients, instructions = "",
            calories = calories, protein = protein, carbs = carbs, fat = fat,
            category = type, source = "AI"
        )
        val recipeId = repository.saveImportedRecipe(recipe, emptyList())
        require(recipeId > 0L) { "Nie udało się zapisać przepisu AI." }
        return MealPlanEntity(dayOfWeek = day, mealType = type, recipeId = recipeId,
            recipeTitle = title, servings = 1f, calories = calories)
    }

    var customHtmlDocumentFetcher: (suspend (String) -> org.jsoup.nodes.Document)? = null
    var customRecipeImportAiCaller: (suspend (String) -> Result<String>)? = null
    var geminiCallsDuringRecipeImport: Int = 0

    private val _importedRecipePreview = MutableStateFlow<ImportedRecipe?>(null)
    val importedRecipePreview: StateFlow<ImportedRecipe?> = _importedRecipePreview.asStateFlow()

    private val _importFallbackPromptMode = MutableStateFlow<String?>(null)
    val importFallbackPromptMode: StateFlow<String?> = _importFallbackPromptMode.asStateFlow()

    internal data class WorkoutShare(val id: String, val link: String?, val video: Uri?)
    private val _pendingWorkoutShare = MutableStateFlow<WorkoutShare?>(null)
    internal val pendingWorkoutShare = _pendingWorkoutShare.asStateFlow()
    private val _incomingInstagramShare = MutableStateFlow<String?>(null)
    internal val incomingInstagramShare = _incomingInstagramShare.asStateFlow()

    /** Only invoked by an Android share, never by recipe OCR. Keep recipe import available. */
    internal fun handleIncomingShareText(text: String) {
        if (InstagramTreadmillImport.sourceLink(text) != null) {
            _incomingInstagramShare.value = text
        } else handleIncomingSharedRecipeText(text)
    }
    internal fun resolveInstagramShare(asWorkout: Boolean?) {
        val incoming = _incomingInstagramShare.value ?: return
        _incomingInstagramShare.value = null
        if (asWorkout == true) {
            val source = InstagramTreadmillImport.sourceLink(incoming) ?: return
            _pendingWorkoutShare.value = WorkoutShare(java.util.UUID.randomUUID().toString(), source, null)
        } else if (asWorkout == false) handleIncomingSharedRecipeText(incoming)
    }
    internal fun handleSharedWorkoutVideo(uri: Uri, text: String?) {
        if (uri.scheme != "content") return
        _pendingWorkoutShare.value = WorkoutShare(java.util.UUID.randomUUID().toString(),
            text?.let(InstagramTreadmillImport::sourceLink), uri)
    }
    internal fun consumeWorkoutShare(id: String) {
        if (_pendingWorkoutShare.value?.id == id) _pendingWorkoutShare.value = null
    }
    private val _pendingSharedRecipeText = MutableStateFlow<String?>(null)
    val pendingSharedRecipeText: StateFlow<String?> = _pendingSharedRecipeText.asStateFlow()

    fun handleIncomingSharedRecipeText(sharedText: String?) {
        val cleaned = sharedText?.trim()?.takeIf { it.isNotBlank() } ?: return
        _pendingSharedRecipeText.value = cleaned
    }

    fun consumePendingSharedRecipeText() {
        _pendingSharedRecipeText.value = null
    }

    fun clearImportFallbackMode() {
        _importFallbackPromptMode.value = null
    }

    fun cancelRecipePreview() {
        _importedRecipePreview.value = null
    }

    fun updateRecipePreview(updated: ImportedRecipe) {
        _importedRecipePreview.value = updated
    }

    private val _recipeSaveInProgress = MutableStateFlow(false)
    val recipeSaveInProgress: StateFlow<Boolean> = _recipeSaveInProgress.asStateFlow()

    fun confirmSavePreviewedRecipe(
        editedRecipe: ImportedRecipe? = null,
        onSaved: ((RecipeEntity) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (_recipeSaveInProgress.value) return
        val input = editedRecipe ?: _importedRecipePreview.value ?: return
        _recipeSaveInProgress.value = true
        viewModelScope.launch {
            try {
            val preview = enrichImportedNutrition(input)
            val cleanTitle = preview.title.trim().ifBlank { "Zaimportowany przepis" }
            val cleanServings = preview.servings?.trim()?.takeIf { it.isNotBlank() } ?: "1"
            val cleanSource = preview.source.trim().ifBlank { "Import" }
            val cleanIngredients = preview.ingredients.lines()
                .map { normalizeExtractedIngredientLine(it) }
                .filter { it.isNotBlank() }
                .joinToString("\n")
            val cleanInstructions = preview.instructions.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")

            val entity = RecipeEntity(
                title = cleanTitle,
                description = "Porcje: $cleanServings\n" +
                    (preview.totalPreparationMinutes?.takeIf { it in 0..1440 }?.let { "Czas całkowity: $it min\n" } ?: "") +
                    (if (preview.requiresInstructionsCompletion && cleanInstructions.isBlank())
                        "Przygotowanie: brak instrukcji w publicznym źródle; uzupełnij z własnego konta Cookidoo.\n" else "") + if (preview.nutritionIsEstimated) {
                    "Wartości odżywcze: uzupełnione automatycznie (tabele / AI), szacunkowe. Sprawdź ilości i etykiety produktów."
                } else if (preview.extractedWithoutAi) {
                    "Wartości odżywcze podane w źródle (niezweryfikowane niezależnie)."
                } else {
                    "Wartości odżywcze: szacunek AI / import niezweryfikowany."
                },
                ingredients = cleanIngredients,
                instructions = cleanInstructions,
                calories = preview.calories.coerceAtLeast(0),
                protein = preview.protein.coerceAtLeast(0),
                carbs = preview.carbs.coerceAtLeast(0),
                fat = preview.fat.coerceAtLeast(0),
                category = preview.providedCategory?.takeIf { RecipeCategories.canonical(it) != "Inne" }
                    ?: inferCategoryFromTitle(cleanTitle),
                source = cleanSource,
                imageUrl = preview.imageUrl
            )
            val insertedId = repository.saveImportedRecipe(entity, importedIngredients(cleanIngredients))
            _importedRecipePreview.value = null
            _importFallbackPromptMode.value = null
            onSaved?.invoke(entity.copy(id = insertedId))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ImportedNutritionException) {
                onError?.invoke(e.message ?: "Uzupełnij wartości odżywcze.")
            } catch (_: Exception) {
                onError?.invoke("Nie udało się zapisać przepisu. Sprawdź pełną nazwę, składniki i instrukcje; spróbuj ponownie.")
            } finally { _recipeSaveInProgress.value = false }
        }
    }

    private fun importedIngredients(text: String): List<RecipeIngredientEntity> =
        MealPlannerSupport.parseRecipeIngredients(text).filter { it.name.isNotBlank() }.map {
            RecipeIngredientEntity(
                recipeId = 0, foodName = it.name, quantity = it.baseQuantity ?: 0f,
                unit = it.unit, grams = if (it.unit == "g") it.baseQuantity ?: 0f else 0f,
                caloriesPer100g = -1f, proteinPer100g = -1f, carbsPer100g = -1f, fatPer100g = -1f
            )
        }

    private suspend fun fetchHtmlDocument(url: String): org.jsoup.nodes.Document {
        val customFetcher = customHtmlDocumentFetcher
        if (customFetcher != null) {
            return customFetcher(url)
        }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Jsoup.connect(url)
                .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "pl-PL,pl;q=0.9,en-US;q=0.8,en;q=0.7")
                .followRedirects(true)
                .timeout(12000)
                .get()
        }
    }


    /** One, three or seven days, exclusively from saved recipes.
     * Preserve filled slots; by default leave a slot empty rather than save a repeated dish.
     * No network calls, AI recipe creation or Health Connect writes.
     */
    fun generateAiMealPlan(day: String, allowRepeats: Boolean = LocalFourMealPlanner.DEFAULT_ALLOW_REPEATS) =
        generateLocalMealPlan(day, 1, allowRepeats)

    fun generateAiMultiDayPlan(startDay: String, days: Int, allowRepeats: Boolean = LocalFourMealPlanner.DEFAULT_ALLOW_REPEATS) =
        generateLocalMealPlan(startDay, days, allowRepeats)

    internal fun regenerateMeals(day: String, selected: List<MealPlanEntity>, allowRepeats: Boolean) {
        if (selected.isNotEmpty()) generateLocalMealPlan(day, 1, allowRepeats, selected)
    }

    private fun plannerMacroGoals(profile: UserProfileEntity?) = LocalFourMealPlanner.Macros(
        profile?.targetProtein?.coerceAtLeast(0)?.toDouble() ?: 0.0,
        profile?.targetCarbs?.coerceAtLeast(0)?.toDouble() ?: 0.0,
        profile?.targetFat?.coerceAtLeast(0)?.toDouble() ?: 0.0,
    )

    private data class LocalPlannerSnapshot(
        val target: Int,
        val macroGoals: LocalFourMealPlanner.Macros,
        val recipes: List<RecipeEntity>,
        val ingredients: List<RecipeIngredientEntity>,
        val meals: List<MealPlanEntity>,
        val paused: Set<java.time.LocalDate>,
    )

    private fun generateLocalMealPlan(
        startDay: String, days: Int, allowRepeats: Boolean, replacing: List<MealPlanEntity> = emptyList(),
    ) {
        if (days !in setOf(1, 3, 7) || _isGeneratingMealPlan.value) return
        val start = runCatching { java.time.LocalDate.parse(startDay) }.getOrNull() ?: run {
            _mealPlanError.value = "Wybierz prawidłową datę rozpoczęcia."
            return
        }
        _isGeneratingMealPlan.value = true
        _mealPlanError.value = null
        _mealPlanNotice.value = null
        mealGenerationJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try {
                val app = getApplication<Application>()
                val db = AppDatabase.getDatabase(app)
                val dao = db.dietaDao()
                val rotation = app.getSharedPreferences("FITMangoMealRotation", Context.MODE_PRIVATE)
                val firstDay = start.minusDays(7).toString()
                val throughDay = start.plusDays(days + 6L).toString()
                val input = withTimeoutOrNull(15_000L) {
                    withContext(Dispatchers.IO) {
                        val paused = DietBreak.pausedDays(dietBreaks.read(), start, days)
                        require(paused.size < days) { "Wybrane dni obejmuje przerwa od diety. Nadal możesz dodać posiłek ręcznie." }
                        val history = rotation.all.mapNotNull { (key, value) ->
                            (value as? String)?.let { key to LocalFourMealPlanner.readRotationHistory(it) }
                        }.toMap()
                        val profile = dao.profileForPlanner()
                        val target = (profile?.targetCalories ?: 2000).coerceAtLeast(1)
                        val meals = dao.mealsForPlanner(firstDay, throughDay)
                        val recipes = dao.recipesForPlanner()
                        val occupiedIds = meals.mapTo(mutableSetOf()) { it.recipeId }
                        val occupiedNames = meals.mapTo(mutableSetOf()) { RecipeCategories.normalized(it.recipeTitle) }
                        val neededIds = recipes.asSequence().filter {
                            LocalFourMealPlanner.needsStructuredIngredients(it) || it.id in occupiedIds ||
                                (occupiedNames.isNotEmpty() && RecipeCategories.normalized(it.title) in occupiedNames)
                        }.map { it.id }.toMutableSet()
                        meals.filter { it.id > 0L }.forEach { neededIds += -it.id }
                        val rows = neededIds.toList().chunked(400).flatMap { dao.plannerIngredientsByIds(it) }
                        LocalPlannerSnapshot(target, plannerMacroGoals(profile), recipes, rows, meals, paused) to history
                    }
                } ?: run {
                    _mealPlanError.value = "Nie udało się wczytać przepisów na czas. Jadłospis nie został zmieniony."
                    return@launch
                }
                val (snapshot, history) = input
                val replaceIds = replacing.mapTo(mutableSetOf()) { it.id }
                val replaceSlots = replacing.mapTo(mutableSetOf(), LocalFourMealPlanner::mealSlot).takeIf { it.isNotEmpty() }
                if (replaceSlots != null) {
                    val edited = snapshot.ingredients.filter { it.recipeId < 0 }.mapTo(mutableSetOf()) { -it.recipeId }
                    val eligible = LocalFourMealPlanner.replaceableMeals(start, snapshot.meals, edited)
                    require(eligible.containsAll(replacing) && replacing.size == replaceSlots.size) {
                        "Zaznaczone posiłki zmieniły się lub nie można ich wymienić. Otwórz wybór ponownie."
                    }
                }
                val fixedMeals = if (replaceSlots == null) snapshot.meals else snapshot.meals.filterNot { it.id in replaceIds }
                val blockedIds = replacing.mapTo(mutableSetOf()) { it.recipeId }
                val blockedTitles = replacing.mapTo(mutableSetOf()) { RecipeCategories.normalized(it.recipeTitle) }
                val candidateRecipes = if (replaceSlots == null) snapshot.recipes else snapshot.recipes.filterNot {
                    it.id in blockedIds || RecipeCategories.normalized(it.title) in blockedTitles
                }
                if (replaceSlots != null && candidateRecipes.isEmpty()) {
                    _mealPlanError.value = "Brak innych przepisów. Zachowano dotychczasowe posiłki."
                    return@launch
                }
                val (generation, usedQuickPlan, refreshedNutrition) = withContext(Dispatchers.Default) {
                    val byId = snapshot.recipes.associateBy { it.id }
                    val byRecipe = snapshot.ingredients.groupBy { it.recipeId }
                    val scope = coroutineContext
                    // Keep a viable plan before attempting optional work that can time out.
                    val quick = LocalFourMealPlanner.generateQuick(start, days, candidateRecipes, fixedMeals,
                        snapshot.target, snapshot.paused, history, allowRepeats, byRecipe,
                        checkActive = { scope.ensureActive() }, onlySlots = replaceSlots)
                    val slots = replaceSlots?.toList() ?: LocalFourMealPlanner.planningSlots(snapshot.recipes)
                    val expectedCount = (0 until days).sumOf { offset ->
                        val date = start.plusDays(offset.toLong())
                        if (date in snapshot.paused) 0 else LocalFourMealPlanner.missingSlots(date, fixedMeals, slots).size
                    }
                    val existingTotals = mutableMapOf<MealPlanEntity, Int>()
                    // On a single day take the quick result if it fills every gap
                    // and is already close to target. Otherwise attempt the fuller search.
                    val skipFullSearch = expectedCount == 0 ||
                        (days == 1 && quick.meals.size == expectedCount && quick.farFromTargetByDay.isEmpty())
                    val improved = if (skipFullSearch) null else withTimeoutOrNull(plannerSearchMillis) {
                        val searchScope = coroutineContext
                        val unitCalories = mutableMapOf<Long, Int>()
                        val startedAt = android.os.SystemClock.elapsedRealtime()
                        LocalFourMealPlanner.generateDetailed(start, days, candidateRecipes, fixedMeals,
                            snapshot.target, snapshot.paused, history, allowRepeats,
                            ingredientsByRecipe = byRecipe,
                            existingCalories = { meal ->
                                existingTotals.getOrPut(meal) {
                                    val recipe = byId[meal.recipeId] ?: snapshot.recipes.firstOrNull { it.title.equals(meal.recipeTitle, ignoreCase = true) }
                                    val relevant = recipe?.let { byRecipe[it.id] }.orEmpty() + byRecipe[-meal.id].orEmpty()
                                    IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, relevant).calories ?: 0
                                }
                            },
                            portionCalories = { recipe, servings ->
                                val onePortion = unitCalories.getOrPut(recipe.id) {
                                    LocalFourMealPlanner.caloriesForCandidate(recipe) {
                                        val preview = MealPlanEntity(dayOfWeek = startDay, mealType = "",
                                            recipeId = recipe.id, recipeTitle = recipe.title, calories = 0)
                                        IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                                            preview, recipe, byRecipe[recipe.id].orEmpty()).calories
                                    }
                                }
                                (onePortion * servings).roundToInt()
                            },
                            checkActive = { searchScope.ensureActive() },
                            canInferCalories = { hasReadyDish ->
                                android.os.SystemClock.elapsedRealtime() - startedAt < (if (hasReadyDish) 1_500L else 4_000L)
                            }, onlySlots = replaceSlots)
                    }
                    val usedQuick = improved == null || improved.meals.size < quick.meals.size
                    val original = if (usedQuick) quick else checkNotNull(improved)
                    val recipesByTitle = snapshot.recipes.associateBy { RecipeCategories.normalized(it.title) }
                    val draft = if (!snapshot.macroGoals.active || original.meals.isEmpty()) original else
                        withTimeoutOrNull(3_000L) {
                            val macroScope = coroutineContext
                            LocalFourMealPlanner.refineMacros(original, candidateRecipes, fixedMeals,
                                snapshot.target, snapshot.macroGoals,
                                existingMacros = { meal ->
                                    val recipe = byId[meal.recipeId] ?: recipesByTitle[RecipeCategories.normalized(meal.recipeTitle)]
                                    val overrides = byRecipe[-meal.id].orEmpty()
                                    if (overrides.isEmpty()) LocalFourMealPlanner.recipeMacros(recipe, meal.servings)
                                    else {
                                        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                                            meal, recipe, recipe?.let { byRecipe[it.id] }.orEmpty() + overrides)
                                        val protein = nutrition.protein
                                        val carbs = nutrition.carbs
                                        val fat = nutrition.fat
                                        if (!nutrition.isPartial && protein != null && carbs != null && fat != null)
                                            LocalFourMealPlanner.Macros(protein.toDouble(), carbs.toDouble(), fat.toDouble())
                                        else null
                                    }
                                },
                                history = history, allowRepeats = allowRepeats, structured = byRecipe,
                                checkActive = { macroScope.ensureActive() })
                        } ?: original
                    if (draft.meals.isEmpty()) Triple(draft, usedQuick, true) else {
                        // Ingredient rechecking is useful but must not discard a valid plan.
                        // Recipe totals used in the picker remain the fallback.
                        val selected = withTimeoutOrNull(plannerRefreshMillis) {
                            val refreshScope = coroutineContext
                            val selectedIds = draft.meals.map { it.recipeId }.distinct()
                            val rows = withContext(Dispatchers.IO) { dao.plannerIngredientsByIds(selectedIds) }
                                .groupBy { it.recipeId }
                            draft.meals.map { meal ->
                                refreshScope.ensureActive()
                                val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                                    meal, byId[meal.recipeId], rows[meal.recipeId].orEmpty())
                                meal.copy(calories = nutrition.calories ?: meal.calories)
                            }
                        }
                        if (selected == null) Triple(draft, usedQuick, false) else {
                            val far = draft.farFromTargetByDay.toMutableMap()
                            val savedByDate = fixedMeals.groupBy { LegacyPlanDates.knownDate(it) }
                            selected.groupBy { java.time.LocalDate.parse(it.dayOfWeek) }.forEach { (date, meals) ->
                                val total = meals.sumOf { it.calories.toLong() } + savedByDate[date].orEmpty().sumOf {
                                    (if (usedQuick) it.calories else existingTotals[it] ?: it.calories).coerceAtLeast(0).toLong()
                                }
                                if (kotlin.math.abs(total - snapshot.target) > 25) far[date] = total else far.remove(date)
                            }
                            Triple(draft.copy(meals = selected, farFromTargetByDay = far), usedQuick, true)
                        }
                    }
                }
                if (replaceSlots != null && generation.meals.map { it.mealType }.toSet() != replaceSlots) {
                    val missing = replaceSlots - generation.meals.map { it.mealType }.toSet()
                    _mealPlanError.value = "Nie znaleziono innych potraw dla: ${missing.joinToString()}. " +
                        "Dotychczasowy plan bez zmian. Zaznacz mniej dań lub sprawdź przepisy z tych kategorii."
                    return@launch
                }
                val target = snapshot.target
                if (generation.meals.isNotEmpty()) {
                    _isSavingGeneratedPlan.value = true
                    val saved = withTimeoutOrNull(8_000L) {
                        withContext(Dispatchers.IO) {
                            com.example.data.PersonalDataGate.mutex.withLock {
                                val currentlyPaused = DietBreak.pausedDays(dietBreaks.read(), start, days)
                                val ids = generation.meals.map { it.recipeId }.toSet()
                                val expected = snapshot.recipes.filter { it.id in ids }.associateBy { it.id }
                                // Adjacent days affect variety, not whether these slots can safely be written.
                                val relatedDates = start..start.plusDays(days - 1L)
                                fun relevant(meals: List<MealPlanEntity>) = meals.filter {
                                    LegacyPlanDates.knownDate(it)?.let { date -> date in relatedDates } == true
                                }.sortedBy { it.id }
                                db.withTransaction {
                                    val currentProfile = dao.profileForPlanner()
                                    require(currentlyPaused == snapshot.paused &&
                                        (currentProfile?.targetCalories ?: 2000).coerceAtLeast(1) == target &&
                                        plannerMacroGoals(currentProfile) == snapshot.macroGoals &&
                                        relevant(dao.mealsForPlanner(startDay, start.plusDays(days - 1L).toString())) == relevant(snapshot.meals) &&
                                        ids.all { id -> expected[id]?.let {
                                            LocalFourMealPlanner.sameRecipeForSave(it, dao.recipeById(id))
                                        } == true }) {
                                        "Dane jadłospisu lub przepisów zmieniły się podczas generowania. Spróbuj ponownie."
                                    }
                                    if (replaceIds.isNotEmpty()) {
                                        // Never discard a portion weight or ingredient change made while choosing replacements.
                                        require(dao.plannerIngredientsByIds(replaceIds.map { -it }).isEmpty()) {
                                            "Zaznaczony posiłek zmieniono podczas dobierania. Dotychczasowy plan bez zmian."
                                        }
                                        replacing.forEach { dao.deleteMealPlan(it) }
                                    }
                                    dao.insertMealPlans(generation.meals)
                                }
                                val updated = generation.meals.associate { meal ->
                                    val key = LocalFourMealPlanner.historyKey(java.time.LocalDate.parse(meal.dayOfWeek), meal.mealType)
                                    val old = replacing.firstOrNull { LocalFourMealPlanner.mealSlot(it) == meal.mealType }
                                    val older = old?.let { LocalFourMealPlanner.rememberRotationTitle(history[key].orEmpty(), it.recipeTitle) }
                                        ?: history[key].orEmpty()
                                    key to LocalFourMealPlanner.rememberRotationTitle(older, meal.recipeTitle)
                                }
                                val keep = (history.toList().filterNot { it.first in updated }.sortedBy { it.first }
                                    .takeLast(128 - updated.size) + updated.toList()).toMap()
                                rotation.edit().clear().apply {
                                    keep.forEach { (key, titles) -> putString(key, titles.joinToString("\n")) }
                                }.apply()
                            }
                            true
                        }
                    }
                    if (saved != true) {
                        _mealPlanError.value = "Zapis trwał za długo. Sprawdź jadłospis przed ponowieniem."
                        return@launch
                    }
                }
                val notices = mutableListOf<String>()
                if (generation.skippedRepeatsBySlot.isNotEmpty()) {
                    val slots = LocalFourMealPlanner.PLAN_SLOTS.mapNotNull { slot ->
                        generation.skippedRepeatsBySlot[slot]?.let { count -> if (count == 1) slot else "$slot × $count" }
                    }.joinToString()
                    notices += "Bez powtórek: pozostawiono puste miejsca ($slots). Możesz wybrać przepis ręcznie lub zezwolić na powtórki."
                }
                if (generation.noRecipeBySlot.isNotEmpty()) {
                    val slots = LocalFourMealPlanner.PLAN_SLOTS.filter { it in generation.noRecipeBySlot }.joinToString()
                    notices += "Nie znaleziono pełnych potraw przypisanych do: $slots. Sprawdź kategorie przepisów; pojedynczych produktów nie dodajemy."
                }
                if (generation.missingCaloriesBySlot.isNotEmpty()) {
                    val slots = LocalFourMealPlanner.PLAN_SLOTS.filter { it in generation.missingCaloriesBySlot }.joinToString()
                    notices += "Potrawy są przypisane, ale brak kalorii na porcję: $slots."
                }
                if (generation.deferredCaloriesBySlot.isNotEmpty()) {
                    notices += "Nie sprawdzono wszystkich przepisów bez zapisanych kalorii. " +
                        "Możesz uzupełnić wartości w Przepisach."
                }
                if (generation.constrainedRepeatSlots.isNotEmpty()) {
                    val slots = LocalFourMealPlanner.PLAN_SLOTS.filter { it in generation.constrainedRepeatSlots }.joinToString()
                    notices += "Powtórzono przepis ($slots), bo zabrakło pasującego dania bez powtórki."
                }
                if (generation.farFromTargetByDay.isNotEmpty()) {
                    val totals = generation.farFromTargetByDay.entries.joinToString("; ") { (date, kcal) ->
                        if (days == 1) "$kcal kcal" else "${date.dayOfMonth}.${date.monthValue}: $kcal kcal"
                    }
                    notices += "W planie: $totals przy celu $target kcal." +
                        if (usedQuickPlan) " Użyto uproszczonego doboru." else
                            " Z dostępnych potraw i porcji nie udało się zbliżyć do celu."
                }
                if (!refreshedNutrition) {
                    notices += "Zapisano z wartościami przepisów bez ponownego przeliczenia składników."
                }
                if (days == 1 && generation.meals.isNotEmpty() && snapshot.macroGoals.active) {
                    val gross = withContext(Dispatchers.Default) {
                        val recipeIds = snapshot.recipes.associateBy { it.id }
                        val recipeTitles = snapshot.recipes.associateBy { RecipeCategories.normalized(it.title) }
                        val overriddenMeals = snapshot.ingredients.filter { it.recipeId < 0 }.mapTo(mutableSetOf()) { -it.recipeId }
                        val dayMeals = fixedMeals.filter { LegacyPlanDates.knownDate(it) == start } + generation.meals
                        val known = dayMeals.mapNotNull { meal ->
                            if (meal.id in overriddenMeals) null else LocalFourMealPlanner.recipeMacros(
                                recipeIds[meal.recipeId] ?: recipeTitles[RecipeCategories.normalized(meal.recipeTitle)], meal.servings)
                        }
                        if (known.isEmpty()) null else known.fold(LocalFourMealPlanner.Macros(), LocalFourMealPlanner.Macros::plus) to
                            (known.size < dayMeals.size)
                    }
                    gross?.let { (value, partial) ->
                        val goal = snapshot.macroGoals
                        val parts = listOf("B" to (value.protein to goal.protein), "W" to (value.carbs to goal.carbs),
                            "T" to (value.fat to goal.fat)).filter { it.second.second > 0 }.joinToString(" · ") {
                            (label, values) -> "$label ${values.first.roundToInt()}/${values.second.roundToInt()} g"
                        }
                        notices += "Makro z zapisanych danych: $parts${if (partial) " (niepełne)" else ""}."
                    }
                }
                val summary = if (replaceIds.isNotEmpty()) "Wymieniono potrawy: ${generation.meals.size}. Reszta jadłospisu bez zmian." else when (generation.meals.size) {
                    0 -> if (notices.isEmpty()) "Wszystkie wybrane pory posiłków są już zaplanowane na wybrane dni."
                         else "Nie dodano żadnej potrawy."
                    1 -> "Dodano 1 potrawę do jadłospisu."
                    else -> "Dodano potrawy do jadłospisu: ${generation.meals.size}."
                }
                _mealPlanNotice.value = (listOf(summary) + notices).joinToString(" ")
                if (replaceIds.isNotEmpty()) refreshShoppingAfterProductChange(
                    "Posiłki wymieniono. Nie udało się odświeżyć listy zakupów.", affectedDay = start)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                _mealPlanError.value = e.message ?: "Nie udało się wygenerować jadłospisu z Twojej bazy przepisów."
            } finally {
                _isSavingGeneratedPlan.value = false
                _isGeneratingMealPlan.value = false
            }
        }
    }

    // Recipe Import from URL / Cookidoo / Instagram / Text via Jsoup, Schema.org JSON-LD & AI fallback
    fun importRecipeImage(context: Context, uri: Uri, onResult: (Boolean, String?) -> Unit) =
        importRecipeImages(context, listOf(uri), onResult)

    fun importRecipeImages(context: Context, uris: List<Uri>, onResult: (Boolean, String?) -> Unit) {
        if (_isLoadingAi.value || uris.isEmpty()) return
        _isLoadingAi.value = true
        viewModelScope.launch {
            var recognizedText: String? = null
            try {
                val text = RecipeImageExtractor.extractTexts(uris) { RecipeImageExtractor.extractText(context, it) }
                if (text.isBlank()) {
                    onResult(false, "Nie rozpoznano tekstu. Wybierz wyraźne zdjęcie składników i instrukcji lub wklej tekst ręcznie.")
                    return@launch
                }
                handleIncomingSharedRecipeText(text)
                // Preserve OCR text for manual correction even if extraction or Gemini fails.
                recognizedText = text
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: RecipeImageImportException) {
                onResult(false, e.message)
            } catch (_: Exception) {
                onResult(false, "Nie udało się odczytać zdjęć. Wybierz inne pliki lub wklej tekst ręcznie.")
            } finally {
                _isLoadingAi.value = false
            }
            recognizedText?.let { importRecipe("Zdjęcie OCR", it, onResult) }
        }
    }

    fun importRecipe(sourceName: String, inputData: String, onResult: (Boolean, String?) -> Unit) {
        val trimmedInput = inputData.trim()
        if (trimmedInput.isBlank()) {
            onResult(false, "Wprowadź adres URL przepisu lub wklej jego treść.")
            return
        }

        _isLoadingAi.value = true
        viewModelScope.launch {
            try {
                val inputType = classifyRecipeInput(sourceName, trimmedInput)
                when (inputType) {
                    is RecipeImportInput.InvalidUrl -> {
                        onResult(false, "Nieprawidłowy adres URL przepisu. Sprawdź poprawność linku.")
                        _isLoadingAi.value = false
                    }

                    is RecipeImportInput.InstagramUrl -> {
                        val igUri = instagramPostUriOrNull(trimmedInput)
                        if (igUri != null) {
                            val publicRecipe = try {
                                val doc = fetchHtmlDocument(igUri.toString())
                                extractPublicInstagramRecipeOrNull(doc, igUri.toString())
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (_: Exception) {
                                null
                            }
                            if (publicRecipe != null) {
                                _importedRecipePreview.value = publicRecipe.copy(source = igUri.toString())
                                _importFallbackPromptMode.value = null
                                onResult(true, null)
                                _isLoadingAi.value = false
                                return@launch
                            }
                        }
                        _importFallbackPromptMode.value = "Instagram"
                        onResult(false, RecipeImportMessages.INSTAGRAM_FALLBACK_MESSAGE)
                        _isLoadingAi.value = false
                    }

                    is RecipeImportInput.Url -> {
                        val urlString = inputType.uri.toString()
                        val isCookidoo = inputType.isCookidoo || sourceName.equals("Cookidoo", ignoreCase = true)

                        val doc = try {
                            fetchHtmlDocument(urlString)
                        } catch (e: Exception) {
                            if (isCookidoo) {
                                _importFallbackPromptMode.value = "Cookidoo"
                                onResult(false, RecipeImportMessages.COOKIDOO_FALLBACK_MESSAGE)
                            } else {
                                val errMsg = mapImportExceptionToMessage(e, isCookidoo = false, isInstagram = false)
                                onResult(false, errMsg)
                            }
                            _isLoadingAi.value = false
                            return@launch
                        }

                        if (isCookidoo) {
                            val cookidooRecipe = extractCookidooPreviewOrNull(doc, urlString)
                            if (cookidooRecipe != null) {
                                _importedRecipePreview.value = cookidooRecipe.copy(source = urlString)
                                _importFallbackPromptMode.value = null
                                onResult(true, null)
                            } else {
                                _importFallbackPromptMode.value = "Cookidoo"
                                onResult(false, RecipeImportMessages.COOKIDOO_FALLBACK_MESSAGE)
                            }
                            _isLoadingAi.value = false
                            return@launch
                        }

                        // 1. Public cooking website: Use Schema.org Recipe JSON-LD / Microdata FIRST without Gemini!
                        val directRecipe = extractRecipeFromDocumentWithoutAi(doc, sourceUrl = urlString)
                        if (directRecipe != null &&
                            directRecipe.title.isNotBlank() &&
                            directRecipe.ingredients.isNotBlank() &&
                            directRecipe.instructions.isNotBlank()
                        ) {
                            _importedRecipePreview.value = directRecipe.copy(source = urlString)
                            _importFallbackPromptMode.value = null
                            onResult(true, null)
                            _isLoadingAi.value = false
                            return@launch
                        }

                        // 2. Fallback to structured page text or Gemini ONLY when JSON-LD is missing/incomplete
                        val pageText = extractReadablePageText(doc).take(6000)
                        if (pageText.length < 30) {
                            onResult(false, RecipeImportMessages.INVALID_RECIPE_CONTENT_MESSAGE)
                            _isLoadingAi.value = false
                            return@launch
                        }

                        if (customRecipeImportAiCaller == null) {
                            val structuredPageRecipe = parseStructuredRecipeText(pageText, sourceLabel = urlString)
                            if (structuredPageRecipe != null) {
                                _importedRecipePreview.value = structuredPageRecipe.copy(source = urlString)
                                _importFallbackPromptMode.value = null
                                onResult(true, null)
                                _isLoadingAi.value = false
                                return@launch
                            }
                        }

                        val schemaJsonLd = extractSchemaRecipeJsonLd(doc)
                        val prompt = buildWebsiteGeminiExtractPrompt(schemaJsonLd, pageText)
                        callGeminiForRecipePreview(prompt, sourceLabel = urlString, sourceText = pageText, onResult = onResult)
                    }

                    is RecipeImportInput.Text -> {
                        val textValue = inputType.value.trim()
                        val resolvedSourceLabel = when {
                            _importFallbackPromptMode.value == "Cookidoo" || sourceName.equals("Cookidoo", ignoreCase = true) -> "Cookidoo"
                            _importFallbackPromptMode.value == "Instagram" || sourceName.equals("Instagram", ignoreCase = true) -> "Instagram"
                            sourceName.equals("Website", ignoreCase = true) -> "Wklejony przepis"
                            else -> sourceName.ifBlank { "Wklejony przepis" }
                        }

                        // If a custom AI caller is injected (e.g., to test Gemini quota exhaustion on pasted text), invoke it first
                        if (customRecipeImportAiCaller != null) {
                            val prompt = buildPastedTextGeminiPrompt(textValue)
                            callGeminiForRecipePreview(prompt, sourceLabel = resolvedSourceLabel, sourceText = textValue, onResult = onResult)
                            return@launch
                        }

                        // Otherwise, try deterministic structured recipe parsing first (never fabricates missing fields)
                        val structuredFromText = parseStructuredRecipeText(textValue, sourceLabel = resolvedSourceLabel)
                        if (structuredFromText != null) {
                            _importedRecipePreview.value = structuredFromText
                            _importFallbackPromptMode.value = null
                            onResult(true, null)
                            _isLoadingAi.value = false
                            return@launch
                        }

                        val longInstagramCaption = resolvedSourceLabel == "Instagram" && textValue.length >= 100
                        if (textValue.length < 25 || (textValue.lines().count { it.isNotBlank() } < 2 && !longInstagramCaption)) {
                            onResult(false, RecipeImportMessages.INVALID_RECIPE_CONTENT_MESSAGE)
                            _isLoadingAi.value = false
                            return@launch
                        }

                        val prompt = buildPastedTextGeminiPrompt(textValue)
                        callGeminiForRecipePreview(prompt, sourceLabel = resolvedSourceLabel, sourceText = textValue, onResult = onResult)
                    }
                }
            } catch (e: Exception) {
                val errMsg = mapImportExceptionToMessage(e)
                onResult(false, errMsg)
                _isLoadingAi.value = false
            }
        }
    }

    private fun buildWebsiteGeminiExtractPrompt(schemaJsonLd: String?, pageText: String): String {
        val sourceContent = schemaJsonLd ?: pageText
        return """
        Wyodrębnij przepis kulinarny z poniższej treści strony i zwróć WYŁĄCZNIE poprawny obiekt JSON (bez znaczników markdown).
        WAŻNE: Nie wymyślaj brakujących składników ani instrukcji przygotowania. Jeśli w tekście nie ma pełnego przepisu, zwróć pusty obiekt {}.
        Wymagane pola JSON:
        - "title": nazwa przepisu (string)
        - "servings": liczba porcji (string, np. "2")
        - "ingredients": tablica składników z ilościami i jednostkami (array of strings)
        - "instructions": tablica kroków przygotowania (array of strings)
        - "calories": kalorie NA JEDNĄ PORCJĘ jeśli podano, w przeciwnym razie 0 (int)
        - "protein": białko w gramach jeśli podano, w przeciwnym razie 0 (int)
        - "carbs": węglowodany w gramach jeśli podano, w przeciwnym razie 0 (int)
        - "fat": tłuszcz w gramach jeśli podano, w przeciwnym razie 0 (int)

        Treść źródłowa:
        $sourceContent
        """.trimIndent()
    }

    private fun buildPastedTextGeminiPrompt(textValue: String): String {
        return """
        Przekształć poniższy wklejony tekst przepisu (np. z Cookidoo lub opisu z Instagrama) w ustrukturyzowany obiekt JSON w języku polskim.
        Zwróć WYŁĄCZNIE poprawny obiekt JSON bez znaczników markdown.
        ZASADA KRYTYCZNA: NIGDY nie wymyślaj brakujących składników, gramatur ani kroków przygotowania. Wykorzystaj wyłącznie informacje obecne w tekście. Jeśli tekst nie zawiera składników lub instrukcji, zwróć {}.
        Wymagane pola JSON:
        - "title": nazwa przepisu (string)
        - "servings": liczba porcji całego przepisu (string). Odczytaj ją dokładnie ze źródła; np. "Składniki na 3 porcje" oznacza servings="3". Nie ustawiaj 1, jeśli źródło podaje inną liczbę.
        - "ingredients": tablica składników z ilościami i jednostkami (array of strings)
        - "instructions": tablica kroków przygotowania (array of strings)
        - "calories": kalorie NA JEDNĄ PORCJĘ jeśli podano w tekście, w przeciwnym razie 0 (int)
        - "protein": białko w gramach jeśli podano w tekście, w przeciwnym razie 0 (int)
        - "carbs": węglowodany w gramach jeśli podano w tekście, w przeciwnym razie 0 (int)
        - "fat": tłuszcz w gramach jeśli podano w tekście, w przeciwnym razie 0 (int)

        Koniecznie odczytaj oznaczenia B/białko/protein, W/węglowodany/carbs, T/tłuszcz/fat i kcal, również z końca opisu, hashtagów lub tekstu po OCR.
        Wartości makro również dotyczą jednej porcji. Jeżeli źródło podaje wartości całego przepisu i liczbę porcji, podziel wartości przez liczbę porcji.
        Nie szacuj brakujących wartości: wpisz 0 i pozwól użytkownikowi uzupełnić dane w podglądzie.

        Wklejony tekst:
        $textValue
        """.trimIndent()
    }

    private suspend fun enrichImportedNutrition(preview: ImportedRecipe): ImportedRecipe {
        if (!ImportedNutritionSupport.needsEnrichment(preview)) return preview
        val local = ImportedNutritionSupport.fromLocalIngredients(preview)
        if (local != null) return ImportedNutritionSupport.merge(preview, local)
        val prompt = """
            Uzupełnij brakujące kalorie i makro B/W/T NA JEDNĄ PORCJĘ. Są to szacunki, nie pomiary.
            Składniki poniżej dotyczą całego przepisu; podziel obliczone wartości przez liczbę porcji.
            Nie zmieniaj przepisu. Nie zgaduj brakujących ilości ani liczby porcji. Jeżeli nie możesz
            obliczyć wartości z podanych ilości, zwróć calories: 0. Zero dla makro oznacza rzeczywiste zero.
            Zwróć tylko JSON: title, servings, ingredients, instructions, calories, protein, carbs, fat.
            Nazwa: ${preview.title}
            Porcje: ${preview.servings ?: "1"}
            Składniki: ${preview.ingredients}
            Przygotowanie: ${preview.instructions}
        """.trimIndent()
        val response = customRecipeImportAiCaller?.invoke(prompt)
            ?: com.example.ai.GeminiRequestManager.callGeminiCached(prompt, repository)
        val estimated = response.getOrNull()?.let {
            try { parseImportedRecipe(it, preview.source) } catch (_: Exception) { null }
        }
        if (estimated != null && ImportedNutritionSupport.hasUsableNutrition(estimated)) {
            return ImportedNutritionSupport.merge(preview, estimated)
        }
        // Preserve valid source data for naturally zero nutrients when AI is unavailable.
        if (ImportedNutritionSupport.hasUsableNutrition(preview)) return preview
        throw ImportedNutritionException("Nie zapisano „${preview.title}”: nie udało się uzupełnić kalorii i makro. Sprawdź gramaturę i liczbę porcji oraz klucz Gemini w Profilu, albo wpisz wartości w edycji podglądu. " +
            (response.exceptionOrNull()?.let { mapImportExceptionToMessage(it) } ?: ""))
    }

    fun estimateImportedNutrition(preview: ImportedRecipe, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                _importedRecipePreview.value = enrichImportedNutrition(preview)
                onResult(true, null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(false, e.message ?: "Nie udało się uzupełnić wartości odżywczych.") }
        }
    }

    private suspend fun callGeminiForRecipePreview(
        prompt: String,
        sourceLabel: String,
        sourceText: String? = null,
        onResult: (Boolean, String?) -> Unit
    ) {
        geminiCallsDuringRecipeImport++
        val customCaller = customRecipeImportAiCaller
        val aiResult = if (customCaller != null) {
            customCaller(prompt)
        } else {
            com.example.ai.GeminiRequestManager.callGeminiCached(prompt, repository)
        }
        aiResult.fold(
            onSuccess = { responseText ->
                try {
                    val imported = parseImportedRecipe(responseText, sourceUrlOrLabel = sourceLabel)
                    // Source text is authoritative for an explicitly stated yield (e.g. "Składniki na 3 porcje").
                    // Gemini sometimes defaults servings to 1 even when the caption clearly states otherwise.
                    val sourceServings = sourceText?.let(::extractExplicitRecipeServings)
                    val corrected = if (sourceServings != null) imported.copy(servings = sourceServings) else imported
                    _importedRecipePreview.value = corrected
                    _importFallbackPromptMode.value = null
                    onResult(true, null)
                } catch (e: Exception) {
                    val errMsg = mapImportExceptionToMessage(e)
                    onResult(false, errMsg)
                }
            },
            onFailure = { err ->
                val errMsg = mapImportExceptionToMessage(err)
                onResult(false, errMsg)
            }
        )
        _isLoadingAi.value = false
    }

    // Real PDF Import & Extraction using pdfbox-android with OCR check
    fun importPdf(context: Context, uri: Uri, fileName: String, onResult: (Boolean, String?) -> Unit) {
        _isLoadingAi.value = true
        viewModelScope.launch {
            try {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Ignored
                }

                PDFBoxResourceLoader.init(context)
                val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
                if (inputStream == null) {
                    onResult(false, "Nie udało się odczytać pliku PDF.")
                    _isLoadingAi.value = false
                    return@launch
                }

                inputStream.close()
                val extractedText = HybridPdfTextReader.extract(context, uri)

                if (!PdfRecipeExtractor.hasExtractablePdfText(extractedText)) {
                    onResult(false, "Nie udało się odczytać tekstu z tego PDF. Nie znaleziono czytelnego tekstu nawet po rozpoznawaniu OCR.")
                    _isLoadingAi.value = false
                    return@launch
                }

                val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                repository.insertDocument(DocumentEntity(
                    title = fileName,
                    uriString = uri.toString(),
                    extractedText = extractedText,
                    dateAdded = dateStr,
                    aiAnalysisResult = ""
                ))
                onResult(true, null)
            } catch (e: Exception) {
                onResult(false, "Błąd odczytu PDF: ${e.localizedMessage}")
            } finally {
                _isLoadingAi.value = false
            }
        }
    }

    // Trial mode: analyze page images using Gemini Vision, without saving to Room.
    fun previewPdfWithVision(context: Context, document: DocumentEntity,
                             onResult: (List<ParsedRecipe>, String?) -> Unit) {
        _isLoadingAi.value = true
        viewModelScope.launch {
            try {
                val result = PdfVisionPreview.firstThree(context, Uri.parse(document.uriString))
                result.fold(
                    onSuccess = { recipes -> onResult(recipes, null) },
                    onFailure = { error -> onResult(emptyList(),
                        "Podgląd Vision: ${error.localizedMessage ?: "Nie udało się odczytać stron."}") }
                )
            } finally { _isLoadingAi.value = false }
        }
    }

    // Parse recipes from PDF text with boundary-aware chunking, sequential processing, structured JSON, repair, & smart deduplication
    fun parsePdfRecipes(document: DocumentEntity, resume: Boolean = false, onResult: (List<ParsedRecipe>, String?) -> Unit) {
        val currentState = _pdfAnalysisStates.value[document.id]
        if (currentState is PdfAnalysisState.Analyzing || currentState is PdfAnalysisState.Extracting) {
            // Guard duplicate analysis coroutines
            return
        }

        _isLoadingAi.value = true
        _pdfAnalysisStates.value = _pdfAnalysisStates.value + (document.id to PdfAnalysisState.Extracting)

        viewModelScope.launch {
            try {
                val text = document.extractedText
                if (!PdfRecipeExtractor.hasExtractablePdfText(text)) {
                    _isLoadingAi.value = false
                    _pdfAnalysisStates.value = _pdfAnalysisStates.value + (document.id to PdfAnalysisState.Failed("Pusty lub zbyt krótki tekst."))
                    onResult(emptyList(), "Nie udało się odczytać tekstu z tego PDF. Dokument może być skanem i wymaga OCR.")
                    return@launch
                }

                // Multi-page cookbooks may have only some recipes readable locally.
                // Keep those results, but continue the full analysis instead of
                // incorrectly marking the entire book as completed.
                val localRecipes = if (resume) emptyList() else
                    PdfRecipeExtractor.extractPageSpanningRecipes(text, document.title)
                val cachedChunks = if (resume) _pdfChunksCache.value[document.id] else null
                val chunks = if (!cachedChunks.isNullOrEmpty()) {
                    cachedChunks
                } else {
                    PdfRecipeExtractor.createPdfChunks(
                        fullText = text,
                        config = PdfChunkConfig.forModelContext("gemini-3.5-flash")
                    ).also { generated ->
                        _pdfChunksCache.value = _pdfChunksCache.value + (document.id to generated)
                    }
                }

                val startChunk = if (resume) (_pdfNextChunkIndex.value[document.id] ?: 0) else 0
                val initialRaw = if (resume) (_pdfRawFoundRecipes.value[document.id] ?: emptyList()) else localRecipes
                val initialCounts = if (resume) (_pdfChunkRecipeCounts.value[document.id] ?: emptyMap()) else emptyMap()

                if (!resume) {
                    _pdfNextChunkIndex.value = _pdfNextChunkIndex.value + (document.id to 0)
                    _pdfFoundRecipes.value = _pdfFoundRecipes.value + (document.id to localRecipes)
                    _pdfRawFoundRecipes.value = _pdfRawFoundRecipes.value + (document.id to localRecipes)
                    _pdfChunkRecipeCounts.value = _pdfChunkRecipeCounts.value + (document.id to emptyMap())
                }

                val outcome = PdfRecipeExtractor.executePdfRecipeExtraction(
                    documentTitle = document.title,
                    chunks = chunks,
                    startChunkIndex = startChunk,
                    initialRawRecipes = initialRaw,
                    initialPerChunkCounts = initialCounts,
                    chunkCall = { prompt ->
                        com.example.ai.GeminiRequestManager.callGeminiPdfChunkCached(
                            prompt = prompt,
                            repository = repository,
                            isValidResponse = { resp ->
                                PdfRecipeExtractor.tryParseStructuredRecipesJson(resp) != null
                            }
                        )
                    },
                    repairCall = { repairPrompt ->
                        com.example.ai.GeminiRequestManager.callGeminiPdfChunkCached(
                            prompt = repairPrompt,
                            repository = repository,
                            isValidResponse = { resp ->
                                PdfRecipeExtractor.tryParseStructuredRecipesJson(resp) != null
                            }
                        )
                    },
                    onProgress = { currentOneBased, total, foundCount, partialDeduplicated, partialRaw, nextChunkIdx, perChunkCounts ->
                        _pdfNextChunkIndex.value = _pdfNextChunkIndex.value + (document.id to nextChunkIdx)
                        _pdfFoundRecipes.value = _pdfFoundRecipes.value + (document.id to partialDeduplicated)
                        _pdfRawFoundRecipes.value = _pdfRawFoundRecipes.value + (document.id to partialRaw)
                        _pdfChunkRecipeCounts.value = _pdfChunkRecipeCounts.value + (document.id to perChunkCounts)
                        _pdfAnalysisStates.value = _pdfAnalysisStates.value + (
                            document.id to PdfAnalysisState.Analyzing(
                                current = currentOneBased,
                                total = total,
                                foundCount = foundCount
                            )
                        )
                    }
                )

                val distinctRecipes = outcome.deduplicatedRecipes
                _pdfFoundRecipes.value = _pdfFoundRecipes.value + (document.id to distinctRecipes)
                _pdfRawFoundRecipes.value = _pdfRawFoundRecipes.value + (document.id to outcome.recipesBeforeDeduplication)
                _pdfChunkRecipeCounts.value = _pdfChunkRecipeCounts.value + (document.id to outcome.perChunkCounts)
                _isLoadingAi.value = false

                if (!outcome.completedAllChunks) {
                    _pdfNextChunkIndex.value = _pdfNextChunkIndex.value + (document.id to outcome.nextChunkIndex)
                    val stoppedAtOneBased = (outcome.nextChunkIndex + 1).coerceAtMost(outcome.totalChunks)
                    if (outcome.rateLimitedOrPaused) {
                        _pdfAnalysisStates.value = _pdfAnalysisStates.value + (
                            document.id to PdfAnalysisState.RateLimited(
                                current = stoppedAtOneBased,
                                total = outcome.totalChunks,
                                foundCount = distinctRecipes.size
                            )
                        )
                        val summary = "Wstrzymano analizę (część $stoppedAtOneBased/${outcome.totalChunks}). Znaleziono dotąd: ${distinctRecipes.size} przepisów."
                        repository.updateDocument(document.copy(aiAnalysisResult = summary))
                        onResult(
                            distinctRecipes,
                            "Limit AI został osiągnięty (część $stoppedAtOneBased/${outcome.totalChunks}). Znaleziono dotąd: ${distinctRecipes.size} przepisów. Możesz kliknąć „Kontynuuj analizę”, aby dokończyć."
                        )
                    } else {
                        val errMsg = outcome.errorMessage ?: "Błąd analizy AI."
                        _pdfAnalysisStates.value = _pdfAnalysisStates.value + (
                            document.id to PdfAnalysisState.Failed(
                                error = errMsg,
                                foundCount = distinctRecipes.size
                            )
                        )
                        onResult(
                            distinctRecipes,
                            "Błąd AI: $errMsg. ${if (distinctRecipes.isNotEmpty()) "Zachowano znalezione dotąd przepisy (${distinctRecipes.size})." else ""}"
                        )
                    }
                } else {
                    _pdfNextChunkIndex.value = _pdfNextChunkIndex.value + (document.id to 0)
                    _pdfAnalysisStates.value = _pdfAnalysisStates.value + (
                        document.id to PdfAnalysisState.Completed(distinctRecipes.size)
                    )
                    val summary = outcome.toReviewReport().summary()
                    repository.updateDocument(document.copy(aiAnalysisResult = summary))
                    if (distinctRecipes.isEmpty()) {
                        onResult(emptyList(), "Nie znaleziono przepisów w tym dokumencie.")
                    } else {
                        onResult(distinctRecipes, null)
                    }
                }
            } catch (e: Exception) {
                _isLoadingAi.value = false
                val savedSoFar = _pdfFoundRecipes.value[document.id].orEmpty()
                _pdfAnalysisStates.value = _pdfAnalysisStates.value + (
                    document.id to PdfAnalysisState.Failed(
                        error = e.localizedMessage ?: "Wystąpił nieoczekiwany błąd.",
                        foundCount = savedSoFar.size
                    )
                )
                onResult(savedSoFar, "Wystąpił błąd podczas analizy: ${e.localizedMessage}")
            }
        }
    }

    fun saveParsedRecipesToRoom(recipesToSave: List<ParsedRecipe>, onResult: ((String?) -> Unit)? = null) {
        viewModelScope.launch {
            try {
            for (input in recipesToSave) {
                val nutrition = enrichImportedNutrition(ImportedRecipe(input.title, input.servings, input.ingredients,
                    input.instructions, input.calories, input.protein, input.carbs, input.fat, input.source))
                val r = input.copy(calories = nutrition.calories, protein = nutrition.protein, carbs = nutrition.carbs, fat = nutrition.fat)
                val resolvedSource = r.source.trim().ifBlank { "PDF" }
                repository.saveImportedRecipe(RecipeEntity(
                    title = r.title.trim(),
                    description = "Porcje: ${r.servings.ifBlank { "1" }} (Źródło: $resolvedSource)\nWartości odżywcze: import / szacunek AI niezweryfikowany.",
                    ingredients = r.ingredients,
                    instructions = r.instructions,
                    calories = r.calories,
                    protein = r.protein,
                    carbs = r.carbs,
                    fat = r.fat,
                    category = inferCategoryFromTitle(r.title),
                    source = resolvedSource
                ), importedIngredients(r.ingredients))
            }
            onResult?.invoke(null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ImportedNutritionException) {
                onResult?.invoke((e.message ?: "Brak wartości odżywczych.") + " Wcześniejsze przepisy z tej partii zostały zachowane; ponowny zapis nie zdubluje ich.")
            } catch (_: Exception) {
                onResult?.invoke("Nie udało się zapisać wszystkich przepisów. Ponów zapis; zapisane pozycje nie zostaną zdublowane.")
            }
        }
    }

    private fun inferCategoryFromTitle(title: String): String {
        val lower = title.lowercase(Locale.forLanguageTag("pl-PL"))
        return when {
            lower.contains("owsiank") || lower.contains("omlet") || lower.contains("jajecznic") ||
                lower.contains("śniadan") || lower.contains("kanapk") || lower.contains("placusz") ||
                lower.contains("naleśnik") || lower.contains("szakszuk") || lower.contains("tost") -> "Śniadanie"
            lower.contains("koktajl") || lower.contains("smoothie") || lower.contains("deser") ||
                lower.contains("baton") || lower.contains("przekąsk") || lower.contains("budyń") -> "Przekąska"
            lower.contains("sałatk") || lower.contains("kolacj") || lower.contains("twaroż") ||
                lower.contains("zupa krem") -> "Kolacja"
            else -> "Obiad"
        }
    }

    // Analyze PDF with Gemini AI (fallback analysis or chat-like answer)
    fun analyzePdfWithAi(document: DocumentEntity, onComplete: (String) -> Unit) {
        _isLoadingAi.value = true
        viewModelScope.launch {
            val prompt = "Answer questions or summarize recommendations about this PDF document text:\n\n${document.extractedText.take(4000)}"
            val result = callGemini(prompt)
            result.fold(
                onSuccess = { analysis ->
                    repository.updateDocument(document.copy(aiAnalysisResult = analysis))
                    _isLoadingAi.value = false
                    onComplete(analysis)
                },
                onFailure = { err ->
                    _isLoadingAi.value = false
                    onComplete(err.localizedMessage ?: "Błąd AI")
                }
            )
        }
    }

    fun deleteDocument(document: DocumentEntity) {
        viewModelScope.launch {
            repository.deleteDocument(document)
        }
    }

    fun assignLegacyPlanWeek(ids: List<Long>, week: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock { repository.assignLegacyPlanWeek(ids, week) }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się przypisać tygodnia.") }
        }
    }

    fun addMealPlan(dayOfWeek: String, mealType: String, recipe: RecipeEntity, servings: Float, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val normalizedDay = try {
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    require(servings.isFinite() && servings > 0 && servings <= 1000)
                    val safeServings = servings
                    val day = MealPlannerSupport.normalizeDayOfWeek(dayOfWeek)
                    val type = MealPlannerSupport.normalizeMealType(mealType)
                    val meal = LegacyPlanDates.newEntry(MealPlanEntity(
                        dayOfWeek = day, mealType = type, recipeId = recipe.id,
                        recipeTitle = recipe.title, servings = safeServings,
                        calories = if (recipe.calories > 0) (recipe.calories * safeServings).roundToInt() else 0,
                    ))
                    check(repository.insertFreshRecipeMeal(meal) > 0L) { "Nie udało się dodać posiłku." }
                    meal.dayOfWeek
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                onResult(false, "Nie udało się dodać posiłku.")
                return@launch
            }
            _mealUndoMessage.value = null
            // The sheet is waiting for the committed meal, not for optional shopping projections.
            onResult(true, null)
            refreshShoppingAfterProductChange(
                "Danie zapisano. Nie udało się odświeżyć listy zakupów.",
                affectedDay = MealPlannerSupport.parsePlanDate(normalizedDay),
            )
        }
    }

    internal fun saveTrainingWeekMeals(week: TrainingWeekMeals.Week, onResult: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val saved = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.data.PersonalDataGate.mutex.withLock {
                        val plans = SportsSupport.read(getApplication<Application>()).plans.groupBy { it.date }
                        val closed = healthConnect.weeklyEnergy.confirmations.value.map { it.date }.toSet()
                        val breaks = dietBreaks.read()
                        val proposals = week.days.filter { day ->
                            breaks.none { day.date in it } && day.date.toString() !in closed && day.plans == plans[day.date.toString()].orEmpty()
                        }.flatMap { day ->
                            day.suggestions.map {
                                MealPlanEntity(dayOfWeek = day.date.toString(), mealType = it.slot,
                                    recipeId = it.recipe.id, recipeTitle = it.recipe.title, calories = it.recipe.calories)
                            }
                        }
                        if (proposals.isEmpty()) 0 else repository.insertTrainingWeekMeals(proposals)
                    }
                }
                val expected = week.days.sumOf { it.suggestions.size }
                onResult(when {
                    saved == 0 -> "Nie dodano posiłków. Sprawdź aktualne propozycje."
                    saved < expected -> "Dodano: $saved z $expected. Pominięto nieaktualne propozycje lub zajęte pory."
                    else -> "Posiłki dodane: $saved. Wcześniejsze wpisy pozostały bez zmian."
                })
                if (saved > 0) refreshShoppingAfterProductChange(
                    "Posiłki zapisano. Nie udało się odświeżyć listy zakupów.", affectedDay = week.monday)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("Nie udało się dodać propozycji. Spróbuj ponownie.") }
        }
    }

    fun saveGeneratedWeek(days: List<GeneratedDay>, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                require(days.isNotEmpty() && days.size <= 7) { "Brak propozycji do zapisania." }
                recipeEditMutex.withLock {
                    val existing = repository.allMealPlans.first()
                    val dayNames = MealPlannerSupport.WEEK_DAYS
                    require(days.all { it.dayIndex in 0..6 && it.suggestions.size <= 6 })
                    require(days.all { day -> existing.none { it.dayOfWeek == dayNames[day.dayIndex].canonicalName } }) {
                        "W jadłospisie są już posiłki. Aby uniknąć duplikatów, zapisz plan tylko w pustym tygodniu."
                    }
                    val currentRecipes = repository.allRecipes.first().associateBy { it.id }
                    val pending = days.flatMap { day ->
                        day.suggestions.mapIndexed { slot, suggestion ->
                            val recipe = currentRecipes[suggestion.recipe.id]
                                ?: error("Jeden z przepisów został usunięty.")
                            val categories = listOf("Śniadanie", "Drugie śniadanie", "Obiad", "Podwieczorek", "Kolacja", "Przekąska")
                            MealPlanEntity(dayOfWeek = dayNames[day.dayIndex].canonicalName,
                                mealType = MealPlannerSupport.normalizeMealType(categories[slot]),
                                recipeId = recipe.id, recipeTitle = recipe.title,
                                servings = suggestion.servings,
                                calories = (recipe.calories * suggestion.servings).roundToInt())
                        }
                    }
                    AppDatabase.getDatabase(getApplication<Application>()).withTransaction {
                        pending.forEach { repository.insertMealPlan(it) }
                    }
                    rebuildShoppingListInternal()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać jadłospisu.") }
        }
    }

    fun addSuggestedMeal(recipeId: Long, servings: Float, type: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock {
                    require(servings.isFinite() && servings > 0 && servings <= 2)
                    require(MealPlannerSupport.MEAL_CATEGORIES.any { it.canonicalName == type })
                    val recipe = repository.allRecipes.first().find { it.id == recipeId } ?: error("Przepis został usunięty.")
                    val today = java.time.LocalDate.now()
                    val day = MealPlannerSupport.WEEK_DAYS[today.dayOfWeek.value - 1].canonicalName
                    repository.insertMealPlan(MealPlanEntity(dayOfWeek = day, mealType = type, recipeId = recipe.id,
                        recipeTitle = recipe.title, servings = servings, calories = (recipe.calories * servings).roundToInt()))
                    rebuildShoppingListInternal()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się dodać posiłku.") }
        }
    }

    fun copyMeals(ids: List<Long>, day: String, type: String? = null, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                require(MealPlannerSupport.isPlanDay(day))
                require(type == null || MealPlannerSupport.MEAL_CATEGORIES.any { it.canonicalName == type })
                val destination = MealPlannerSupport.dateForDay(day) ?: error("Wybierz poprawny dzień.")
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    recipeEditMutex.withLock {
                        com.example.data.PersonalDataGate.mutex.withLock {
                            repository.copyMeals(ids, destination.toString(), type)
                        }
                    }
                }
                _mealUndoMessage.value = if (ids.distinct().size == 1)
                    "Skopiowano posiłek: ${MealPlannerSupport.planDateLabel(destination.toString())}."
                else "Skopiowano posiłki: ${MealPlannerSupport.planDateLabel(destination.toString())}."
                onResult(null)
                refreshShoppingAfterProductChange(
                    "Posiłki skopiowano. Nie udało się odświeżyć listy zakupów.",
                    affectedDay = destination,
                )
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się skopiować posiłku.") }
        }
    }

    internal fun repeatRecentMeal(
        suggestion: RecentMealRepeat,
        today: java.time.LocalDate,
        servings: Float,
        onResult: (String?) -> Unit
    ) {
        viewModelScope.launch {
            val failure = try {
                recipeEditMutex.withLock {
                    require(today == java.time.LocalDate.now()) { "Zmienił się dzień. Otwórz propozycję ponownie." }
                    val recipe = repository.allRecipes.first().find { it.id == suggestion.meal.recipeId }
                        ?: error("Tego przepisu nie ma już w bazie.")
                    val meals = repository.allMealPlans.first()
                    val current = RecentMealRepeatSupport.suggestions(meals, setOf(recipe.id), today)
                        .firstOrNull { it == suggestion }
                        ?: error("Posiłek lub dzisiejszy plan się zmienił. Sprawdź propozycje ponownie.")
                    val ingredients = repository.allRecipeIngredients.first()
                    val entry = withContext(kotlinx.coroutines.Dispatchers.Default) {
                        RecentMealRepeatSupport.entry(current, recipe, ingredients, today, servings)
                    }
                    repository.insertSavedMeals(listOf(entry))
                }
                null
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { e.message ?: "Nie udało się powtórzyć posiłku." }
            onResult(failure)
            if (failure == null) viewModelScope.launch {
                try { rebuildShoppingListInternal() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { _mealUndoMessage.value = "Posiłek zapisano. Nie udało się odświeżyć listy zakupów." }
            }
        }
    }

    private val _savedMealSets = MutableStateFlow(MealConvenienceSupport.read(getApplication()))
    val savedMealSets: StateFlow<List<SavedMealSet>> = _savedMealSets.asStateFlow()

    fun refreshSavedMealSets() { _savedMealSets.value = MealConvenienceSupport.read(getApplication()) }
    fun saveMealSet(name: String, ids: List<Long>, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock {
                    val meals = repository.allMealPlans.first()
                    val selected = ids.distinct().map { id -> meals.find { it.id == id } ?: error("Posiłek został usunięty.") }
                    val set = MealConvenienceSupport.snapshot(name, selected, repository.allRecipeIngredients.first())
                    MealConvenienceSupport.write(getApplication(), _savedMealSets.value + set)
                    refreshSavedMealSets()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać zestawu.") }
        }
    }
    fun deleteMealSet(id: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock {
                    MealConvenienceSupport.write(getApplication(), _savedMealSets.value.filter { it.id != id }); refreshSavedMealSets()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się usunąć zestawu.") }
        }
    }
    fun applyMealSet(id: String, day: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock {
                    require(MealPlannerSupport.isPlanDay(day))
                    val set = _savedMealSets.value.find { it.id == id } ?: error("Zestaw został usunięty.")
                    val recipes = repository.allRecipes.first()
                    require(set.entries.all { entry -> recipes.any { it.id == entry.meal.recipeId } }) { "Przepis z zestawu został usunięty. Zapisz zestaw ponownie." }
                    val allIngredients = repository.allRecipeIngredients.first()
                    val currentEntries = set.entries.map { entry ->
                        val recipe = recipes.first { it.id == entry.meal.recipeId }
                        val temporary = entry.meal.copy(id = Long.MAX_VALUE)
                        val current = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(temporary, recipe,
                            allIngredients.filter { it.recipeId >= 0 } + entry.overrides.map { it.copy(recipeId = -Long.MAX_VALUE) })
                        entry.copy(meal = entry.meal.copy(calories = current.calories ?: 0))
                    }
                    repository.insertSavedMeals(currentEntries, day); rebuildShoppingListInternal()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się dodać zestawu.") }
        }
    }
    fun planPortionBatch(mealId: Long, prepared: Float, assignments: List<PortionMealAssignment>, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                MealQueueSupport.validatePortions(prepared, assignments)
                recipeEditMutex.withLock {
                    val meal = repository.allMealPlans.first().find { it.id == mealId } ?: error("Posiłek został usunięty.")
                    val recipe = repository.allRecipes.first().find { it.id == meal.recipeId } ?: error("Przepis został usunięty.")
                    val ingredients = repository.allRecipeIngredients.first()
                    val overrides = ingredients.filter { it.recipeId == -meal.id && it.foodName != MealConvenienceSupport.BATCH_WEIGHT }
                    val entries = assignments.map { row ->
                        val servings = MealPlannerSupport.safeServings(meal.servings) * row.portions
                        require(servings.isFinite() && servings <= 1000) { "Zbyt duża liczba porcji." }
                        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal.copy(servings = servings), recipe, ingredients)
                        SavedMealEntry(QuickUseSupport.freshCopy(meal, row.date, meal.mealType).copy(servings = servings, calories = nutrition.calories ?: 0), overrides)
                    }
                    repository.insertSavedMeals(entries)
                    rebuildShoppingListInternal()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zaplanować porcji.") }
        }
    }

    fun planCookedBatch(mealId: Long, total: Float, portions: Float, assignments: List<BatchMealPortion>, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val servings = MealConvenienceSupport.batchServings(total, portions, assignments)
                recipeEditMutex.withLock {
                    val meal = repository.allMealPlans.first().find { it.id == mealId } ?: error("Posiłek został usunięty.")
                    val recipe = repository.allRecipes.first().find { it.id == meal.recipeId } ?: error("Przepis został usunięty.")
                    val ingredients = repository.allRecipeIngredients.first()
                    val entries = assignments.mapIndexed { index, row ->
                        val copy = QuickUseSupport.freshCopy(meal, row.day, meal.mealType).copy(servings = servings[index],
                            recipeTitle = recipe.title)
                        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal.copy(servings = servings[index]), recipe, ingredients)
                        SavedMealEntry(copy.copy(calories = nutrition.calories ?: 0),
                            ingredients.filter { it.recipeId == -meal.id && it.foodName != MealConvenienceSupport.BATCH_WEIGHT } +
                                RecipeIngredientEntity(recipeId = -meal.id, foodName = MealConvenienceSupport.BATCH_WEIGHT,
                                    quantity = total / portions, grams = total / portions, caloriesPer100g = -1f,
                                    proteinPer100g = -1f, carbsPer100g = -1f, fatPer100g = -1f))
                    }
                    repository.insertSavedMeals(entries); rebuildShoppingListInternal()
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się podzielić dania.") }
        }
    }

    fun saveOwnProduct(product: SubstituteCandidate, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val recipe = QuickUseSupport.productRecipe(product)
                recipeEditMutex.withLock {
                    repository.saveImportedRecipe(recipe, listOf(ScannedProductMealSupport.ingredient(product, 100f, product.defaultUnit)))
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać produktu.") }
        }
    }

    fun saveCookedWeight(recipeId: Long, total: Float, portions: Float, mealId: Long? = null, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock {
                    val recipe = repository.allRecipes.first().find { it.id == recipeId } ?: error("Przepis został usunięty.")
                    val portionWeight = QuickUseSupport.portionWeight(total, portions)
                    val batch = mealId?.let { id -> repository.allRecipeIngredients.first().firstOrNull { it.recipeId == -id && it.foodName == MealConvenienceSupport.BATCH_WEIGHT } }
                    if (batch != null) repository.updateIngredient(batch.copy(grams = portionWeight, quantity = portionWeight))
                    else repository.updateRecipe(QuickUseSupport.withCookedWeight(recipe, total, portions))
                }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać wagi.") }
        }
    }

    fun recordMealGrams(meal: MealPlanEntity, eatenGrams: Float, portionGrams: Float,
        estimated: Boolean = false, onResult: (Boolean, String?) -> Unit) {
        val servings = try { MealPlannerSupport.servingsFromGrams(eatenGrams, portionGrams) }
            catch (e: IllegalArgumentException) { onResult(false, e.message); return }
        viewModelScope.launch {
            val saved = undoableMealEdit(meal.id, "Zapisano zjedzoną ilość w gramach") {
                val latest = repository.mealById(meal.id) ?: error("Posiłek został usunięty.")
                require(latest.recipeId == meal.recipeId) { "Przepis się zmienił. Otwórz gramaturę jeszcze raz." }
                val recipe = repository.recipeForMeal(latest)
                val mealRows = repository.ingredientsForRecipe(-latest.id)
                val recipeRows = recipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty()
                val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                    latest.copy(servings = servings), recipe, mealRows + recipeRows)
                repository.insertIngredient(PlateWeightSupport.row(latest.id,
                    mealRows.firstOrNull { it.foodName == PlateWeightSupport.RECORD }?.id ?: 0L,
                    eatenGrams, PlateWeightSupport.Reference(portionGrams, estimated)))
                val calories = nutrition.calories ?: (latest.calories / MealPlannerSupport.safeServings(latest.servings) * servings).roundToInt()
                val date = MealPlannerSupport.dateForDay(latest.dayOfWeek)?.toString()
                    ?: error("Nieprawidłowy dzień posiłku.")
                repository.updateMealPlan(latest.copy(servings = servings, calories = calories,
                    isCompleted = true, completedDate = date,
                    completedAtMillis = MealSatietyClock.markedNow(date, System.currentTimeMillis(),
                        java.time.ZoneId.systemDefault(), latest.completedAtMillis.takeIf { latest.isCompleted && latest.completedDate == date })))
            }
            onResult(saved, if (saved) null else _mealUndoMessage.value ?: "Nie udało się zapisać ilości.")
        }
    }

    private fun requireDayRebalanceOpen(day: java.time.LocalDate) {
        require(day == java.time.LocalDate.now() && healthConnect.weeklyEnergy.confirmations.value.none { it.date == day.toString() }) {
            "Przeliczanie jest dostępne tylko dla dzisiejszego, otwartego dnia."
        }
        require(dietBreaks.read().none { day in it }) { "Podczas przerwy od diety nie dopasowujemy porcji do celów." }
    }

    private suspend fun readDayRebalance(day: java.time.LocalDate): DayMealRebalanceWorkflow.Day {
        requireDayRebalanceOpen(day)
        val dao = AppDatabase.getDatabase(getApplication<Application>()).dietaDao()
        val profile = repository.userProfile.first()
        val target = profile?.targetCalories?.takeIf { it > 0 }?.let {
            DayMealRebalance.Nutrition(it.toDouble(), profile.targetProtein.toDouble().takeIf { v -> v > 0 },
                profile.targetCarbs.toDouble().takeIf { v -> v > 0 }, profile.targetFat.toDouble().takeIf { v -> v > 0 })
        }
        val rows = dao.mealPlansDirect().filter {
            MealPlannerSupport.dateForDay(it.dayOfWeek, day) == day
        }.sortedBy { it.id }.map { meal ->
            val recipe = repository.recipeForMeal(meal)
            val ingredients = repository.ingredientsForRecipe(-meal.id) + recipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty()
            val total = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, ingredients)
            val reliable = !total.isPartial || (recipe?.source == DayMealRebalanceWorkflow.DIARY_SOURCE &&
                total.note == "Zapisane wartości zjedzonego posiłku.")
            val nutrition = DayMealRebalance.Nutrition(
                total.calories?.toDouble()?.takeIf { reliable } ?: Double.NaN,
                total.protein?.toDouble()?.takeIf { reliable },
                total.carbs?.toDouble()?.takeIf { reliable },
                total.fat?.toDouble()?.takeIf { reliable },
            )
            val editable = DayMealRebalanceWorkflow.editable(meal, recipe, nutrition)
            val amounts = if (!editable) emptyList() else
                IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, meal, ingredients)
                    .mapNotNull { item -> item.quantityForMeal?.takeIf { it.isFinite() && it > 0f }?.let {
                        DayMealRebalanceWorkflow.PortionIngredient(item.ingredientName, it.toDouble(), item.unit)
                    } }
            DayMealRebalanceWorkflow.Entry(meal, nutrition, editable, amounts)
        }
        return DayMealRebalanceWorkflow.Day(day, rows, target)
    }

    internal suspend fun loadDayRebalance(day: java.time.LocalDate): DayMealRebalanceWorkflow.Day =
        withContext(Dispatchers.IO) {
            AppDatabase.getDatabase(getApplication<Application>()).withTransaction { readDayRebalance(day) }
        }

    internal fun saveDayRebalance(
        snapshot: DayMealRebalanceWorkflow.Day, selection: Set<Long>, preview: DayMealRebalance.Preview,
        onResult: (String?) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    recipeEditMutex.withLock {
                        var validated = false
                        val byId = preview.changes.associateBy { it.id }
                        mealUndoStore.editMany(byId.keys.toList(), "Dopasowano porcje na dziś") { id ->
                            if (!validated) {
                                val current = readDayRebalance(snapshot.date)
                                require(current == snapshot && current.preview(selection) == preview) {
                                    "Jadłospis lub cele się zmieniły. Przelicz dzień ponownie."
                                }
                                validated = true
                            }
                            val change = byId.getValue(id)
                            val meal = repository.mealById(id) ?: error("Posiłek został usunięty.")
                            require(!meal.isCompleted && meal.servings == change.beforePortions)
                            val recipe = repository.recipeForMeal(meal)
                            val ingredients = repository.ingredientsForRecipe(-id) + recipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty()
                            val updated = meal.copy(servings = change.afterPortions)
                            val calories = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(updated, recipe, ingredients).calories
                                ?: error("Brak wiarygodnych kalorii po zmianie porcji.")
                            repository.updateMealPlan(updated.copy(calories = calories))
                            true
                        }
                    }
                }
                require(changed > 0) { "Nie zapisano zmian. Przelicz dzień ponownie." }
                _mealUndoMessage.value = null
                onResult(null)
                refreshShoppingAfterProductChange("Zapisano porcje. Nie udało się odświeżyć listy zakupów.", snapshot.date)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać porcji.") }
        }
    }

    internal fun addEatenOutsidePlan(
        date: java.time.LocalDate, slot: String, title: String, kcal: Int,
        protein: Int?, carbs: Int?, fat: Int?, onResult: (String?) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val recipe = DayMealRebalanceWorkflow.newDiaryRecipe(title, kcal, protein, carbs, fat)
                require(MealPlannerSupport.MEAL_CATEGORIES.any { it.canonicalName == slot })
                withContext(Dispatchers.IO) {
                    recipeEditMutex.withLock {
                        mealUndoStore.addMeal("Zapisano posiłek spoza planu") {
                            require(date <= java.time.LocalDate.now() &&
                                healthConnect.weeklyEnergy.confirmations.value.none { it.date == date.toString() }) {
                                "Wybierz niezakończony dzień, w którym posiłek został zjedzony."
                            }
                            val recipeId = repository.insertRecipe(recipe)
                            repository.insertFreshRecipeMeal(MealPlanEntity(dayOfWeek = date.toString(), mealType = slot,
                                recipeId = recipeId, recipeTitle = recipe.title, calories = kcal,
                                isCompleted = true, completedDate = date.toString()))
                        }
                    }
                }
                _mealUndoMessage.value = null
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać posiłku.") }
        }
    }

    fun updateMealPlanServings(meal: MealPlanEntity, newServings: Float) {
        viewModelScope.launch {
            undoableMealEdit(meal.id, "Zmieniono liczbę porcji") {
                val latestMeal = repository.allMealPlans.first().find { it.id == meal.id } ?: return@undoableMealEdit
                val safeServings = MealPlannerSupport.safeServings(newServings)
                val allRecipesList = repository.allRecipes.first()
                val allIngredientsList = repository.allRecipeIngredients.first()
                val recipe = allRecipesList.find { it.id == latestMeal.recipeId }
                    ?: allRecipesList.find { it.title.equals(latestMeal.recipeTitle, ignoreCase = true) }
                val tempMeal = latestMeal.copy(servings = safeServings)
                val recalculated = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                    meal = tempMeal,
                    recipe = recipe,
                    allIngredientEntities = allIngredientsList
                )
                val updatedCalories = recalculated.calories ?: when {
                    recipe != null && recipe.calories > 0 -> (recipe.calories * safeServings).roundToInt()
                    latestMeal.calories > 0 && latestMeal.servings > 0f -> ((latestMeal.calories / latestMeal.servings) * safeServings).roundToInt()
                    else -> 0
                }
                repository.updateMealPlan(
                    latestMeal.copy(
                        servings = safeServings,
                        calories = updatedCalories
                    )
                )
            }
        }
    }

    fun changeMealPlanRecipe(meal: MealPlanEntity, newRecipe: RecipeEntity) {
        viewModelScope.launch {
            undoableMealEdit(meal.id, "Zmieniono przepis posiłku") {
                val latestMeal = repository.allMealPlans.first().find { it.id == meal.id } ?: return@undoableMealEdit
                val safeServings = MealPlannerSupport.safeServings(latestMeal.servings)
                val updatedCalories = if (newRecipe.calories > 0) (newRecipe.calories * safeServings).roundToInt() else 0
                if (latestMeal.id > 0L) {
                    repository.deleteIngredientsForRecipe(-latestMeal.id)
                }
                repository.updateMealPlan(
                    latestMeal.copy(
                        recipeId = newRecipe.id,
                        recipeTitle = newRecipe.title,
                        calories = updatedCalories
                    )
                )
            }
        }
    }

    fun moveMealPlan(meal: MealPlanEntity, targetDayOfWeek: String, targetMealType: String = meal.mealType, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val saved = undoableMealEdit(meal.id, "Przeniesiono posiłek") {
                val latestMeal = repository.allMealPlans.first().find { it.id == meal.id } ?: error("Posiłek został usunięty")
                val normalizedDay = MealPlannerSupport.dateForDay(targetDayOfWeek)?.toString() ?: error("Nieprawidłowa data posiłku")
                val normalizedMealType = MealPlannerSupport.normalizeMealType(targetMealType)
                repository.updateMealPlan(
                    latestMeal.copy(
                        dayOfWeek = normalizedDay,
                        mealType = normalizedMealType
                    )
                )
            }
            onResult(saved, if (saved) null else "Nie udało się przenieść posiłku.")
        }
    }

    fun deleteMealPlan(meal: MealPlanEntity) {
        viewModelScope.launch {
            undoableMealEdit(meal.id, "Usunięto posiłek") {
                val latestMeal = repository.allMealPlans.first().find { it.id == meal.id } ?: return@undoableMealEdit
                if (latestMeal.id > 0L) {
                    repository.deleteIngredientsForRecipe(-latestMeal.id)
                }
                repository.deleteMealPlan(latestMeal)
            }
        }
    }

    // --- Ingredient Substitution State & Operations ---
    var customAiSubstituteCaller: (suspend (String, Boolean) -> Result<String>)? = null

    private val _offSearchResults = MutableStateFlow<List<SubstituteCandidate>>(emptyList())
    val offSearchResults: StateFlow<List<SubstituteCandidate>> = _offSearchResults.asStateFlow()

    private val _isSearchingOff = MutableStateFlow(false)
    val isSearchingOff: StateFlow<Boolean> = _isSearchingOff.asStateFlow()

    private val _offSearchError = MutableStateFlow<String?>(null)
    val offSearchError: StateFlow<String?> = _offSearchError.asStateFlow()

    private val _scannedProductResult = MutableStateFlow<SubstituteCandidate?>(null)
    val scannedProductResult: StateFlow<SubstituteCandidate?> = _scannedProductResult.asStateFlow()

    private val _isScanningBarcodeOff = MutableStateFlow(false)
    val isScanningBarcodeOff: StateFlow<Boolean> = _isScanningBarcodeOff.asStateFlow()

    private val _barcodeLookupError = MutableStateFlow<String?>(null)
    val barcodeLookupError: StateFlow<String?> = _barcodeLookupError.asStateFlow()

    private val _aiSubstituteSuggestions = MutableStateFlow<List<SubstituteCandidate>>(emptyList())
    val aiSubstituteSuggestions: StateFlow<List<SubstituteCandidate>> = _aiSubstituteSuggestions.asStateFlow()

    private val _isLoadingAiSubstitutes = MutableStateFlow(false)
    val isLoadingAiSubstitutes: StateFlow<Boolean> = _isLoadingAiSubstitutes.asStateFlow()

    private val _aiSubstitutesError = MutableStateFlow<String?>(null)
    val aiSubstitutesError: StateFlow<String?> = _aiSubstitutesError.asStateFlow()

    fun resetSubstitutionTransientState() {
        _offSearchResults.value = emptyList()
        _offSearchError.value = null
        _isSearchingOff.value = false
        _scannedProductResult.value = null
        _barcodeLookupError.value = null
        _isScanningBarcodeOff.value = false
        _aiSubstituteSuggestions.value = emptyList()
        _aiSubstitutesError.value = null
        _isLoadingAiSubstitutes.value = false
    }

    private var productSearchJob: kotlinx.coroutines.Job? = null
    private var productSearchGeneration = 0L

    fun searchOpenFoodFacts(query: String) {
        val generation = ++productSearchGeneration
        productSearchJob?.cancel()
        val cleanQuery = query.trim()
        _offSearchError.value = null
        if (cleanQuery.isBlank()) {
            _offSearchResults.value = emptyList()
            _isSearchingOff.value = false
            return
        }
        _isSearchingOff.value = true
        productSearchJob = viewModelScope.launch {
            try {
                val mapped = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    OpenFoodFactsClient.searchProductsWithFallback(cleanQuery).products.orEmpty()
                        .mapNotNull { IngredientSubstitutionSupport.fromOpenFoodFactsProduct(it, SubstituteOptionMode.OPEN_FOOD_FACTS) }
                }
                if (generation == productSearchGeneration) {
                    _offSearchResults.value = mapped
                    if (mapped.isEmpty()) _offSearchError.value = "Brak produktów dla: $cleanQuery"
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                if (generation == productSearchGeneration) {
                    _offSearchResults.value = emptyList()
                    _offSearchError.value = "Błąd połączenia z Open Food Facts. Spróbuj ponownie."
                }
            } finally {
                if (generation == productSearchGeneration) _isSearchingOff.value = false
            }
        }
    }

    private fun refreshShoppingAfterProductChange(errorMessage: String, affectedDay: java.time.LocalDate? = null) {
        viewModelScope.launch {
            try { rebuildShoppingListInternal(affectedDay = affectedDay) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { _mealUndoMessage.value = errorMessage }
        }
    }

    private fun rememberMealProduct(candidate: SubstituteCandidate, quantity: Float, unit: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try { usability.rememberProduct(candidate, quantity, unit) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* Suggestions are optional; the saved product is unaffected. */ }
        }
    }

    fun addScannedProductToMeal(product: SubstituteCandidate, quantity: Float, unit: String,
        day: String, mealType: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                require(MealPlannerSupport.isPlanDay(day))
                require(MealPlannerSupport.MEAL_CATEGORIES.any { it.canonicalName == mealType })
                val recipe = ScannedProductMealSupport.recipe(product, quantity, unit)
                recipeEditMutex.withLock {
                    mealUndoStore.addProductToSlot(day, mealType, product, quantity, unit) {
                        if (listOf(product.caloriesPer100g, product.proteinPer100g, product.carbsPer100g, product.fatPer100g).all { it != null && it.isFinite() && it >= 0 }) {
                            val basis = product.copy(defaultUnit = unit)
                            val canonical = QuickUseSupport.productRecipe(basis)
                            val row = ScannedProductMealSupport.ingredient(basis, 100f, unit)
                            if (RecipeDuplicateSupport.productBasis(canonical, listOf(row))?.amount == 100f)
                                repository.addCanonicalProductMeal(canonical, row, quantity, recipe.calories, day, mealType)
                            else repository.addScannedProductMeal(recipe, ScannedProductMealSupport.ingredient(product, quantity, unit), day, mealType)
                        } else repository.addScannedProductMeal(recipe, ScannedProductMealSupport.ingredient(product, quantity, unit), day, mealType)
                    }
                }
                _mealUndoMessage.value = null
                onResult(null)
                refreshShoppingAfterProductChange("Produkt zapisano. Nie udało się odświeżyć listy zakupów.")
                rememberMealProduct(product, quantity, unit)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się dodać produktu do posiłku.") }
        }
    }

    fun lookupProductByBarcode(
        rawBarcode: String,
        onFound: ((SubstituteCandidate) -> Unit)? = null
    ) {
        val cleanCode = rawBarcode.trim()
        if (!IngredientSubstitutionSupport.isValidSupportedBarcode(cleanCode)) {
            _scannedProductResult.value = null
            _barcodeLookupError.value = "Nieprawidłowy kod kreskowy \"$cleanCode\". Obsługiwane formaty: EAN-13, EAN-8, UPC."
            return
        }
        _isScanningBarcodeOff.value = true
        _barcodeLookupError.value = null
        _scannedProductResult.value = null
        viewModelScope.launch {
            try {
                val response = OpenFoodFactsClient.service.getProductByBarcode(cleanCode)
                if (response.status == 1 && response.product != null) {
                    val candidate = IngredientSubstitutionSupport.fromOpenFoodFactsProduct(
                        response.product,
                        SubstituteOptionMode.BARCODE_SCAN
                    )?.copy(
                        barcode = response.product.code?.takeIf { it.isNotBlank() } ?: cleanCode
                    )
                    if (candidate != null) {
                        _scannedProductResult.value = candidate
                        onFound?.invoke(candidate)
                    } else {
                        _barcodeLookupError.value = "Produkt o kodzie $cleanCode w Open Food Facts nie posiada pełnych danych nazwy."
                    }
                } else {
                    _barcodeLookupError.value = "Nie znaleziono produktu o kodzie kreskowym $cleanCode w bazie Open Food Facts."
                }
            } catch (e: Exception) {
                _barcodeLookupError.value = "Błąd pobierania produktu ($cleanCode) z Open Food Facts: ${e.localizedMessage ?: "Błąd sieci"}"
            } finally {
                _isScanningBarcodeOff.value = false
            }
        }
    }

    fun requestAiSubstitutes(ingredientRaw: String, recipeTitle: String = "") {
        val parsed = MealPlannerSupport.parseSingleIngredientLine(ingredientRaw)
        val ingredientName = parsed.name.ifBlank { ingredientRaw.trim() }
        val defaultQty = parsed.baseQuantity ?: 100f
        val defaultUnit = IngredientSubstitutionSupport.normalizeMassOrVolumeUnit(parsed.unit)

        _isLoadingAiSubstitutes.value = true
        _aiSubstitutesError.value = null
        _aiSubstituteSuggestions.value = emptyList()

        viewModelScope.launch {
            try {
                val contextInfo = if (recipeTitle.isNotBlank()) " w przepisie \"$recipeTitle\"" else ""
                val prompt = """
                Zaproponuj od 3 do 5 zdrowych zamienników dla składnika "$ingredientName" (ilość bazowa: ${MealPlannerSupport.formatQuantityNumber(defaultQty)} $defaultUnit)$contextInfo.
                Zwróć odpowiedź WYŁĄCZNIE jako poprawną tablicę JSON zawierającą od 3 do 5 obiektów:
                [
                  {
                    "name": "Nazwa zamiennika po polsku",
                    "reason": "Krótkie uzasadnienie dietetyczne i kulinarne",
                    "suggestedQuantity": ${defaultQty.toInt()},
                    "unit": "$defaultUnit",
                    "caloriesPer100g": 342,
                    "proteinPer100g": 12.3,
                    "carbsPer100g": 69.0,
                    "fatPer100g": 1.3
                  }
                ]
                """.trimIndent()

                val caller = customAiSubstituteCaller
                val result = if (caller != null) {
                    caller(prompt, true)
                } else {
                    callGemini(prompt, jsonMode = true)
                }

                result.fold(
                    onSuccess = { responseText ->
                        val parsedCandidates = IngredientSubstitutionSupport.parseAiSubstituteSuggestions(
                            rawResponse = responseText,
                            defaultQuantity = defaultQty,
                            defaultUnit = defaultUnit
                        )
                        if (parsedCandidates.isNotEmpty()) {
                            _aiSubstituteSuggestions.value = parsedCandidates
                        } else {
                            _aiSubstitutesError.value = "AI nie zwróciło poprawnych propozycji zamienników. Skorzystaj z wyszukiwarki Open Food Facts lub lokalnej bazy."
                        }
                    },
                    onFailure = { err ->
                        _aiSubstituteSuggestions.value = emptyList()
                        _aiSubstitutesError.value = err.message ?: "Brak dostępu do Gemini AI. Skorzystaj z Open Food Facts lub bazy lokalnej."
                    }
                )
            } catch (e: Exception) {
                _aiSubstituteSuggestions.value = emptyList()
                _aiSubstitutesError.value = e.localizedMessage ?: "Błąd zapytania AI."
            } finally {
                _isLoadingAiSubstitutes.value = false
            }
        }
    }


    fun addMealIngredient(meal: MealPlanEntity, candidate: SubstituteCandidate, quantity: Float, unit: String,
        onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                require(candidate.name.isNotBlank() && quantity.isFinite() && quantity > 0 && quantity <= 10000)
                val known = withContext(kotlinx.coroutines.Dispatchers.Default) {
                    IngredientSubstitutionSupport.lookupKnownIngredientNutrition(candidate.name)
                }
                val resolved = candidate.copy(caloriesPer100g = candidate.caloriesPer100g ?: known?.caloriesPer100g,
                    proteinPer100g = candidate.proteinPer100g ?: known?.proteinPer100g,
                    carbsPer100g = candidate.carbsPer100g ?: known?.carbsPer100g,
                    fatPer100g = candidate.fatPer100g ?: known?.fatPer100g)
                require(resolved.caloriesPer100g?.let { it.isFinite() && it >= 0f } == true) {
                    "Produkt nie ma kalorii. Uzupełnij dane produktu przed dodaniem."
                }
                mealUndoStore.addIngredient(meal.id, "Produkt zapisany w posiłku") { current ->
                    repository.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                        mealPlanId = current.id, originalIngredientName = IngredientSubstitutionSupport.EXTRA_PREFIX + java.util.UUID.randomUUID(),
                        originalBaseQuantity = 0f, originalUnit = unit, candidate = resolved,
                        baseQuantityPerServing = quantity / MealPlannerSupport.safeServings(current.servings), unit = unit))
                }
                _mealUndoMessage.value = null
                onResult(true, null)
                refreshShoppingAfterProductChange("Produkt zapisano. Nie udało się odświeżyć listy zakupów.")
                rememberMealProduct(candidate, quantity, unit)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(false, e.message ?: "Nie udało się dodać składnika. Spróbuj ponownie.") }
        }
    }

    fun removeMealIngredient(meal: MealPlanEntity, ingredient: ResolvedMealIngredientItem, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val saved = undoableMealEdit(meal.id, "Usunięto składnik") {
                    val current = repository.allMealPlans.first().find { it.id == meal.id } ?: error("Posiłek już nie istnieje.")
                    val rows = repository.allRecipeIngredients.first()
                    val existing = IngredientSubstitutionSupport.getSubstitutionsForMeal(current.id, rows)
                        .find { it.originalIngredientName == ingredient.originalIngredientName }
                    if (existing != null && IngredientSubstitutionSupport.isExtra(existing)) {
                        rows.find { it.id == existing.entityId }?.let { repository.deleteIngredient(it) }
                    } else {
                        // A zero-quantity override removes this ingredient only from this meal.
                        repository.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                            existingId = existing?.entityId ?: 0L, mealPlanId = current.id,
                            originalIngredientName = ingredient.originalIngredientName,
                            originalBaseQuantity = ingredient.originalBaseQuantity ?: existing?.originalBaseQuantity ?: 0f,
                            originalUnit = ingredient.originalUnit,
                            candidate = SubstituteCandidate(name = ingredient.ingredientName, caloriesPer100g = 0f,
                                proteinPer100g = 0f, carbsPer100g = 0f, fatPer100g = 0f),
                            baseQuantityPerServing = 0f, unit = "g"))
                    }
                    refreshEditedMealNutrition(current)
                }
                onResult(saved, if (saved) null else _mealUndoMessage.value)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult(false, "Nie udało się usunąć składnika. Spróbuj ponownie.") }
        }
    }

    private suspend fun refreshEditedMealNutrition(meal: MealPlanEntity) {
        val recipes = repository.allRecipes.first()
        val recipe = recipes.find { it.id == meal.recipeId } ?: recipes.find { it.title == meal.recipeTitle }
        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, repository.allRecipeIngredients.first())
        // Read again to preserve an eaten status changed while editing ingredients.
        val latest = repository.allMealPlans.first().find { it.id == meal.id } ?: return
        nutrition.calories?.let { repository.updateMealPlan(latest.copy(calories = it)) }
    }

    fun editMealIngredientQuantity(meal: MealPlanEntity, ingredient: ResolvedMealIngredientItem, quantity: Float) {
        if (!quantity.isFinite() || quantity <= 0 || quantity > 100000) return
        viewModelScope.launch {
            try {
                val candidate = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val profile = IngredientSubstitutionSupport.lookupKnownIngredientNutrition(ingredient.ingredientName, repository.ingredientsForRecipe(meal.recipeId))
                    val sub = ingredient.substitution
                    SubstituteCandidate(name = ingredient.ingredientName,
                        barcode = sub?.barcode.orEmpty(), brand = sub?.brand.orEmpty(), imageUrl = sub?.imageUrl.orEmpty(),
                        caloriesPer100g = sub?.caloriesPer100g ?: profile?.caloriesPer100g,
                        proteinPer100g = sub?.proteinPer100g ?: profile?.proteinPer100g,
                        carbsPer100g = sub?.carbsPer100g ?: profile?.carbsPer100g,
                        fatPer100g = sub?.fatPer100g ?: profile?.fatPer100g)
                }
                replaceIngredientInMealPlan(meal, "${ingredient.originalIngredientName} — ${ingredient.originalBaseQuantity ?: 0f} ${ingredient.originalUnit}", candidate, quantity, if (ingredient.unit in listOf("ml", "l")) "ml" else "g")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { _mealUndoMessage.value = "Nie udało się przygotować zmiany ilości składnika." }
        }
    }

    internal fun saveQuickMealRepair(
        meal: MealPlanEntity,
        recipe: RecipeEntity?,
        expectedRows: List<RecipeIngredientEntity>,
        picks: List<MealRepairPick>,
        onResult: (Boolean, String?) -> Unit,
    ) {
        if (picks.isEmpty()) return
        viewModelScope.launch {
            val saved = undoableMealEdit(meal.id, "Uzupełniono składniki") {
                val current = repository.mealById(meal.id) ?: error("Posiłek już nie istnieje.")
                val currentRecipe = repository.recipeForMeal(current)
                val rows = repository.ingredientsForRecipe(-current.id) +
                    currentRecipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty()
                require(current == meal && currentRecipe == recipe &&
                    rows.sortedBy { it.id } == expectedRows.sortedBy { it.id }) {
                    "Posiłek się zmienił. Otwórz uzupełnianie ponownie."
                }
                applyMealRepair(current, currentRecipe, rows, picks)
            }
            onResult(saved, if (saved) null else _mealUndoMessage.value)
        }
    }

    private suspend fun applyMealRepair(
        current: MealPlanEntity,
        currentRecipe: RecipeEntity?,
        rows: List<RecipeIngredientEntity>,
        picks: List<MealRepairPick>,
    ) {
        val servings = MealPlannerSupport.safeServings(current.servings)
        val updates = picks.map { pick ->
            val item = pick.row.ingredient
            val sub = item.substitution
            IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                existingId = sub?.entityId ?: 0L,
                mealPlanId = current.id,
                originalIngredientName = sub?.originalIngredientName ?: item.originalIngredientName,
                originalBaseQuantity = sub?.originalBaseQuantity ?: item.originalBaseQuantity ?: 0f,
                originalUnit = sub?.originalUnit ?: item.originalUnit,
                candidate = pick.candidate,
                baseQuantityPerServing = pick.quantity / servings,
                unit = pick.row.unit,
            )
        }
        updates.forEach { repository.insertIngredient(it) }
        val refreshed = repository.ingredientsForRecipe(-current.id) + rows.filter { it.recipeId >= 0L }
        IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(current, currentRecipe, refreshed)
            .calories?.let { repository.updateMealPlan(current.copy(calories = it)) }
    }

    internal suspend fun previewMealRepairBatch(): MealRepairBatch {
        val (recipes, meals, rows) = readNutritionRepairSnapshot()
        return withContext(kotlinx.coroutines.Dispatchers.Default) { MealRepairBatchSupport.preview(recipes, meals, rows) }
    }

    internal fun saveMealRepairBatch(entries: List<MealRepairBatchEntry>, onResult: (Int?, String?) -> Unit) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            try {
                val updated = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val byId = entries.associateBy { it.meal.id }
                    mealUndoStore.editMany(byId.keys.toList(), "Uzupełniono składniki w jadłospisie") { id ->
                        val expected = byId.getValue(id)
                        val current = repository.mealById(id) ?: return@editMany false
                        if (current != expected.meal) return@editMany false
                        val recipe = repository.recipeForMeal(current)
                        fun comparable(value: RecipeEntity?) = value?.copy(imageUrl = "", description = "", isFavorite = false)
                        if (comparable(recipe) != comparable(expected.recipe)) return@editMany false
                        val rows = repository.ingredientsForRecipe(-id) + recipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty()
                        if (rows.sortedBy { it.id } != expected.rows.sortedBy { it.id }) return@editMany false
                        applyMealRepair(current, recipe, rows, expected.picks)
                        true
                    }
                }
                if (updated > 0) refreshShoppingAfterProductChange("Składniki zapisano. Nie udało się odświeżyć listy zakupów.")
                onResult(updated, null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                onResult(null, "Nie udało się zapisać. Żadnego posiłku nie zmieniono.")
            }
        }
    }

    fun replaceIngredientInMealPlan(
        meal: MealPlanEntity,
        originalIngredientRaw: String,
        candidate: SubstituteCandidate,
        enteredQuantity: Float,
        enteredUnit: String,
        alsoSaveToOriginalRecipe: Boolean = false,
        onResult: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val saved = undoableMealEdit(meal.id, "Zmieniono składnik") {
                require(enteredQuantity.isFinite() && enteredQuantity > 0 && enteredQuantity <= 100000) { "Podaj poprawną ilość składnika." }
                val latestMeal = repository.mealById(meal.id) ?: error("Posiłek już nie istnieje.")
                val recipe = repository.recipeForMeal(latestMeal)
                val mealOverrides = repository.ingredientsForRecipe(-latestMeal.id)
                val recipeStructured = recipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty()

                val servings = MealPlannerSupport.safeServings(latestMeal.servings)
                val safeEnteredQty = enteredQuantity.coerceAtLeast(0.01f)
                val normalizedUnit = IngredientSubstitutionSupport.normalizeMassOrVolumeUnit(enteredUnit)

                val parsedTarget = MealPlannerSupport.parseSingleIngredientLine(originalIngredientRaw)
                val targetName = parsedTarget.name.ifBlank { originalIngredientRaw.trim() }

                val existingSubs = IngredientSubstitutionSupport.getSubstitutionsForMeal(latestMeal.id, mealOverrides)
                val matchedExistingSub = existingSubs.find { sub ->
                    IngredientSubstitutionSupport.normalizeIngredientKey(sub.originalIngredientName) == IngredientSubstitutionSupport.normalizeIngredientKey(targetName)
                } ?: existingSubs.find { sub -> !IngredientSubstitutionSupport.isExtra(sub) && IngredientSubstitutionSupport.ingredientNamesMatch(sub.originalIngredientName, targetName) }

                val baseRecipeIngredients = MealPlannerSupport.parseRecipeIngredients(
                    ingredientsText = recipe?.ingredients.orEmpty(),
                    fallbackEntities = recipeStructured
                )
                val originalKey = IngredientSubstitutionSupport.normalizeIngredientKey(matchedExistingSub?.originalIngredientName ?: targetName)
                val matchedBaseIng = baseRecipeIngredients.find {
                    IngredientSubstitutionSupport.normalizeIngredientKey(it.name) == originalKey
                } ?: baseRecipeIngredients.find {
                    IngredientSubstitutionSupport.ingredientNamesMatch(it.name, matchedExistingSub?.originalIngredientName ?: targetName)
                }

                val trueOrigName = matchedExistingSub?.originalIngredientName
                    ?: matchedBaseIng?.name
                    ?: targetName
                val recipeBatchSize = RecipePortionSupport.batchSize(recipe)
                val trueOrigBaseQty = matchedBaseIng?.baseQuantity?.div(recipeBatchSize)
                    ?: matchedExistingSub?.originalBaseQuantity
                    ?: ((parsedTarget.baseQuantity ?: safeEnteredQty) / servings)
                val trueOrigUnit = matchedExistingSub?.originalUnit
                    ?: matchedBaseIng?.unit?.ifBlank { normalizedUnit }
                    ?: normalizedUnit

                val newBaseQuantityPerServing = safeEnteredQty / servings

                val subEntity = IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                    existingId = matchedExistingSub?.entityId ?: 0L,
                    mealPlanId = latestMeal.id,
                    originalIngredientName = trueOrigName,
                    originalBaseQuantity = trueOrigBaseQty,
                    originalUnit = trueOrigUnit,
                    candidate = candidate,
                    baseQuantityPerServing = newBaseQuantityPerServing,
                    unit = normalizedUnit
                )
                val substitutionId = repository.insertIngredient(subEntity)

                if (alsoSaveToOriginalRecipe && recipe != null) {
                    val newBatchQuantity = newBaseQuantityPerServing * recipeBatchSize
                    val updatedRecipe = IngredientSubstitutionSupport.replaceIngredientInRecipeEntity(
                        recipe = recipe,
                        originalIngredientRaw = "$trueOrigName — ${MealPlannerSupport.formatQuantityNumber(trueOrigBaseQty * recipeBatchSize)} $trueOrigUnit",
                        candidate = candidate,
                        enteredQuantity = newBatchQuantity,
                        enteredUnit = normalizedUnit,
                        recipeStructuredIngredients = recipeStructured
                    )
                    repository.updateRecipe(updatedRecipe)
                    val oldRows = recipeStructured.filter { IngredientSubstitutionSupport.normalizeIngredientKey(it.foodName) in
                        listOf(IngredientSubstitutionSupport.normalizeIngredientKey(trueOrigName), IngredientSubstitutionSupport.normalizeIngredientKey(candidate.name)) }
                    oldRows.forEach { repository.deleteIngredient(it) }
                    repository.insertIngredient(RecipeIngredientEntity(recipeId = recipe.id, foodName = candidate.name.trim(),
                        quantity = newBatchQuantity, unit = normalizedUnit, grams = newBatchQuantity,
                        caloriesPer100g = candidate.caloriesPer100g ?: -1f, proteinPer100g = candidate.proteinPer100g ?: -1f,
                        carbsPer100g = candidate.carbsPer100g ?: -1f, fatPer100g = candidate.fatPer100g ?: -1f))
                    // The recipe now contains the replacement name. Keep its meal override attached to that name.
                    repository.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(existingId = substitutionId,
                        mealPlanId = latestMeal.id, originalIngredientName = candidate.name.trim(), originalBaseQuantity = newBaseQuantityPerServing,
                        originalUnit = normalizedUnit, candidate = candidate, baseQuantityPerServing = newBaseQuantityPerServing, unit = normalizedUnit))
                }

                val refreshedRecipe = if (alsoSaveToOriginalRecipe) repository.recipeForMeal(latestMeal) else recipe
                val refreshedIngredients = repository.ingredientsForRecipe(-latestMeal.id) +
                    (if (alsoSaveToOriginalRecipe) refreshedRecipe?.let { repository.ingredientsForRecipe(it.id) }.orEmpty() else recipeStructured)

                val updatedNutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                    meal = latestMeal,
                    recipe = refreshedRecipe,
                    allIngredientEntities = refreshedIngredients
                )
                if (updatedNutrition.calories != null) {
                    repository.updateMealPlan(latestMeal.copy(calories = updatedNutrition.calories))
                }
            }
            onResult(saved, if (saved) null else _mealUndoMessage.value)
            if (saved) rememberMealProduct(candidate, enteredQuantity, enteredUnit)
        }
    }

    fun updateMealSubstitutionQuantity(
        meal: MealPlanEntity,
        substitution: MealIngredientSubstitution,
        newQuantityForMeal: Float,
        newUnit: String = substitution.unit
    ) {
        val candidate = SubstituteCandidate(
            name = substitution.replacementName,
            brand = substitution.brand,
            barcode = substitution.barcode,
            imageUrl = substitution.imageUrl,
            caloriesPer100g = substitution.caloriesPer100g,
            proteinPer100g = substitution.proteinPer100g,
            carbsPer100g = substitution.carbsPer100g,
            fatPer100g = substitution.fatPer100g,
            defaultQuantity = newQuantityForMeal,
            defaultUnit = newUnit
        )
        replaceIngredientInMealPlan(
            meal = meal,
            originalIngredientRaw = substitution.originalIngredientName,
            candidate = candidate,
            enteredQuantity = newQuantityForMeal,
            enteredUnit = newUnit,
            alsoSaveToOriginalRecipe = false
        )
    }

    fun replaceIngredientInRecipe(
        recipe: RecipeEntity,
        originalIngredientRaw: String,
        candidate: SubstituteCandidate,
        enteredQuantity: Float,
        enteredUnit: String
    ) {
        viewModelScope.launch {
            val allIngredientsList = repository.allRecipeIngredients.first()
            val recipeStructured = allIngredientsList.filter { it.recipeId == recipe.id }
            val normalizedUnit = IngredientSubstitutionSupport.normalizeMassOrVolumeUnit(enteredUnit)
            val safeQty = enteredQuantity.coerceAtLeast(1f)

            val updatedRecipe = IngredientSubstitutionSupport.replaceIngredientInRecipeEntity(
                recipe = recipe,
                originalIngredientRaw = originalIngredientRaw,
                candidate = candidate,
                enteredQuantity = safeQty,
                enteredUnit = normalizedUnit,
                recipeStructuredIngredients = recipeStructured
            )
            repository.updateRecipe(updatedRecipe)

            val parsedOrig = MealPlannerSupport.parseSingleIngredientLine(originalIngredientRaw)
            val origName = parsedOrig.name.ifBlank { originalIngredientRaw.trim() }
            val existingEntity = recipeStructured.find {
                IngredientSubstitutionSupport.ingredientNamesMatch(it.foodName, origName)
            }
            if (existingEntity != null) {
                repository.updateIngredient(
                    existingEntity.copy(
                        foodName = candidate.name.trim(),
                        quantity = safeQty,
                        unit = normalizedUnit,
                        grams = safeQty,
                        caloriesPer100g = candidate.caloriesPer100g ?: -1f,
                        proteinPer100g = candidate.proteinPer100g ?: -1f,
                        carbsPer100g = candidate.carbsPer100g ?: -1f,
                        fatPer100g = candidate.fatPer100g ?: -1f
                    )
                )
            }

            // Update meal plans using this recipe that haven't overridden this ingredient
            val allMeals = repository.allMealPlans.first()
            val refreshedIngredients = repository.allRecipeIngredients.first()
            for (meal in allMeals.filter { it.recipeId == recipe.id }) {
                val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
                    meal = meal,
                    recipe = updatedRecipe,
                    allIngredientEntities = refreshedIngredients
                )
                if (nutrition.calories != null) {
                    repository.updateMealPlan(meal.copy(calories = nutrition.calories))
                }
            }

            rebuildShoppingListInternal()
        }
    }

    fun toggleMealPlanCompleted(meal: MealPlanEntity) =
        updateMealPlanCompletion(meal, requestedDate = null, finishTime = null, done = null)

    /** Manual diary confirmation stores the chosen time and status together, or no time if unknown. */
    internal fun markMealPlanCompletedAt(meal: MealPlanEntity, date: String, finishTime: java.time.LocalTime?,
        done: (Boolean, String?) -> Unit) =
        updateMealPlanCompletion(meal, requestedDate = date, finishTime = finishTime, done = done)

    /** Confirm all still-planned dishes in a dated category as one meal, with a single timestamp and undo. */
    internal fun markWholeMealCompletedAt(meals: List<MealPlanEntity>, date: String, category: String,
        finishTime: java.time.LocalTime?, done: (Boolean, String?) -> Unit) {
        val ids = meals.map { it.id }.distinct()
        if (ids.isEmpty() || ids.any { it in _mealStatusBusy.value }) {
            done(false, "Trwa zapisywanie posiłku."); return
        }
        _mealStatusBusy.value = _mealStatusBusy.value + ids
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val finished = finishTime?.let {
                    MealSatietyClock.enteredTime(date, it.hour.toString(), it.minute.toString(), now, java.time.ZoneId.systemDefault())
                        ?: error("Podaj prawidłową godzinę, nie późniejszą niż teraz.")
                }
                val count = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    mealUndoStore.editMany(ids, "Zapisano cały posiłek", requireAll = true) { id ->
                        val current = repository.mealById(id) ?: error("Posiłek został usunięty.")
                        require(MealPlannerSupport.matchesDay(current.dayOfWeek, date) &&
                            MealPlannerSupport.matchesMealCategory(current.mealType, category) &&
                            !(current.isCompleted && current.completedDate == date)) { "Skład posiłku się zmienił. Spróbuj ponownie." }
                        val recipe = repository.allRecipes.first().find { it.id == current.recipeId }
                        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(current, recipe, repository.allRecipeIngredients.first())
                        repository.updateMealPlan(current.copy(calories = nutrition.calories ?: current.calories,
                            isCompleted = true, completedDate = date, completedAtMillis = finished))
                        true
                    }
                }
                require(count == ids.size) { "Nie udało się zapisać całego posiłku." }
                ids.forEach { _mealMotionEvents.tryEmit(MealMotionEvent(it, date, true)) }
                done(true, null)
                refreshShoppingAfterProductChange("Posiłek zapisano. Nie udało się odświeżyć listy zakupów.")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { done(false, e.message ?: "Nie udało się zapisać posiłku.") }
            finally { _mealStatusBusy.value = _mealStatusBusy.value - ids.toSet() }
        }
    }

    private fun updateMealPlanCompletion(meal: MealPlanEntity, requestedDate: String?, finishTime: java.time.LocalTime?,
        done: ((Boolean, String?) -> Unit)?) {
        if (meal.id in _mealStatusBusy.value) {
            done?.invoke(false, "Trwa zapisywanie tego posiłku. Spróbuj ponownie.")
            return
        }
        _mealStatusBusy.value = _mealStatusBusy.value + meal.id
        viewModelScope.launch {
            try {
                var event: MealMotionEvent? = null
                val saved = undoableMealEdit(meal.id, "Zmieniono status posiłku", onCommitted = {
                    event?.let { _mealMotionEvents.tryEmit(it) }
                }) {
                    val current = repository.mealById(meal.id) ?: error("Posiłek został usunięty.")
                    val date = MealPlannerSupport.dateForDay(current.dayOfWeek)?.toString()
                        ?: error("Brak daty posiłku.")
                    val alreadyCompleted = current.isCompleted && current.completedDate == date
                    if (requestedDate != null) {
                        require(date == requestedDate && !alreadyCompleted) { "Data lub status posiłku się zmieniły." }
                    }
                    val completed = !alreadyCompleted
                    val now = System.currentTimeMillis()
                    val zone = java.time.ZoneId.systemDefault()
                    val finishedAt = when {
                        !completed -> null
                        requestedDate == null -> MealSatietyClock.markedNow(date, now, zone)
                        finishTime == null -> null
                        else -> MealSatietyClock.enteredTime(date, finishTime.hour.toString(), finishTime.minute.toString(), now, zone)
                            ?: error("Podaj prawidłową godzinę, nie późniejszą niż teraz.")
                    }
                    val recipe = repository.allRecipes.first().firstOrNull { it.id == current.recipeId }
                    val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(current, recipe, repository.allRecipeIngredients.first())
                    repository.updateMealPlan(current.copy(calories = nutrition.calories ?: current.calories,
                        isCompleted = completed, completedDate = if (completed) date else null, completedAtMillis = finishedAt))
                    event = MealMotionEvent(current.id, date, completed)
                }
                done?.invoke(saved, if (saved) null else _mealUndoMessage.value ?: "Nie udało się zapisać posiłku.")
            } finally { _mealStatusBusy.value = _mealStatusBusy.value - meal.id }
        }
    }

    internal fun saveMealFinishTime(meal: MealPlanEntity, hour: String, minute: String, done: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val saved = undoableMealEdit(meal.id, "Zapisano godzinę zakończenia posiłku") {
                val current = repository.mealById(meal.id) ?: error("Posiłek został usunięty.")
                require(current.isCompleted && current.completedDate == meal.completedDate) { "Status posiłku się zmienił." }
                val date = current.completedDate ?: error("Brak daty posiłku.")
                val time = MealSatietyClock.enteredTime(date, hour, minute, System.currentTimeMillis(),
                    java.time.ZoneId.systemDefault(), current.completedAtMillis)
                    ?: error("Podaj prawidłową godzinę, nie późniejszą niż teraz.")
                repository.updateMealPlan(current.copy(completedAtMillis = time))
            }
            done(saved, if (saved) null else _mealUndoMessage.value ?: "Nie udało się zapisać godziny.")
        }
    }

    private val diaryDate = MutableStateFlow(java.time.LocalDate.now().toString())
    val currentDate: StateFlow<String> = diaryDate.asStateFlow()
    val dashboardNutrition: StateFlow<DashboardNutritionSnapshot?> = kotlinx.coroutines.flow.combine(
        repository.allMealPlans, repository.allRecipes, repository.allRecipeIngredients, diaryDate
    ) { meals, recipes, ingredients, date ->
        val day = java.time.LocalDate.parse(date)
        DashboardNutritionSnapshot(date, IngredientSubstitutionSupport.totalMealNutrition(meals.filter {
            it.isCompleted && it.completedDate == date && MealPlannerSupport.dateForDay(it.dayOfWeek, day) == day
        }, recipes, ingredients))
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val habits = HabitsDiary(application, repository, currentDate, viewModelScope)
    fun refreshCurrentDate() { diaryDate.value = java.time.LocalDate.now().toString() }
    internal val datedBeverageLogs = repository.beverageLogs
    private val _beverageSaved = kotlinx.coroutines.flow.MutableSharedFlow<BeverageSaveFeedback>(extraBufferCapacity = 4)
    internal val beverageSaved = _beverageSaved.asSharedFlow()
    val beverageLogs = kotlinx.coroutines.flow.combine(datedBeverageLogs, diaryDate) { logs, date ->
        logs.filter { it.date == date }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val waterDrankMl = beverageLogs.map { logs -> logs.sumOf { it.amountMl } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val creatineLogs = repository.creatineLogs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val creatineTakenToday = kotlinx.coroutines.flow.combine(creatineLogs, diaryDate) { logs, date ->
        logs.any { it.date == date }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch {
            while (true) {
                diaryDate.value = java.time.LocalDate.now().toString()
                kotlinx.coroutines.delay(30_000)
            }
        }
    }

    fun addBeverage(amount: Int) = addSpecificBeverage("Woda", amount)

    fun addSpecificBeverage(type: String, amount: Int, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            try {
                diaryDate.value = java.time.LocalDate.now().toString()
                val day = diaryDate.value
                val log = com.example.data.BeverageLogEntity(date = day, type = type.trim(), amountMl = amount)
                val id = repository.insertBeverageLog(log)
                check(id > 0)
                _beverageSaved.emit(BeverageSaveFeedback(day, amount))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onError("Nie udało się zapisać napoju. Podaj 1–10000 ml i nazwę do 40 znaków.") }
        }
    }

    fun deleteBeverageLog(id: Long, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            try { repository.deleteBeverageLog(id) }
            catch (_: Exception) { onError("Nie udało się usunąć napoju.") }
        }
    }

    fun markCreatineTaken(onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            try {
                diaryDate.value = java.time.LocalDate.now().toString()
                repository.markCreatineTaken(diaryDate.value)
            } catch (_: Exception) { onError("Nie udało się zapisać kreatyny.") }
        }
    }

    fun deleteCreatineLog(date: String, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            try { repository.deleteCreatineLog(date) }
            catch (_: Exception) { onError("Nie udało się usunąć wpisu kreatyny.") }
        }
    }

    val photoFillProgress = MutableStateFlow<String?>(null)
    val photoFillResult = MutableStateFlow<String?>(null)
    fun fillMissingRecipePhotos(context: Context, automatic: Boolean = false, improveExisting: Boolean = false) {
        viewModelScope.launch {
            RecipePhotoSettings(context).enabled = true
            RecipePhotoQueue.enqueue(context, repository.allRecipes.first(), retry = !automatic, improveExisting = improveExisting)
            photoFillResult.value = "Kolejka zdjęć działa w tle: Pixabay, następnie Wikimedia bez klucza. Gdy brak pewnego dopasowania, próbujemy ilustracji AI w dostępnym limicie. Własne zdjęcia z telefonu pozostają bez zmian."
        }
    }

    fun cancelRecipePhotoFill() {
        val context = getApplication<Application>()
        RecipePhotoSettings(context).enabled = false
        androidx.work.WorkManager.getInstance(context).cancelAllWorkByTag(RecipePhotoQueue.TAG)
        photoFillProgress.value = null
        photoFillResult.value = "Automatyczne zdjęcia wstrzymane."
    }

    fun setRecipePhoto(context: Context, recipe: RecipeEntity, photo: RecipePhotoCandidate,
        onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val localPath = RecipePhotoSearch.savePhoto(context, photo)
                val current = repository.allRecipes.first().find { it.id == recipe.id } ?: error("Przepis został usunięty.")
                require(current.imageUrl == recipe.imageUrl) { "Zdjęcie zmieniło się w trakcie pobierania." }
                val description = current.description.substringBefore("\n\nZdjęcie: ") +
                    "\n\nZdjęcie: ${photo.author}; ${photo.license}; ${photo.pageUrl}" +
                    (if (photo.licenseUrl.isNotBlank()) "; ${photo.licenseUrl}" else "")
                val saved = AppDatabase.getDatabase(context).dietaDao().saveAutomaticPhoto(current.id, current.imageUrl,
                    current.title, current.ingredients, current.description, localPath, description)
                check(saved == 1) { "Przepis zmienił się w trakcie zapisywania zdjęcia." }
                onResult(true, null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult(false, "Nie udało się pobrać lub zapisać zdjęcia. Sprawdź internet i spróbuj ponownie.") }
        }
    }

    fun refreshRecipePhotoFromSource(recipe: RecipeEntity, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val source = parseValidUriOrNull(recipe.source)
                require(source != null)
                val doc = fetchHtmlDocument(source.toString())
                val imported = extractRecipeFromDocumentWithoutAi(doc, source.toString())
                val image = imported?.imageUrl.orEmpty()
                require(image.isNotBlank())
                val imageUrl = java.net.URI(source.toString()).resolve(image).toString()
                require(java.net.URI(imageUrl).scheme == "https")
                val localPath = RecipePhotoSearch.saveSourcePhoto(getApplication<Application>(), imageUrl)
                val current = repository.allRecipes.first().find { it.id == recipe.id } ?: error("Przepis został usunięty.")
                require(current.imageUrl == recipe.imageUrl) { "Zdjęcie zmieniło się w trakcie pobierania." }
                val saved = AppDatabase.getDatabase(getApplication<Application>()).dietaDao().saveAutomaticPhoto(current.id, current.imageUrl,
                    current.title, current.ingredients, current.description, localPath,
                    current.description.substringBefore("\n\nZdjęcie: ") + "\n\nZdjęcie: ze strony przepisu; ${recipe.source}")
                check(saved == 1) { "Przepis zmienił się w trakcie zapisywania zdjęcia." }
                onResult(true, null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult(false, "Strona przepisu nie udostępniła zdjęcia. Wyszukaj i wybierz fotografię potrawy.") }
        }
    }

    private val recipeEditMutex = kotlinx.coroutines.sync.Mutex()

    fun addRecipeIngredient(recipe: RecipeEntity, candidate: SubstituteCandidate, quantity: Float, unit: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                require(candidate.name.isNotBlank() && quantity.isFinite() && quantity > 0 && quantity <= 10000 && unit in listOf("g", "ml"))
                withContext(kotlinx.coroutines.Dispatchers.IO) { recipeEditMutex.withLock {
                    val known = IngredientSubstitutionSupport.lookupKnownIngredientNutrition(candidate.name)
                    val resolved = candidate.copy(caloriesPer100g = candidate.caloriesPer100g ?: known?.caloriesPer100g,
                        proteinPer100g = candidate.proteinPer100g ?: known?.proteinPer100g,
                        carbsPer100g = candidate.carbsPer100g ?: known?.carbsPer100g,
                        fatPer100g = candidate.fatPer100g ?: known?.fatPer100g)
                    require(resolved.caloriesPer100g?.let { it.isFinite() && it >= 0f } == true)
                    val current = repository.recipeById(recipe.id) ?: error("Przepis już nie istnieje.")
                    val structured = repository.ingredientsForRecipe(recipe.id)
                    val line = "${candidate.name.trim()} — ${MealPlannerSupport.formatQuantityNumber(quantity)} $unit"
                    val updated = IngredientSubstitutionSupport.addIngredientNutrition(current, resolved, quantity).copy(
                        ingredients = listOf(current.ingredients.trim(), line).filter { it.isNotBlank() }.joinToString("\n"),
                        description = current.description + if (current.calories <= 0 || listOf(resolved.caloriesPer100g, resolved.proteinPer100g, resolved.carbsPer100g, resolved.fatPer100g).any { it == null }) "\nNiepełne wartości: dodano składnik bez danych odżywczych." else "\nDodany składnik: wartości podane przez użytkownika z etykiety.")
                    val added = RecipeIngredientEntity(recipeId = recipe.id, foodName = candidate.name.trim(), quantity = quantity, grams = quantity, unit = unit,
                        caloriesPer100g = resolved.caloriesPer100g ?: -1f, proteinPer100g = resolved.proteinPer100g ?: -1f,
                        carbsPer100g = resolved.carbsPer100g ?: -1f, fatPer100g = resolved.fatPer100g ?: -1f)
                    repository.updateRecipeWithIngredients(updated, structured + added)
                    refreshPlannedRecipeNutrition(updated)
                } }
                onResult(true, null)
                refreshShoppingAfterRecipeEdit()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult(false, "Nie udało się dodać składnika. Sprawdź nazwę i ilość.") }
        }
    }

    private fun refreshShoppingAfterRecipeEdit() {
        viewModelScope.launch {
            try { rebuildShoppingListInternal() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { _mealUndoMessage.value = "Przepis zapisano. Nie udało się odświeżyć listy zakupów." }
        }
    }

    private suspend fun refreshPlannedRecipeNutrition(recipe: RecipeEntity) {
        val ingredients = repository.allRecipeIngredients.first()
        for (meal in repository.allMealPlans.first().filter { it.recipeId == recipe.id }) {
            val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, ingredients)
            repository.updateMealPlan(meal.copy(recipeTitle = recipe.title, calories = nutrition.calories ?: meal.calories))
        }
    }

    fun renameRecipe(recipeId: Long, title: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            recipeEditMutex.withLock {
                try {
                    require(title.isNotBlank())
                    val current = repository.allRecipes.first().find { it.id == recipeId }
                        ?: error("Przepis został usunięty.")
                    val updated = current.copy(title = title.trim())
                    repository.updateRecipe(updated)
                    refreshPlannedRecipeNutrition(updated)
                    onResult(null)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { onResult("Nie udało się zmienić nazwy przepisu.") }
            }
        }
    }

    fun deleteRecipe(recipe: RecipeEntity) {
        viewModelScope.launch { recipeEditMutex.withLock { repository.deleteRecipe(recipe); rebuildShoppingListInternal() } }
    }

    suspend fun previewRecipeMerges(groups: Map<Long, List<Long>>): Map<Long, List<Long>> =
        withContext(kotlinx.coroutines.Dispatchers.IO) {
            recipeEditMutex.withLock {
                mealUndoStore.withProtectedRecipeIds { undoIds ->
                    val savedIds = MealConvenienceSupport.read(getApplication()).flatMap { set ->
                        set.entries.map { it.meal.recipeId }
                    }.toSet()
                    repository.previewReviewedGroups(groups, savedIds + undoIds)
                }
            }
        }

    fun keepReviewedRecipeVersion(keeperId: Long, reviewedIds: List<Long>, onResult: (Int?, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val hidden = recipeEditMutex.withLock { repository.keepReviewedRecipeVersion(keeperId, reviewedIds) }
                onResult(hidden, null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(null, e.message ?: "Nie udało się zapisać wyboru.") }
        }
    }

    fun restoreHiddenRecipeVersion(id: Long, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                recipeEditMutex.withLock { repository.restoreHiddenRecipeVersion(id) }
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("Nie udało się przywrócić wersji.") }
        }
    }

    fun mergeReviewedRecipes(keeperId: Long, duplicateIds: List<Long>, onResult: (RecipeMergeResult?, String?) -> Unit) =
        mergeReviewedGroups(mapOf(keeperId to duplicateIds), onResult)

    fun mergeReviewedGroups(groups: Map<Long, List<Long>>, onResult: (RecipeMergeResult?, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val result = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    recipeEditMutex.withLock {
                        mealUndoStore.withProtectedRecipeIds { undoIds ->
                            val savedIds = MealConvenienceSupport.read(getApplication()).flatMap { set ->
                                set.entries.map { it.meal.recipeId }
                            }.toSet()
                            repository.mergeReviewedGroups(groups, savedIds + undoIds)
                        }
                    }
                }
                onResult(result, null)
                if (result.removed > 0) refreshShoppingAfterRecipeEdit()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(null, e.message ?: "Nie udało się połączyć potraw.") }
        }
    }

    fun editRecipeIngredient(recipe: RecipeEntity, originalLine: String, quantity: Float?) {
        val parsed = MealPlannerSupport.parseRecipeIngredients(recipe.ingredients)
        var matched = false
        val updated = parsed.mapNotNull {
            if (matched || it.formatForServings(1f) != originalLine) it
            else { matched = true; quantity?.let { qty -> it.copy(baseQuantity = qty) } }
        }
        if (updated.isEmpty()) return
        updateRecipeDetails(recipe, recipe.title, recipe.description, updated.joinToString("\n") { it.formatForServings(1f) },
            recipe.instructions, recipe.calories, recipe.protein, recipe.carbs, recipe.fat)
    }

    fun setRecipePhotoFromPhone(context: Context, recipe: RecipeEntity, uri: android.net.Uri, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val path = RecipePhotoSearch.savePhonePhoto(context, uri)
                val current = repository.allRecipes.first().find { it.id == recipe.id } ?: error("Przepis został usunięty.")
                require(current.imageUrl == recipe.imageUrl) { "Zdjęcie zmieniło się w trakcie pobierania." }
                val saved = AppDatabase.getDatabase(context).dietaDao().saveAutomaticPhoto(current.id, current.imageUrl,
                    current.title, current.ingredients, current.description, path,
                    current.description.substringBefore("\n\nZdjęcie: ") + "\n\nZdjęcie: dodane z telefonu.")
                if (saved == 0) java.io.File(path).delete()
                check(saved == 1) { "Przepis zmienił się w trakcie zapisywania zdjęcia." }
                onResult(true, null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(false, e.message ?: "Nie udało się zapisać zdjęcia.") }
        }
    }

    fun updateRecipeDetails(recipe: RecipeEntity, newTitle: String, newDescription: String, newIngredients: String, newInstructions: String, newCalories: Int, newProtein: Int, newCarbs: Int, newFat: Int, onError: ((String) -> Unit)? = null, newCategory: String = recipe.category) {
        viewModelScope.launch {
            try {
            withContext(kotlinx.coroutines.Dispatchers.IO) { recipeEditMutex.withLock {
            val structured = repository.allRecipeIngredients.first().filter { it.recipeId == recipe.id }
            val calculated = IngredientSubstitutionSupport.recalculateEditedIngredients(recipe, newIngredients, structured)
            val updated = recipe.copy(
                title = newTitle.trim(),
                category = RecipeCategories.canonical(newCategory),
                description = if (newIngredients != recipe.ingredients) newDescription.substringBefore("\nZmiany składników:") + "\nZmiany składników: przeliczono dostępne dane produktów. Wartości tabelaryczne są szacunkowe; dla brakujących danych zachowano wcześniejsze wartości." else newDescription,
                ingredients = newIngredients,
                instructions = newInstructions,
                calories = if (newCalories != recipe.calories) newCalories.coerceAtLeast(0) else calculated.calories,
                protein = if (newProtein != recipe.protein) newProtein.coerceAtLeast(0) else calculated.protein,
                carbs = if (newCarbs != recipe.carbs) newCarbs.coerceAtLeast(0) else calculated.carbs,
                fat = if (newFat != recipe.fat) newFat.coerceAtLeast(0) else calculated.fat
             )
            val preserved = importedIngredients(newIngredients).map { fresh ->
                structured.find { IngredientSubstitutionSupport.normalizeIngredientKey(it.foodName) == IngredientSubstitutionSupport.normalizeIngredientKey(fresh.foodName) }
                    ?.let { old -> old.copy(quantity = fresh.quantity, grams = if (fresh.grams > 0) fresh.grams else if (old.unit == fresh.unit && old.quantity > 0) old.grams * fresh.quantity / old.quantity else 0f, unit = fresh.unit) } ?: fresh
            }
            repository.updateRecipeWithIngredients(updated, preserved)
            refreshPlannedRecipeNutrition(updated)
            } }
            refreshShoppingAfterRecipeEdit()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                onError?.invoke("Nie udało się zapisać zmian. Sprawdź nazwę, składniki i instrukcje.")
            }
        }
    }

    fun rememberMissingNutrition(name: String, candidate: SubstituteCandidate, barcode: String = "", done: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                com.example.data.PersonalDataGate.mutex.withLock {
                    val context = getApplication<Application>()
                    val db = AppDatabase.getDatabase(context)
                    // Update only missing profiles; preserve each meal's own quantity and substitutions.
                    db.withTransaction {
                        val meals = repository.allMealPlans.first()
                        val rows = repository.allRecipeIngredients.first()
                        require(listOf(candidate.caloriesPer100g, candidate.proteinPer100g, candidate.carbsPer100g, candidate.fatPer100g).all { it != null && it.isFinite() && it >= 0 && it <= 10000 })
                        if (barcode.isBlank()) for (recipe in repository.allRecipes.first()) {
                            val structured = rows.filter { it.recipeId == recipe.id }
                            for (item in MealPlannerSupport.parseRecipeIngredients(recipe.ingredients, structured)) {
                                if (IngredientSubstitutionSupport.normalizeIngredientKey(item.name) != IngredientSubstitutionSupport.normalizeIngredientKey(name)) continue
                                val old = structured.firstOrNull { IngredientSubstitutionSupport.normalizeIngredientKey(it.foodName) == IngredientSubstitutionSupport.normalizeIngredientKey(name) }
                                if (old != null && listOf(old.caloriesPer100g, old.proteinPer100g, old.carbsPer100g, old.fatPer100g).all { it >= 0 }) continue
                                repository.insertIngredient(RecipeIngredientEntity(id = old?.id ?: 0L, recipeId = recipe.id, foodName = item.name,
                                    quantity = item.baseQuantity ?: 0f, unit = item.unit,
                                    grams = item.baseQuantity?.let { IngredientSubstitutionSupport.quantityInGramsOrMl(item.name, it, item.unit, structured) } ?: 0f,
                                    caloriesPer100g = candidate.caloriesPer100g!!, proteinPer100g = candidate.proteinPer100g!!,
                                    carbsPer100g = candidate.carbsPer100g!!, fatPer100g = candidate.fatPer100g!!))
                            }
                        }
                        for (meal in meals) for (sub in IngredientSubstitutionSupport.getSubstitutionsForMeal(meal.id, rows)) {
                            if (IngredientSubstitutionSupport.normalizeIngredientKey(sub.replacementName) != IngredientSubstitutionSupport.normalizeIngredientKey(name) || sub.barcode.trim() != barcode) continue
                            if (listOf(sub.caloriesPer100g, sub.proteinPer100g, sub.carbsPer100g, sub.fatPer100g).all { it != null && it >= 0 }) continue
                            require(listOf(candidate.caloriesPer100g, candidate.proteinPer100g, candidate.carbsPer100g, candidate.fatPer100g).all { it != null && it.isFinite() && it >= 0 })
                            repository.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                                existingId = sub.entityId, mealPlanId = meal.id, originalIngredientName = sub.originalIngredientName,
                                originalBaseQuantity = sub.originalBaseQuantity, originalUnit = sub.originalUnit,
                                candidate = candidate.copy(name = sub.replacementName, barcode = sub.barcode, brand = sub.brand),
                                baseQuantityPerServing = sub.baseQuantityPerServing, unit = sub.unit))
                        }
                    }
                    if (barcode.isBlank()) NutritionAttentionSupport.save(context, name, candidate)
                    db.withTransaction {
                        val allRecipes = repository.allRecipes.first(); val allRows = repository.allRecipeIngredients.first()
                        for (meal in repository.allMealPlans.first()) {
                            val calories = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, allRecipes.find { it.id == meal.recipeId }, allRows).calories
                            if (calories != null && calories != meal.calories) repository.updateMealPlan(meal.copy(calories = calories))
                        }
                    }
                }
                usability.changed(); done(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { done(e.message ?: "Nie udało się zapisać wartości produktu.") }
        }
    }

    private val _nutritionRepair = MutableStateFlow(NutritionRepairProgress())
    val nutritionRepair = _nutritionRepair.asStateFlow()
    private var nutritionRepairJob: kotlinx.coroutines.Job? = null
    private val nutritionRepairNetwork = Mutex()
    private var nutritionRepairLastRequest = 0L
    private suspend fun fetchNutritionRepair(target: NutritionRepairTarget): List<SubstituteCandidate> = nutritionRepairNetwork.withLock {
        val now = android.os.SystemClock.elapsedRealtime()
        if (nutritionRepairLastRequest > 0L) kotlinx.coroutines.delay((nutritionRepairLastRequest + 6500L - now).coerceAtLeast(0L))
        nutritionRepairLastRequest = android.os.SystemClock.elapsedRealtime()
        if (target.barcode.isNotBlank()) {
            val response = OpenFoodFactsClient.service.getProductByBarcode(target.barcode)
            if (response.status != 1) emptyList() else listOfNotNull(response.product?.let {
                IngredientSubstitutionSupport.fromOpenFoodFactsProduct(it, SubstituteOptionMode.OPEN_FOOD_FACTS)
            })
        } else OpenFoodFactsClient.searchProductsForNutritionRepair(MealPlannerSupport.parseSingleIngredientLine(target.name).name).products.orEmpty().mapNotNull {
            IngredientSubstitutionSupport.fromOpenFoodFactsProduct(it, SubstituteOptionMode.OPEN_FOOD_FACTS)
        }
    }
    private suspend fun readNutritionRepairSnapshot() = withContext(kotlinx.coroutines.Dispatchers.IO) {
        AppDatabase.getDatabase(getApplication<Application>()).withTransaction {
            Triple(repository.allRecipes.first(), repository.allMealPlans.first(), repository.allRecipeIngredients.first())
        }
    }

    internal suspend fun scanMissingNutrition(): List<NutritionRepairTarget> {
        val (recipes, meals, rows) = readNutritionRepairSnapshot()
        return withContext(kotlinx.coroutines.Dispatchers.Default) {
            UniversalNutritionRepair.collectCancellable(recipes, meals, rows)
        }
    }

    fun repairAllMissingNutrition(online: Boolean, scannedTargets: List<NutritionRepairTarget>? = null) {
        if (nutritionRepairJob?.isActive == true) return
        _nutritionRepair.value = NutritionRepairProgress(running = true, message = "Sprawdzam wszystkie przepisy i jadłospis…")
        nutritionRepairJob = viewModelScope.launch {
            try {
                val (allRecipes, allMeals, allRows) = readNutritionRepairSnapshot()
                val store = NutritionRepairStore(getApplication<Application>(), repository)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val targets = scannedTargets ?: UniversalNutritionRepair.collectCancellable(allRecipes, allMeals, allRows)
                    val candidates = UniversalNutritionRepair.localCandidates(allRows)
                    UniversalNutritionRepairRunner().run(targets, candidates, online,
                        fetch = { fetchNutritionRepair(it) }, save = { target, candidate -> store.save(target, candidate) },
                        onProgress = { _nutritionRepair.value = it })
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _nutritionRepair.value = _nutritionRepair.value.copy(cancelled = true, message = "Przerwano. Zapisane wyniki pozostają dostępne; możesz sprawdzić pozostałe braki ponownie.")
                throw e
            } catch (_: Exception) {
                _nutritionRepair.value = _nutritionRepair.value.copy(message = "Nie udało się zakończyć operacji. Zapisane wyniki pozostają dostępne; spróbuj ponownie.")
            } finally {
                _nutritionRepair.value = _nutritionRepair.value.copy(running = false, current = "")
                usability.changed()
            }
        }
    }
    fun cancelNutritionRepair() { nutritionRepairJob?.cancel() }
    fun dismissNutritionRepairReport() { if (!_nutritionRepair.value.running) _nutritionRepair.value = NutritionRepairProgress() }
    fun applyNutritionRepairChoice(target: NutritionRepairTarget, candidate: SubstituteCandidate, manuallyConfirmed: Boolean = false, done: (String?) -> Unit) {
        if (IngredientSubstitutionSupport.isIgnoredSeasoning(target.name)) {
            done("To przyprawa pomijana w bilansie. Nie trzeba jej uzupełniać.")
            return
        }
        if (_nutritionRepair.value.running) { done("Poczekaj na zakończenie lub przerwij uzupełnianie."); return }
        viewModelScope.launch {
            try {
                // Manual label entry is explicitly confirmed for this target; automatic results must match identity.
                if (target.barcode.isNotBlank() && candidate.barcode.isNotBlank()) require(target.barcode.trim() == candidate.barcode.trim()) {
                    "Wybrany produkt ma inny kod kreskowy. Wybierz właściwy produkt lub dane z jego etykiety."
                }
                val selected = if (manuallyConfirmed) candidate.copy(name = target.name, barcode = target.barcode, source = SubstituteOptionMode.LOCAL_DATABASE) else candidate
                require(selected.defaultUnit == target.basis) { "Wartości muszą dotyczyć 100 ${target.basis}. Nie zamieniaj gramów na mililitry bez danych produktu." }
                val result = NutritionRepairStore(getApplication<Application>(), repository).save(target, selected)
                require(result.changed) { "Produkt nie wymaga już tych wartości albo zapis zmienił się w trakcie wyszukiwania." }
                val state = _nutritionRepair.value
                val remaining = if (!result.complete) "Kalorie zapisane, nadal brakuje części makro."
                    else if (target.quantityMissing) "Profil zapisany. Ilość lub masę sprawdź w szczegółach posiłku."
                    else ""
                _nutritionRepair.value = state.copy(message = "Zapisano dane produktu: ${target.name}.",
                    issues = state.issues.filterNot { it.target.key == target.key } +
                        (if (remaining.isBlank()) emptyList() else listOf(NutritionRepairIssue(target, remaining))))
                usability.changed(); done(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { done(e.message ?: "Nie udało się zapisać produktu.") }
        }
    }

    // Shopping list generator
    fun generateShoppingList(week: String? = null) {
        viewModelScope.launch {
            rebuildShoppingListInternal(week)
        }
    }

    private suspend fun rebuildShoppingListInternal(requestedWeek: String? = null, affectedDay: java.time.LocalDate? = null) = withContext(kotlinx.coroutines.Dispatchers.Default) { shoppingMutex.withLock {
        val plans = repository.allMealPlans.first()
        val keys = if (requestedWeek != null) listOf(ShoppingWeekSupport.requireListKey(requestedWeek))
            else (listOf(ShoppingWeekSupport.start(java.time.LocalDate.now()).toString()) +
                repository.allShoppingItems.first().map { it.weekStart }.filter { key ->
                    key.isNotBlank() && runCatching { ShoppingWeekSupport.requireListKey(key) }.isSuccess
                }).distinct()
        val targets = if (affectedDay == null || requestedWeek != null) keys else {
            (listOf(ShoppingWeekSupport.start(affectedDay).toString()) + keys.filter { key ->
                val (from, through) = ShoppingWeekSupport.bounds(key)
                affectedDay in from..through
            }).distinct()
        }
        for (key in targets) rebuildShoppingWeek(key, plans)
    } }

    private suspend fun rebuildShoppingWeek(week: String, plans: List<MealPlanEntity>) {
        val oldItems = repository.allShoppingItems.first().filter { it.weekStart == week }
        val generatedItems = mutableListOf<ShoppingItemEntity>()

        val meals = plans.filter { ShoppingWeekSupport.includes(week, it) }

        val allRecipesList = repository.allRecipes.first()
        val allIngredientsList = repository.allRecipeIngredients.first()
        val recipeMap = allRecipesList.associateBy { it.id }
        val rowsByOwner = allIngredientsList.groupBy { it.recipeId }
        val aggregatedIngredients = mutableMapOf<String, Pair<Float, String>>()

        for (meal in meals) {
            val recipe = recipeMap[meal.recipeId]
                ?: allRecipesList.find { it.title.equals(meal.recipeTitle, ignoreCase = true) }
            val scale = MealPlannerSupport.safeServings(meal.servings)

            val resolvedItems = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(
                recipe = recipe,
                meal = meal,
                allIngredientEntities = recipe?.let { rowsByOwner[it.id] }.orEmpty() + rowsByOwner[-meal.id].orEmpty()
            )

            if (resolvedItems.isNotEmpty()) {
                for (item in resolvedItems) {
                    val name = item.ingredientName.trim()
                    if (name.isBlank()) continue
                    val scaledQty = item.quantityForMeal ?: (1.0f * scale)
                    val unit = item.unit.trim().lowercase(Locale.forLanguageTag("pl-PL")).ifBlank {
                        if (item.quantityForMeal != null) "" else "szt."
                    }
                    val key = name.lowercase(Locale.forLanguageTag("pl-PL")) + "\u0000" + unit
                    val existing = aggregatedIngredients[key]
                    if (existing != null) {
                        val resolvedUnit = existing.second.ifBlank { unit }
                        aggregatedIngredients[key] = Pair(existing.first + scaledQty, resolvedUnit)
                    } else {
                        aggregatedIngredients[key] = Pair(scaledQty, unit)
                    }
                }
            } else {
                if (recipe != null && MealPlannerSupport.parseRecipeIngredients(recipe.ingredients).isNotEmpty()) continue
                val key = meal.recipeTitle.lowercase(Locale.forLanguageTag("pl-PL")) + "\u0000szt."
                val existing = aggregatedIngredients[key]
                if (existing != null) {
                    aggregatedIngredients[key] = Pair(existing.first + scale, existing.second)
                } else {
                    aggregatedIngredients[key] = Pair(scale, "szt.")
                }
            }
        }

        for ((key, pair) in aggregatedIngredients) {
            val name = key.substringBefore("\u0000").replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            val qty = pair.first
            val unit = pair.second

            val category = ShoppingCategories.infer(name)

            val amountStr = if (unit.isBlank()) {
                "${if (qty % 1.0f == 0f) qty.toInt().toString() else String.format(Locale.US, "%.1f", qty)}"
            } else {
                "${if (qty % 1.0f == 0f) qty.toInt().toString() else String.format(Locale.US, "%.1f", qty)} $unit"
            }

            val previous = oldItems.find { !it.isManual && it.itemName.equals(name, ignoreCase = true) &&
                it.amount.substringAfter(' ', "") == amountStr.substringAfter(' ', "") }
            generatedItems.add(ShoppingItemEntity(
                id = previous?.id ?: 0L,
                itemName = name,
                category = category,
                amount = amountStr,
                weekStart = week,
                isChecked = previous?.isChecked ?: false
            ))
        }
        repository.replaceShoppingWeek(week, generatedItems)
    }

    fun repairShoppingCategories() {
        viewModelScope.launch { shoppingMutex.withLock {
            for (item in repository.allShoppingItems.first()) {
                val category = ShoppingCategories.infer(item.itemName)
                if (item.category == "Warzywa i owoce" && category != item.category) repository.updateShoppingItem(item.copy(category = category))
            }
        } }
    }

    fun toggleShoppingItem(item: ShoppingItemEntity) {
        viewModelScope.launch { shoppingMutex.withLock {
            val current = repository.allShoppingItems.first().find { it.id == item.id } ?: return@withLock
            repository.updateShoppingItem(current.copy(isChecked = !current.isChecked))
        } }
    }

    fun addShoppingItem(name: String, category: String, week: String = ShoppingWeekSupport.start(java.time.LocalDate.now()).toString()) {
        viewModelScope.launch { shoppingMutex.withLock {
            repository.insertShoppingItem(ShoppingItemEntity(itemName = name.trim(), category = category,
                weekStart = ShoppingWeekSupport.requireListKey(week), isManual = true))
        } }
    }

    fun addWeightLog(weight: Float) {
        viewModelScope.launch {
            val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            repository.insertWeightLog(WeightLogEntity(date = dateStr, weightKg = weight))
        }
    }

    fun updateProfile(name: String, cal: Int, p: Int, c: Int, f: Int, goal: String) {
        if (cal !in 1..15000 || p !in 0..1000 || c !in 0..2000 || f !in 0..1000) return
        viewModelScope.launch {
            val current = repository.userProfile.first() ?: UserProfileEntity()
            stampEffectsProfileChange(goal, cal)
            repository.saveUserProfile(current.copy(name = name, targetCalories = cal,
                targetProtein = p, targetCarbs = c, targetFat = f, goal = goal))
        }
    }

    private suspend fun stampEffectsProfileChange(goal: String, calories: Int) {
        val old = repository.userProfile.first() ?: return
        if (old.goal == goal && old.targetCalories == calories) return
        com.example.data.PersonalDataGate.mutex.withLock {
            val settings = EffectsSupport.read(getApplication<Application>())
            val date = java.time.LocalDate.now().toString()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                EffectsSupport.save(getApplication<Application>(), settings.copy(
                    lastAdjustment = if (old.targetCalories != calories) date else settings.lastAdjustment,
                    goalChanged = if (old.goal != goal) date else settings.goalChanged, reviewCheckpoint = null))
            }
        }
        usability.changed()
    }

    private val _weeklyAiAnalysis = MutableStateFlow<String>("Uruchom ocenę ostatnich 7 zakończonych dni: zapisane posiłki, aktywność i pomiary względem Twojego celu.")
    val weeklyAiAnalysis: StateFlow<String> = _weeklyAiAnalysis.asStateFlow()

    private val _effectsAiBusy = MutableStateFlow(false)
    val effectsAiBusy = _effectsAiBusy.asStateFlow()
    private val _effectsAiResult = MutableStateFlow("")
    val effectsAiResult = _effectsAiResult.asStateFlow()
    private val _sportsWeeklyAi = MutableStateFlow<WeeklyAiExplanation?>(null)
    val sportsWeeklyAi = _sportsWeeklyAi.asStateFlow()
    fun saveQuickWellbeing(energy: Int, fatigue: Int, hunger: Int, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.data.PersonalDataGate.mutex.withLock {
                    val context = getApplication<Application>()
                    val updated = PersonalProgressSupport.checkin(SportsSupport.read(context), EffectsSupport.read(context), java.time.LocalDate.now(), energy, fatigue, hunger)
                    val sport = SportsSupport.encode(updated.first); SportsSupport.decode(sport)
                    val effects = EffectsSupport.encode(updated.second); EffectsSupport.decode(effects)
                    check(context.getSharedPreferences("FITMangoUsability", 0).edit().putString(SportsSupport.KEY, sport)
                        .putString(EffectsSupport.KEY, effects).commit()) { "Nie udało się zapisać samopoczucia." }
                } }
                usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać samopoczucia.") }
        }
    }
    fun runWeeklyAiAnalysis() { runEffectsAiAnalysis(7) }
    fun runEffectsAiAnalysis(range: Int) {
        if (_effectsAiBusy.value) return
        _effectsAiBusy.value = true
        viewModelScope.launch {
            try {
                // One immutable snapshot for the numerical report and AI context, so screens cannot mix revisions.
                val snapshotProfile = repository.userProfile.first()
                val snapshotWeights = repository.allWeightLogs.first()
                val snapshotMeasurements = repository.allBodyMeasurements.first()
                val snapshotPhotos = repository.allBodyPhotos.first()
                val snapshotDays = habits.days.value.toList()
                val snapshotConfirmations = healthConnect.weeklyEnergy.confirmations.value.toList()
                val snapshotEnergy = healthConnect.weeklyEnergy.energy.value.toList()
                val snapshotHealth = healthConnect.healthConnectSync.value
                val today = java.time.LocalDate.now()
                val analysisFloor = DietBreak.analysisFloor(dietBreaks.read(), today, reductionPhases.read())
                if (analysisFloor != null && analysisFloor >= today) {
                    val paused = "Przerwa od diety lub pierwszy dzień po przerwie: zaczekaj na zakończone dni nowego etapu. Nie musisz zatwierdzać dni przerwy."
                    if (range == 7) _weeklyAiAnalysis.value = paused else _effectsAiResult.value = paused
                    return@launch
                }
                val prompt = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val sports = SportsSupport.read(getApplication<Application>())
                    val scale = ScaleMeasurementsSupport.read(getApplication<Application>())
                    val report = EffectsSupport.analyze(ScaleMeasurementsSupport.withScaleWeights(snapshotWeights, scale), snapshotMeasurements, snapshotDays,
                        snapshotConfirmations, snapshotProfile, sports, EffectsSupport.read(getApplication<Application>()),
                        today, range, EnergyCalculatorSupport.read(getApplication<Application>()), analysisFloor)
                    val from = maxOf(today.minusDays(if (range == 7) 7L else range - 1L), analysisFloor ?: java.time.LocalDate.MIN)
                    val until = today.minusDays(1)
                    val control = DietitianControlStore.read(getApplication<Application>())
                    val context = ProgressAiContext.build(snapshotProfile, snapshotDays, snapshotConfirmations, sports, snapshotEnergy,
                        snapshotHealth, report, today, range, scale)
                    val photoDates = snapshotPhotos.map { it.date }.filter { photoDate -> runCatching {
                        val parsed = runCatching { java.time.LocalDate.parse(photoDate) }
                            .getOrElse { java.time.LocalDate.parse(photoDate, java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu")) }
                        parsed in from..today
                    }.getOrDefault(false) }.distinct().sorted()
                    val photoMetadata = org.json.JSONObject().put("liczba_sesji_zdjec", photoDates.size)
                        .put("daty_zdjec", org.json.JSONArray(photoDates))
                        .put("uwaga", "Same daty zdjęć. AI nie ogląda zdjęć, nie ocenia wizualnie sylwetki ani procentu tkanki tłuszczowej.")
                    val policy = org.json.JSONObject().put("tryb", control.adviceMode)
                        .put("uwzgledniaj_trening", control.includeTraining)
                        .put("zasada", "Żadna sugestia nie może samodzielnie zmienić celów. Zmiana wymaga osobnego zatwierdzenia w aplikacji.")
                    val combined = org.json.JSONObject().put("raport_lokalny", org.json.JSONObject(context.substringAfter("\n")))
                        .put("sesje_zdjec_sylwetki", photoMetadata).put("kontrola_uzytkownika", policy)
                    if (!control.includeTraining) {
                        val local = combined.getJSONObject("raport_lokalny")
                        listOf("treningi_health_connect", "liczba_treningow_w_odczycie", "aktywnosc_okresu",
                            "kroki_i_sen_dziennie", "samopoczucie_dziennie", "historia_treningow_odczyt",
                            "spalanie_ogolem_health_connect", "ostatni_odczyt_zdrowia").forEach { local.remove(it) }
                    }
                    Triple(combined.toString(),
                        ProgressEvidence.build(snapshotProfile, snapshotDays, snapshotConfirmations, snapshotEnergy, report, scale, from, until, today).summary, ConsultationVisuals.extra(report))
                }
                val frozenEvidence = if (range == 7) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching { AiEvidenceSupport.describe(prompt.first) }.getOrDefault("Nie udało się odtworzyć szczegółów danych tego raportu. Pełne uzasadnienie AI pozostaje dostępne.")
                } else ""
                val currentControl = DietitianControlStore.read(getApplication<Application>())
                val mode = currentControl.adviceMode
                val modeInstructions = when (mode) {
                    "manual" -> "Przedstaw wyłącznie analizę i możliwe opcje. Nie proponuj konkretnych zmian celów kalorii lub makro; użytkownik sam nimi zarządza."
                    "off" -> "Nie proponuj zmian kaloryczności ani makroskładników. Podaj tylko ocenę danych, bezpieczeństwo i ewentualne pytania."
                    else -> "Możesz proponować ostrożne korekty wyłącznie przy wystarczających danych, ale nie stosuj ich; każda wymaga osobnego zatwierdzenia użytkownika."
                }
                val result = callGemini(prompt.first, systemPrompt = ProgressAiContext.SYSTEM + "\n" + modeInstructions + if (currentControl.includeTraining) "" else "\nUżytkownik wyłączył uwzględnianie sportu: nie wyciągaj wniosków ani zaleceń z aktywności, treningów, snu i regeneracji.")
                val answer = result.getOrElse { "Nie udało się uzyskać wyjaśnienia AI. Raport lokalny nadal działa. ${it.message.orEmpty()}" }
                val generated = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
                val from = maxOf(today.minusDays(if (range == 7) 7L else range - 1L), analysisFloor ?: java.time.LocalDate.MIN)
                val heading = if (range == 7) "Raport tygodniowy: $from – ${today.minusDays(1)}" else "Analiza okresu od $from do $today"
                val text = "$heading\nWygenerowano: $generated\n\n$answer\n\n## Dane szczegółowe (obliczenia lokalne)\n${prompt.second}"
                val visual = com.example.viewmodel.ConsultationVisuals.snapshot(prompt.first, prompt.third)
                val display = text + "\n" + com.example.viewmodel.ConsultationVisuals.MARKER + visual
                if (range == 7) _weeklyAiAnalysis.value = display else _effectsAiResult.value = display
                if (range == 7) _sportsWeeklyAi.value = WeeklyAiExplanation(from.toString(), today.minusDays(1).toString(),
                    answer, text, System.currentTimeMillis(), result.isSuccess, frozenEvidence)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                val error = "Nie udało się przygotować wyjaśnienia. Raport lokalny nadal działa."
                if (range == 7) _weeklyAiAnalysis.value = error else _effectsAiResult.value = error
                if (range == 7) {
                    val date = java.time.LocalDate.now()
                    _sportsWeeklyAi.value = WeeklyAiExplanation(date.minusDays(7).toString(), date.minusDays(1).toString(), error, error, System.currentTimeMillis(), false)
                }
            }
            finally { _effectsAiBusy.value = false }
        }
    }
    fun saveEffectsSettings(settings: EffectsSettings, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.data.PersonalDataGate.mutex.withLock {
                    val latest = EffectsSupport.read(getApplication<Application>())
                    EffectsSupport.save(getApplication<Application>(), settings.copy(lastAdjustment = latest.lastAdjustment, goalChanged = latest.goalChanged,
                        targetWeightKg = latest.targetWeightKg, reviewCheckpoint = latest.reviewCheckpoint))
                }
            }; usability.changed(); onResult(null) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("Nie udało się zapisać ustawień analizy.") }
        }
    }
    /** Only the descriptive weight goal changes; never the user's energy goal or nutrition records. */
    fun saveEffectsTargetWeight(target: Double?, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                com.example.data.PersonalDataGate.mutex.withLock {
                    val profile = repository.userProfile.first()
                    require(EffectsGoalJourneySupport.validTarget(target, profile)) { "Sprawdź ustawiony wzrost i cel wagi." }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val current = EffectsSupport.read(getApplication<Application>())
                        EffectsSupport.save(getApplication<Application>(), current.copy(targetWeightKg = target,
                            reviewCheckpoint = current.reviewCheckpoint.takeIf { current.targetWeightKg == target }))
                    }
                }
                usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać celu wagi.") }
        }
    }

    fun saveEffectsReviewStep(step: EffectsReviewStep, expected: EffectsSettings, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                com.example.data.PersonalDataGate.mutex.withLock {
                    val today = java.time.LocalDate.now()
                    require(dietBreaks.read().none { today in it }) { "Ocena jest wstrzymana na czas przerwy." }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val current = EffectsSupport.read(getApplication<Application>())
                        require(current.goalChanged == expected.goalChanged && current.lastAdjustment == expected.lastAdjustment &&
                            current.targetWeightKg == expected.targetWeightKg && current.reviewCheckpoint == expected.reviewCheckpoint) {
                            "Plan zmienił się. Odśwież analizę."
                        }
                        EffectsSupport.save(getApplication<Application>(), current.copy(
                            reviewCheckpoint = EffectsReviewCheckpoint(today.toString(), step)))
                    }
                }
                usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać kroku.") }
        }
    }

    fun setEffectsGoal(goal: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try { require(goal in listOf("Redukcja", "Utrzymanie", "Budowanie masy", "Rekompozycja"))
                com.example.data.PersonalDataGate.mutex.withLock {
                    val current = repository.userProfile.first() ?: error("Uzupełnij Profil.")
                    if (current.goal != goal) {
                        val settings = EffectsSupport.read(getApplication<Application>())
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            EffectsSupport.save(getApplication<Application>(), settings.copy(goalChanged = java.time.LocalDate.now().toString(), reviewCheckpoint = null))
                        }
                        try { repository.saveUserProfile(current.copy(goal = goal)) }
                        catch (e: Exception) { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) { EffectsSupport.save(getApplication<Application>(), settings) }; throw e }
                    }
                }; usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("Nie udało się zapisać celu.") }
        }
    }
    fun applyEffectsAdjustment(expectedCalories: Int, delta: Int, range: Int, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try { com.example.data.PersonalDataGate.mutex.withLock {
                val current = repository.userProfile.first() ?: error("Uzupełnij Profil.")
                require(current.targetCalories == expectedCalories) { "Cel zmienił się. Odśwież analizę." }
                val settings = EffectsSupport.read(getApplication<Application>())
                val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    EffectsSupport.analyze(ScaleMeasurementsSupport.withScaleWeights(weightLogs.value, ScaleMeasurementsSupport.read(getApplication<Application>())), bodyMeasurements.value, habits.days.value,
                        healthConnect.weeklyEnergy.confirmations.value, current, SportsSupport.read(getApplication<Application>()), settings, java.time.LocalDate.now(), range, EnergyCalculatorSupport.read(getApplication<Application>()),
                         DietBreak.analysisFloor(dietBreaks.read(), java.time.LocalDate.now(), reductionPhases.read()))
                }
                require(report.proposedDelta == delta && delta in listOf(-100, 100)) { "Dane zmieniły się. Ponownie sprawdź propozycję." }
                val target = expectedCalories + delta
                require(target in 1500..15000 && target >= current.targetProtein * 4 + current.targetFat * 9)
                val carbs = ((target - current.targetProtein * 4 - current.targetFat * 9) / 4).coerceAtLeast(0)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { EffectsSupport.save(getApplication<Application>(), settings.copy(lastAdjustment = java.time.LocalDate.now().toString(), reviewCheckpoint = null)) }
                try { repository.saveUserProfile(current.copy(targetCalories = target, targetCarbs = carbs)) }
                catch (e: Exception) { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) { EffectsSupport.save(getApplication<Application>(), settings) }; throw e }
            }; usability.changed(); onResult(null) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać korekty.") }
        }
    }
    private val chatRecipeMutex = kotlinx.coroutines.sync.Mutex()
    fun saveChatRecipe(draft: ImportedRecipe, date: String?, slot: String?, portions: Float, onResult: (RecipeEntity?, String?) -> Unit) {
        if (!chatRecipeMutex.tryLock()) { onResult(null, "Trwa zapis przepisu."); return }
        viewModelScope.launch {
            try {
                require(draft.title.isNotBlank() && draft.title.length <= 200 && draft.ingredients.isNotBlank() && draft.instructions.isNotBlank())
                require(draft.ingredients.length <= 30000 && draft.instructions.length <= 50000 && portions.isFinite() && portions in .25f..100f)
                val batch = draft.servings?.replace(',', '.')?.toFloatOrNull() ?: 1f
                require(batch.isFinite() && batch in .25f..1000f)
                require(draft.calories in 0..15000 && draft.protein in 0..1000 && draft.carbs in 0..2000 && draft.fat in 0..1000)
                date?.let { java.time.LocalDate.parse(it) }
                require(slot == null || MealPlannerSupport.MEAL_CATEGORIES.any { it.canonicalName == slot })
                require(date == null || slot != null)
                val recipeCategory = when (slot) {
                    "II śniadanie" -> "Śniadanie"
                    null -> draft.providedCategory ?: inferCategoryFromTitle(draft.title)
                    else -> slot
                }
                val entity = RecipeEntity(title = draft.title.trim(), description = "Porcje: $batch\nWartości odżywcze: szacunek AI, niezweryfikowany. Sprawdź gramatury i produkty; brak danych składników może dawać niepełną sumę.",
                    ingredients = draft.ingredients.trim(), instructions = draft.instructions.trim(), calories = draft.calories, protein = draft.protein, carbs = draft.carbs, fat = draft.fat,
                    category = recipeCategory, source = "AI Dietetyk")
                val saved = com.example.data.PersonalDataGate.mutex.withLock {
                    val existing = repository.allRecipes.first().find { it.source == entity.source && it.title == entity.title && it.ingredients == entity.ingredients && it.instructions == entity.instructions &&
                        it.calories == entity.calories && it.protein == entity.protein && it.carbs == entity.carbs && it.fat == entity.fat && it.description.lineSequence().firstOrNull() == entity.description.lineSequence().firstOrNull() }
                    val id = AppDatabase.getDatabase(getApplication<Application>()).dietaDao().saveChatRecipeAndPlan(entity, importedIngredients(entity.ingredients), existing?.id, date,
                        slot.orEmpty(), portions)
                    entity.copy(id = id)
                }
                onResult(saved, null)
                if (date != null) viewModelScope.launch {
                    try { rebuildShoppingListInternal() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { _mealUndoMessage.value = "Posiłek zapisano. Nie udało się odświeżyć listy zakupów." }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult(null, "Nie udało się zapisać przepisu. Sprawdź składniki, kroki, porcje i wartości odżywcze.") }
            finally { chatRecipeMutex.unlock() }
        }
    }

    fun saveIndividualEnergyMode(settings: EnergyProfileSettings, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                require(settings.individualPlan)
                val raw = EnergyCalculatorSupport.encode(settings)
                com.example.data.PersonalDataGate.mutex.withLock {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        check(getApplication<Application>().getSharedPreferences("FITMangoUsability", 0).edit().putString(EnergyCalculatorSupport.KEY, raw).commit())
                    }
                }
                usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać trybu indywidualnego.") }
        }
    }

    private val energySaveMutex = kotlinx.coroutines.sync.Mutex()
    fun saveCalculatedEnergyProfile(draft: UserProfileEntity, settings: EnergyProfileSettings,
        expectedProfile: UserProfileEntity?, onResult: (String?) -> Unit) {
        if (!energySaveMutex.tryLock()) { onResult("Trwa zapis profilu."); return }
        viewModelScope.launch {
            try {
                val plan = EnergyCalculatorSupport.plan(draft, settings)
                val updated = draft.copy(id = 1, targetCalories = plan.calories, targetProtein = plan.protein,
                    targetCarbs = plan.carbs, targetFat = plan.fat)
                com.example.data.PersonalDataGate.mutex.withLock {
                    val current = repository.userProfile.first()
                    require(current == expectedProfile) { "Profil zmienił się podczas podglądu. Sprawdź aktualne dane i otwórz podgląd ponownie." }
                    val context = getApplication<Application>()
                    val prefs = context.getSharedPreferences("FITMangoUsability", 0)
                    val oldEnergy = prefs.getString(EnergyCalculatorSupport.KEY, null)
                    val oldEffects = prefs.getString(EffectsSupport.KEY, null)
                    val date = java.time.LocalDate.now().toString()
                    val effects = EffectsSupport.read(context)
                    val changed = current == null || current.goal != draft.goal || current.targetCalories != plan.calories ||
                        oldEnergy != EnergyCalculatorSupport.encode(settings)
                    val nextEffects = if (changed) effects.copy(
                        goalChanged = if (draft.goal == "Rekompozycja" && current?.goal == draft.goal) effects.goalChanged else date,
                        lastAdjustment = if (current?.targetCalories != plan.calories || (draft.goal == "Rekompozycja" && changed)) date else effects.lastAdjustment,
                        reviewCheckpoint = null) else effects
                    try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            check(prefs.edit().putString(EnergyCalculatorSupport.KEY, EnergyCalculatorSupport.encode(settings))
                                .putString(EffectsSupport.KEY, EffectsSupport.encode(nextEffects)).commit())
                        }
                        AppDatabase.getDatabase(context).withTransaction {
                            repository.saveUserProfile(updated)
                            if (current == null || current.currentWeightKg != draft.currentWeightKg)
                                repository.insertWeightLog(WeightLogEntity(date = date, weightKg = draft.currentWeightKg))
                        }
                    } catch (e: Exception) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
                            val edit = prefs.edit()
                            if (oldEnergy == null) edit.remove(EnergyCalculatorSupport.KEY) else edit.putString(EnergyCalculatorSupport.KEY, oldEnergy)
                            if (oldEffects == null) edit.remove(EffectsSupport.KEY) else edit.putString(EffectsSupport.KEY, oldEffects)
                            check(edit.commit())
                        }
                        throw e
                    }
                }
                usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się zapisać profilu.") }
            finally { energySaveMutex.unlock() }
        }
    }

    // Compatibility entry point; new UI always displays and explicitly approves the proposal.
    fun updateProfileWithTdee(name: String, age: Int, heightCm: Float, weightKg: Float,
        gender: String, activityLevel: String, goal: String) {
        val current = userProfile.value
        saveCalculatedEnergyProfile((current ?: UserProfileEntity()).copy(name = name, age = age,
            heightCm = heightCm, currentWeightKg = weightKg, gender = gender, activityLevel = activityLevel, goal = goal),
            EnergyCalculatorSupport.read(getApplication<Application>()) ?: EnergyProfileSettings(detailed = false), current) { error ->
                if (error != null) _mealUndoMessage.value = error
            }
    }

    fun deleteBodyMeasurement(id: Long, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                com.example.data.PersonalDataGate.mutex.withLock {
                    val context = getApplication<Application>()
                    val db = AppDatabase.getDatabase(context)
                    val before = MeasurementChangeHistory.snapshot(context)
                    val all = repository.getAllBodyMeasurementsDirect()
                    val row = all.find { it.id == id } ?: error("Pomiar został już usunięty.")
                    val logs = MeasurementRemovalSupport.linkedLogs(row, all.filterNot { it.id == id }, repository.allWeightLogs.first())
                    val previous = MeasurementRemovalSupport.hidden(context)
                    val record = row.healthRecordId?.takeIf { row.source == "HEALTH_CONNECT" && it.isNotBlank() }
                    try {
                        if (record != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            MeasurementRemovalSupport.write(context, previous + record)
                        }
                        db.withTransaction {
                            db.dietaDao().deleteBodyMeasurement(row)
                            logs.forEach { db.dietaDao().deleteWeightLog(it) }
                        }
                        MeasurementChangeHistory.recordBody(context, "Usunięto pomiar ${row.date}", before, MeasurementChangeHistory.snapshot(context))
                    } catch (e: Exception) {
                        if (record != null) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
                            MeasurementRemovalSupport.write(context, previous)
                        }
                        throw e
                    }
                }
                usability.changed(); onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onResult(e.message ?: "Nie udało się usunąć pomiaru.") }
        }
    }

    fun addBodyMeasurement(weightKg: Float, waist: Float, hips: Float, chest: Float, arms: Float, thighs: Float) {
        if (!listOf(weightKg, waist, hips, chest, arms, thighs).all { it.isFinite() && it >= 0 } || weightKg <= 0) return
        viewModelScope.launch {
            try {
                com.example.data.PersonalDataGate.mutex.withLock {
                    val context = getApplication<Application>(); val db = AppDatabase.getDatabase(context)
                    val before = MeasurementChangeHistory.snapshot(context)
                    val date = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
                    db.withTransaction {
                        repository.insertBodyMeasurement(BodyMeasurementEntity(date = date, weightKg = weightKg, waistCm = waist, hipsCm = hips, chestCm = chest, armsCm = arms, thighsCm = thighs))
                        repository.insertWeightLog(WeightLogEntity(date = date, weightKg = weightKg))
                    }
                    MeasurementChangeHistory.recordBody(context, "Dodano pomiar $date", before, MeasurementChangeHistory.snapshot(context))
                }
                usability.changed()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _mealUndoMessage.value = e.message ?: "Nie udało się zapisać pomiaru." }
        }
    }

    fun undoMeasurementChange(id: String, done: (String?) -> Unit) {
        viewModelScope.launch {
            try { MeasurementChangeHistory.undo(id); usability.changed(); done(null) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { done(e.message ?: "Nie udało się cofnąć zmiany.") }
        }
    }

    private fun bodyPhotoStore() = BodyPhotoStore(getApplication<Application>(), AppDatabase.getDatabase(getApplication<Application>()).dietaDao())

    fun addBodyPhoto(frontUri: String, sideUri: String, backUri: String, date: String, done: (String?) -> Unit = {}) {
        bodyPhotoOperation(done) { bodyPhotoStore().add(frontUri, sideUri, backUri, java.time.LocalDate.parse(date)) }
    }
    fun replaceBodyPhoto(id: Long, angle: BodyPhotoAngle, uri: String, done: (String?) -> Unit) {
        bodyPhotoOperation(done) { bodyPhotoStore().replace(id, angle, uri) }
    }
    fun deleteBodyPhoto(id: Long, done: (String?) -> Unit) {
        bodyPhotoOperation(done) { bodyPhotoStore().delete(id) }
    }
    fun secureLegacyBodyPhotos() {
        viewModelScope.launch {
            try { bodyPhotoStore().secureLegacyPhotos() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* Each unavailable photo retains its original reference and repair action. */ }
        }
    }
    private fun bodyPhotoOperation(done: (String?) -> Unit, action: suspend () -> Unit) {
        viewModelScope.launch {
            try { action(); done(null) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { done(e.message ?: "Nie udało się zapisać zdjęć. Wybierz je ponownie.") }
        }
    }
}
