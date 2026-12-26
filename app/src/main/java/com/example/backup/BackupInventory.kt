package com.example.backup

import com.example.viewmodel.ActivityRecoverySupport
import com.example.viewmodel.SportsSupport
import com.example.viewmodel.WorkoutSessionStore
import org.json.JSONArray
import org.json.JSONObject

/** Read-only counts from the exact manifest that was written or authenticated, never live UI state.
 * Keys are represented ONLY by presence flags; no names, URIs or secret values leave the archive. */
data class BackupInventory internal constructor(
    val recipes: Int, val mealEntries: Int, val eatenMeals: Int,
    val measurements: Int, val weightEntries: Int, val photoEntries: Int, val documents: Int,
    val workoutSessions: Int?, val finishedWorkouts: Int?, val completedWorkoutSets: Int?,
    val journalSets: Int?, val plannedSessions: Int?, val importedActivities: Int?,
    val dailyActivityEntries: Int?, val healthSummaries: Int,
    val assets: Int, val missingAssets: Int,
    val encrypted: Boolean, val geminiIncluded: Boolean, val pixabayIncluded: Boolean, val huggingFaceIncluded: Boolean
) {
    fun lines(): List<String> = buildList {
        add("Przepisy: $recipes • posiłki: $mealEntries (zjedzone: $eatenMeals)")
        add("Pomiary: $measurements • ważenia: $weightEntries")
        add("Wpisy zdjęć sylwetki: $photoEntries • dokumenty: $documents")
        if (workoutSessions != null) add("Sesje siłowe: $workoutSessions (ukończone: $finishedWorkouts) • wykonane serie: $completedWorkoutSets")
        else add("Sesje siłowe: brak sekcji w kopii")
        if (journalSets != null) {
            add("Serie w dzienniku: $journalSets • sesje w planie: $plannedSessions")
            add("Zaimportowane wpisy aktywności: $importedActivities • dni aktywności/snu: $dailyActivityEntries")
        } else add("Dziennik sportowy: brak sekcji w kopii")
        add("Podsumowania Health Connect: $healthSummaries • połącz ponownie po przywróceniu")
        add("Załączniki zapisane w pliku: $assets" + if (missingAssets > 0)
            " • niedostępne: $missingAssets" else "")
        if (missingAssets > 0) add("Brakujące pliki nie zostały dołączone. Zapisane teksty i pozostałe wpisy pozostają w kopii.")
        if (encrypted) {
            fun yesNo(value: Boolean) = if (value) "tak" else "nie"
            add("Klucze w kopii: Gemini ${yesNo(geminiIncluded)} • Pixabay ${yesNo(pixabayIncluded)} • Hugging Face ${yesNo(huggingFaceIncluded)}")
            add("Brak klucza w pliku nie usuwa obecnego klucza przy przywracaniu.")
        } else add("Kopia bez hasła: bez kluczy API.")
    }

    fun describe(): String = lines().joinToString("\n")

    companion object {
        internal fun from(archive: BackupArchive, encrypted: Boolean): BackupInventory {
            val data = archive.data
            val usability = if (archive.usability.isBlank()) JSONObject() else JSONObject(archive.usability)
            val sports = if (usability.has(SportsSupport.KEY)) SportsSupport.decode(usability.getString(SportsSupport.KEY)) else null
            val workouts = if (usability.has("strength_workouts_v1")) {
                val raw = usability.getString("strength_workouts_v1")
                WorkoutSessionStore.validateRaw(raw)
                val array = JSONArray(raw)
                (0 until array.length()).map(array::getJSONObject)
            } else null
            val completedSets = workouts?.sumOf { workout ->
                val entries = workout.getJSONArray("entries")
                (0 until entries.length()).count { entries.getJSONObject(it).getBoolean("done") }
            }
            return BackupInventory(
                data.recipes.size, data.meals.size, data.meals.count { it.isCompleted },
                data.measurements.size, data.weights.size, data.photos.size, data.documents.size,
                workouts?.size, workouts?.count { it.optLong("ended", 0L) > 0L }, completedSets,
                sports?.sets?.size, sports?.plans?.count { !it.rest },
                sports?.history?.count { !ActivityRecoverySupport.manual(it) }, sports?.daily?.size, data.health.size,
                archive.assets.size, archive.missingFiles.distinct().size,
                encrypted, encrypted && archive.geminiKey.isNotBlank(), encrypted && archive.pixabayKey.isNotBlank(),
                encrypted && archive.photoAiKey.isNotBlank()
            )
        }
    }
}
