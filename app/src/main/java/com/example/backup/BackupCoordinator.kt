package com.example.backup

import android.app.Application
import android.net.Uri
import com.example.data.AppDatabase
import com.example.viewmodel.HealthConnectCoordinator
import com.example.viewmodel.RecipePhotoQueue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class BackupCoordinator(
    application: Application, private val scope: CoroutineScope,
    private val usability: com.example.viewmodel.UsabilityPreferences,
    private val afterRestore: () -> Unit
) {
    private val database = AppDatabase.getDatabase(application)
    private val service = BackupService(application, database)
    val status = BackupStatusStore(application)
    private var automaticJob: Job? = null
    private val mutex = Mutex()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _stage = MutableStateFlow("")
    val stage = _stage.asStateFlow()
    private val _preview = MutableStateFlow<PreparedBackup?>(null)
    val preview = _preview.asStateFlow()
    private val _hasRecovery = MutableStateFlow(service.recoveryFile.isFile)
    val hasRecovery = _hasRecovery.asStateFlow()

    init {
        scope.launch(Dispatchers.Default) {
            val dao = database.dietaDao()
            val core = kotlinx.coroutines.flow.combine(dao.getAllRecipes(), dao.getAllMealPlans(), dao.getAllRecipeIngredients()) { recipes, meals, ingredients ->
                31 * (31 * recipes.hashCode() + meals.hashCode()) + ingredients.hashCode()
            }
            val media = kotlinx.coroutines.flow.combine(dao.getAllDocuments(), dao.getAllBodyMeasurements(), dao.getAllBodyPhotos()) { documents, measurements, photos ->
                31 * (31 * documents.hashCode() + measurements.hashCode()) + photos.hashCode()
            }
            kotlinx.coroutines.flow.combine(core, media, dao.getAllWeightLogs(), usability.revision) { coreHash, mediaHash, weights, _ ->
                31 * (31 * (31 * coreHash + mediaHash) + weights.hashCode()) + com.example.viewmodel.UsabilityPreferences.export(application).hashCode()
            }.collect { fingerprint ->
                val changed = status.fingerprint(fingerprint)
                if (status.state.value.automatic && (changed || status.pending() || status.state.value.lastAutomatic == 0L)) {
                    automaticJob?.cancel()
                    automaticJob = scope.launch {
                        delay(20_000)
                        while (_busy.value) delay(1000)
                        operation(clearMessage = false) {
                            if (status.state.value.automatic) {
                                val missing = service.saveAutomatic()
                                status.savedAutomatic()
                                if (missing > 0 && _message.value == null) _message.value = "Kopia lokalna zapisana; niedostępne pliki: $missing."
                            }
                        }
                    }
                }
            }
        }
    }

    private fun operation(clearMessage: Boolean = true, block: suspend () -> Unit): Job = scope.launch {
        if (!mutex.tryLock()) return@launch
        _busy.value = true
        if (clearMessage) _message.value = null
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { _message.value = "Nie udało się wykonać operacji: ${e.message ?: "spróbuj ponownie"}" }
        finally { _stage.value = ""; _busy.value = false; _hasRecovery.value = service.recoveryFile.isFile; mutex.unlock() }
    }
    fun export(uri: Uri, password: String) = operation { _message.value = service.export(uri, password); status.exported() }
    fun saveAutomaticNow() = operation {
        val inventory = service.saveAutomaticWithInventory()
        status.savedAutomatic()
        _message.value = "Zapisano kopię na telefonie.\n" + inventory.describe()
    }
    fun saveLocalTo(uri: Uri) = operation {
        service.saveAutomaticWithInventory()
        status.savedAutomatic()
        val inventory = service.exportAutomaticWithInventory(uri)
        status.exported()
        _message.value = "Zapisano kopię w wybranym folderze.\n" + inventory.describe()
        _lastLocalExport.value = uri
    }
    private val _lastLocalExport = MutableStateFlow<Uri?>(null)
    val lastLocalExport = _lastLocalExport.asStateFlow()
    fun exportAutomatic(uri: Uri) = operation {
        val inventory = service.exportAutomaticWithInventory(uri)
        status.exported()
        _message.value = "Zapisano plik kopii automatycznej.\n" + inventory.describe()
    }
    fun prepareAutomatic() = prepare(Uri.fromFile(service.automaticFile))
    private var preparationJob: Job? = null
    fun cancelPreparation() { preparationJob?.cancel() }
    fun prepare(uri: Uri, password: String = ""): Job {
        val job = operation {
        val old = _preview.value; _preview.value = null
        withContext(Dispatchers.IO) { old?.dispose() }
        _stage.value = "Odczyt i odszyfrowywanie pliku…"
        _preview.value = service.prepare(uri, password) { _stage.value = it }
        }
        preparationJob = job
        return job
    }
    fun cancelPreview() { if (!_busy.value) { val old = _preview.value; _preview.value = null; scope.launch(Dispatchers.IO) { old?.dispose() } } }
    fun restore() = operation {
        val prepared = _preview.value ?: error("Najpierw wybierz kopię.")
        _stage.value = "Oczekiwanie na zakończenie synchronizacji…"
        // Lock order matches sync -> database and photos -> database writers.
        com.example.data.PersonalDataGate.mutex.withLock {
            HealthConnectCoordinator.syncMutex.withLock {
                RecipePhotoQueue.mutex.withLock {
                    _stage.value = "Zabezpieczanie i przywracanie danych…"
                    _message.value = service.restore(prepared)
                    afterRestore()
                }
            }
        }
        withContext(Dispatchers.IO) { prepared.dispose() }; _preview.value = null
    }
    fun exportRecovery(uri: Uri) = operation {
        val inventory = service.exportRecoveryWithInventory(uri)
        _message.value = "Zapisano kopię danych sprzed przywrócenia.\n" + inventory.describe()
    }
}
