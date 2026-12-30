package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.viewmodel.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Draw thumbnails only from exact, existing offline assets or approved local exercise photos.
 *  No network lookup, no generic or misleading exercise pose, including unrecognized imports. */
@Composable
internal fun CompactExerciseIllustration(exercise: String, modifier: Modifier) {
    val context = LocalContext.current
    // A key replaces the entire state when changing the exercise so a late old bitmap
    // cannot momentarily be shown next to another exercise.
    val media = ExerciseLibraryImageSource.mediaExercise(context, exercise)
    key(context, exercise, media) {
        val picture by produceState<Pair<Boolean, Bitmap?>>(false to null) {
            value = true to withContext(Dispatchers.IO) {
                ExerciseLibraryImageSource.preview(context, exercise, thumbnail = true)
            }
        }
        Surface(modifier = modifier, shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface) {
            val image = picture.second
            if (image != null) Image(image.asImageBitmap(),
                contentDescription = "Ilustracja offline: $exercise",
                modifier = Modifier.fillMaxSize().padding(3.dp).testTag("compact_exercise_real_image"),
                contentScale = ContentScale.Fit)
            else Column(Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.Image, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                Text(if (picture.first) "Brak zdjęcia" else "Wczytuję",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** Compact summary of the selected plan; targets come from exercise identities, not plan titles.
 *  A blank or rest plan produces nothing. Unknown muscle mappings remain visibly unknown. */
@Composable
internal fun StrengthPlanPreview(plan: SportPlan, modifier: Modifier = Modifier) {
    if (plan.rest || plan.exercises.isEmpty()) return
    var expanded by rememberSaveable(plan.date, plan.sessionId, plan.title) { mutableStateOf(false) }
    val context = LocalContext.current
    val groups = remember(plan.exercises) { plan.exercises.map { TrainingMapSupport.groupFor(it.name) }.distinct() }
    val visible = if (expanded) plan.exercises else plan.exercises.take(3)
    Column(modifier.fillMaxWidth().testTag("strength_plan_preview"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Partie: " + groups.joinToString(" • ") { it.label },
            modifier = Modifier.testTag("strength_plan_groups"), style = MaterialTheme.typography.labelMedium)
        visible.chunked(3).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { col, exercise ->
                    val index = rowIndex * 3 + col
                    Column(Modifier.weight(1f).testTag("strength_plan_exercise_$index"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        CompactExerciseIllustration(exercise.name, Modifier.fillMaxWidth().height(58.dp))
                        Text(exercise.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall)
                        Text(TrainingMapSupport.groupFor(exercise.name).label,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        ExerciseLibraryImageSource.mediaCaption(
                            ExerciseLibraryImageSource.mediaExercise(context, exercise.name)
                        )?.let { Text(it, maxLines = if (expanded) 3 else 2,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (expanded) Text("${exercise.sets} × ${exercise.reps}",
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val media = visible.map { ExerciseLibraryImageSource.mediaExercise(context, it.name) }
        if (media.any { !MangoExerciseDiagrams.has(it) && CuratedExercisePhotos.illustrationAsset(it, 0) != null }) {
            Text(CuratedExercisePhotos.REPDB_CREDIT, style = MaterialTheme.typography.labelSmall)
        }
        if (media.any { MangoExerciseDiagrams.has(it) }) {
            Text(MangoExerciseDiagrams.CREDIT, style = MaterialTheme.typography.labelSmall)
        }
        if (media.any { ExerciseLibraryImageSource.openArtExercise(it) }) {
            Text("Frog Pump: Alex Mollard / Open Exercise Art • CC BY-SA 4.0",
                style = MaterialTheme.typography.labelSmall)
        }
        if (plan.exercises.size > 3) TextButton(onClick = { expanded = !expanded },
            modifier = Modifier.testTag("strength_plan_expand")) {
            Text(if (expanded) "Zwiń ćwiczenia" else "Pokaż pozostałe (${plan.exercises.size - 3})")
        }
    }
}

/** Read-only coaching, existing evidence only. Recovery is never represented as a precise body score. */
internal object MangoStrengthSessionCue {
    fun before(plan: SportPlan, day: LocalDate, today: LocalDate, workouts: List<WorkoutSession>,
        data: SportsData, recovery: SportRecoveryAssessment.Result?, before: Long = System.currentTimeMillis()): String? {
        if (plan.rest || plan.exercises.isEmpty()) return null
        if (day != today) return "Gotowość i obciążenie ocenimy w dniu treningu."
        val first = plan.exercises.first()
        val latest = WorkoutSetSupport.previousActualLoadBefore(data, workouts, first.name, today.toString(), before)
            ?.takeIf { it.kg.isFinite() && it.kg in 0.0..2000.0 && it.reps in 1..1000 }
        return when (recovery?.recommendation ?: SportRecoveryAssessment.Recommendation.UNKNOWN) {
            SportRecoveryAssessment.Recommendation.REST ->
                "Rozważ odpoczynek od mocnego wysiłku. " + (recovery?.cautionReason ?: "Sygnał słabszej regeneracji.")
            SportRecoveryAssessment.Recommendation.LIGHT ->
                "Rozważ lżejszą sesję lub spokojne cardio; dziś bez zwiększania ciężaru."
            SportRecoveryAssessment.Recommendation.UNKNOWN ->
                latest?.let {
                    "Niepełne odczyty regeneracji. ${first.name}: ostatnio ${StrengthLoadProgression.kg(it.kg)} kg × ${it.reps}; bez podwyżki."
                } ?: "Brak pełnych danych o regeneracji i ciężarze. Zacznij komfortowo, bez testu maksimum."
            SportRecoveryAssessment.Recommendation.NORMAL -> {
                val loads = AvailableStrengthLoads.forExercise(data, first.name)
                val hint = AvailableStrengthLoads.adjustHint(
                    StrengthLoadProgression.withRecovery(
                        StrengthLoadProgression.evaluate(first.name, first.sets, first.reps, workouts, today,
                            before = before, latestActual = latest),
                        recovery), loads)
                "${first.name}: ${hint.quickAdvice}"
            }
        }
    }

    /** Reuses the actual saved-session, RIR and recovery-based treadmill choice. No timer/record
     *  is started and rest always remains an acceptable alternative. */
    fun after(plan: PostStrengthTreadmill.Plan): String = when (plan.variant) {
        PostStrengthTreadmill.Variant.HARD ->
            "Dziś odpoczynek lub bardzo spokojny marsz do 20 min, jeśli czujesz się dobrze."
        else -> "Jeśli czujesz się dobrze: dopasowany marsz do 20 min lub film z trenerem. Możesz też odpocząć."
    }
}

@Composable
internal fun MangoStrengthPreparation(plan: SportPlan, day: LocalDate, today: LocalDate,
    workouts: List<WorkoutSession>, data: SportsData, recovery: SportRecoveryAssessment.Result?) {
    val message = remember(plan, day, today, workouts, data.sets, data.availableExerciseLoads, recovery) {
        MangoStrengthSessionCue.before(plan, day, today, workouts, data, recovery)
    } ?: return
    Text("Mango Trener: $message", style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().testTag("mango_pre_strength_cue"))
}
