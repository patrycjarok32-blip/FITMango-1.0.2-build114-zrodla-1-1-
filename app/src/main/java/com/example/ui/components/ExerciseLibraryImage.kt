package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object ExerciseLibraryImageSource {
    private const val FROG_PUMP = "open-exercise-art/frog-pump.png"

    fun openArtExercise(exercise: String): Boolean = exercise.trim().equals("Frog pumps", ignoreCase = true)

    fun assetPath(exercise: String, stage: Int): String? = when {
        openArtExercise(exercise) && stage in 0..1 -> FROG_PUMP
        else -> CuratedExercisePhotos.illustrationAsset(exercise, stage)?.let { "repdb/$it" }
    }

    fun hasOffline(exercise: String, stage: Int = 0): Boolean =
        MangoExerciseDiagrams.has(exercise, stage) || assetPath(exercise, stage) != null

    /** Exact, user-selected variant wins, but a home-safe example is available
     * before a selection. Do not reinterpret arbitrary saved/custom names. */
    fun variants(exercise: String): List<String> = when (CuratedExercisePhotos.mediaKey(exercise)) {
        "wyprost biodra" -> listOf("Wyprost biodra z gumą", "Wyprost biodra w klęku", "Wyprost biodra na wyciągu")
        "narciarz" -> listOf("Narciarz z gumą", "Narciarz na wyciągu")
        "odwodzenie z mini band" -> listOf("Odwodzenie mini band stojąc", "Odwodzenie mini band siedząc")
        "kick back" -> listOf("Wyprost biodra w klęku", "Wyprost biodra z gumą", "Wyprost biodra na wyciągu")
        else -> emptyList()
    }

    fun mediaExercise(context: Context, exercise: String): String {
        val allowed = variants(exercise)
        if (allowed.isEmpty()) return exercise
        val selected = context.getSharedPreferences("FITMangoTechniqueVariants", Context.MODE_PRIVATE)
            .getString(exercise, null)
        return selected?.takeIf { it in allowed } ?: allowed.first()
    }

    fun mediaCaption(exercise: String): String? = MangoExerciseDiagrams.label(exercise)
        ?: when (CuratedExercisePhotos.mediaKey(exercise)) {
            "odwodzenie mini band stojąc", "odwodzenie z mini band" -> "Mini band • stojąc"
            "odwodzenie mini band siedząc" -> "Mini band • siedząc"
            "wyprost biodra w klęku" -> "Wariant w klęku"
            "wyprost biodra na wyciągu" -> "Wariant na wyciągu"
            "narciarz na wyciągu" -> "Wariant na wyciągu"
            "floor press" -> "Wariant z hantlami"
            "wiosłowanie w opadzie tułowia" -> "Wariant z hantlami"
            else -> null
        }

    fun packaged(context: Context, exercise: String, stage: Int, thumbnail: Boolean = false): Bitmap? {
        MangoExerciseDiagrams.draw(exercise, stage, thumbnail)?.let { return it }
        val asset = assetPath(exercise, stage) ?: return null
        val options = BitmapFactory.Options().apply { inSampleSize = if (thumbnail) 4 else 1 }
        return runCatching {
            context.assets.open(asset).use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull()
    }

    fun technique(context: Context, exercise: String, mediaExercise: String, step: Int): Bitmap? =
        OfflineExercisePhotos.load(context, exercise, step)
            ?: ExercisePhotoStore.load(context, exercise, step + 1)
            ?: packaged(context, mediaExercise, step + 1)
            ?: if (step == 0) ExercisePhotoStore.load(context, exercise) else null

    fun preview(context: Context, exercise: String, thumbnail: Boolean = false): Bitmap? =
        ExercisePhotoStore.load(context, exercise)
            ?: OfflineExercisePhotos.load(context, exercise, 0)
            ?: ExercisePhotoStore.load(context, exercise, 1)
            ?: OfflineExercisePhotos.load(context, exercise, 1)
            ?: ExercisePhotoStore.load(context, exercise, 2)
            ?: packaged(context, mediaExercise(context, exercise), 0, thumbnail)
}

@Composable
internal fun ExerciseLibraryImage(exercise: StrengthExercise, modifier: Modifier, thumbnail: Boolean) {
    val context = LocalContext.current
    val picture by produceState<Bitmap?>(null, context, exercise.name, thumbnail) {
        value = withContext(Dispatchers.IO) {
            ExerciseLibraryImageSource.preview(context, exercise.name, thumbnail)
        }
    }
    val image = picture
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer) {
        if (image != null) Image(image.asImageBitmap(),
            contentDescription = if (thumbnail) null else "Ilustracja ćwiczenia: ${exercise.name}",
            modifier = Modifier.fillMaxSize().testTag("exercise_library_real_image"),
            contentScale = ContentScale.Fit)
        else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Text(SportExerciseIcons.forGroup(exercise.group), style = MaterialTheme.typography.headlineSmall)
            Text(if (thumbnail) "Brak zdjęcia" else "Brak ilustracji offline",
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun ExerciseLibraryImageCredit(exercise: String) {
    val browser = androidx.compose.ui.platform.LocalUriHandler.current
    val context = LocalContext.current
    val resolved = ExerciseLibraryImageSource.mediaExercise(context, exercise)
    if (MangoExerciseDiagrams.has(resolved)) {
        Text(MangoExerciseDiagrams.CREDIT, style = MaterialTheme.typography.labelSmall)
        return
    }
    val source = when {
        ExerciseLibraryImageSource.openArtExercise(resolved) ->
            "Ilustracja Frog Pump: Alex Mollard / Open Exercise Art (CC BY-SA 4.0)" to
                "https://alexmollard.github.io/Open-Exercise-Art/"
        CuratedExercisePhotos.illustrationAsset(resolved, 1) != null ->
            CuratedExercisePhotos.REPDB_CREDIT to "https://repdb.co"
        else -> null
    }
    source?.let { (credit, url) ->
        TextButton(onClick = { runCatching { browser.openUri(url) } }) {
            Text(credit, style = MaterialTheme.typography.labelSmall)
        }
    }
}
