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

    fun packaged(context: Context, exercise: String, stage: Int, thumbnail: Boolean = false): Bitmap? {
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
            ?: packaged(context, exercise, 0, thumbnail)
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
    val source = when {
        ExerciseLibraryImageSource.openArtExercise(exercise) ->
            "Ilustracja Frog Pump: Alex Mollard / Open Exercise Art (CC BY-SA 4.0)" to
                "https://alexmollard.github.io/Open-Exercise-Art/"
        CuratedExercisePhotos.illustrationAsset(exercise, 1) != null ->
            CuratedExercisePhotos.REPDB_CREDIT to "https://repdb.co"
        else -> null
    }
    source?.let { (credit, url) ->
        TextButton(onClick = { runCatching { browser.openUri(url) } }) {
            Text(credit, style = MaterialTheme.typography.labelSmall)
        }
    }
}
