package com.example

import com.example.ui.components.CuratedExercisePhotos
import com.example.ui.components.ExerciseLibraryImageSource
import com.example.ui.components.StrengthExerciseLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseLibraryIllustrationCoverageTest {
    @Test fun knownLibraryExercisesHavePackagedIllustrationExceptUnverifiedVariants() {
        val missing = StrengthExerciseLibrary.exercises.map { it.name }
            .filter { ExerciseLibraryImageSource.assetPath(it, 0) == null }.toSet()
        assertEquals(setOf("Prostowanie tricepsa z gumą"), missing)
        assertEquals("open-exercise-art/frog-pump.png", ExerciseLibraryImageSource.assetPath("Frog pumps", 1))
        assertNull(ExerciseLibraryImageSource.assetPath("Frog pumps", 2))
    }

    @Test fun choosesTheNamedEquipmentAndDoesNotInventASecondFrame() {
        assertEquals("pull-up-start.webp", CuratedExercisePhotos.illustrationAsset("Podciąganie", 1))
        assertEquals("plate-loaded-glute-drive-peak.webp",
            CuratedExercisePhotos.illustrationAsset("Hip thrust na maszynie", 2))
        assertEquals("ohp-start.webp", CuratedExercisePhotos.illustrationAsset("Wyciskanie żołnierskie", 0))
        assertEquals("dumbbell-front-raise-peak.webp",
            CuratedExercisePhotos.illustrationAsset("Unoszenie hantli w przód", 2))
        assertEquals("plank-main.webp", CuratedExercisePhotos.illustrationAsset("Plank", 1))
        assertNull(CuratedExercisePhotos.illustrationAsset("Plank", 2))
        assertNull(CuratedExercisePhotos.illustrationAsset("Wyprost biodra (na stronę)", 0))
    }
}
