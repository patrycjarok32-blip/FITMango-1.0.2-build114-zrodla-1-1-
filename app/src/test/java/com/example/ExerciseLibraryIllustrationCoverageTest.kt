package com.example

import com.example.ui.components.CuratedExercisePhotos
import com.example.ui.components.ExerciseLibraryImageSource
import com.example.ui.components.StrengthExerciseLibrary
import com.example.ui.components.MangoExerciseDiagrams
import com.example.viewmodel.ImportedTrainingPrograms
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseLibraryIllustrationCoverageTest {
    @Test fun allLibraryAndBundledProgramExercisesHaveOfflineVisuals() {
        val names = StrengthExerciseLibrary.exercises.map { it.name } +
            ImportedTrainingPrograms.all.flatMap { it.days }.flatMap { it.exercises }.map { it.name }
        val missing = names.filterNot { ExerciseLibraryImageSource.hasOffline(it) }.toSet()
        assertTrue("Missing offline illustration for $missing", missing.isEmpty())
        assertFalse(ExerciseLibraryImageSource.hasOffline("Nieznana rotacja barku z linką"))
        assertTrue(MangoExerciseDiagrams.equipmentOnly("Wciąganie na wyciągu"))
        assertFalse("Unknown cable movement must never invent phase 2",
            ExerciseLibraryImageSource.hasOffline("Wciąganie na wyciągu", 2))
        assertEquals("open-exercise-art/frog-pump.png", ExerciseLibraryImageSource.assetPath("Frog pumps", 1))
        assertNull(ExerciseLibraryImageSource.assetPath("Frog pumps", 2))
    }

    @Test fun exactAliasesPreserveEquipmentAndDoNotGuessFromSubstring() {
        assertEquals("reverse-lunge-start.webp", CuratedExercisePhotos.illustrationAsset("Zakroki (na stronę)", 0))
        assertEquals("banded-standing-hip-abduction-start.webp",
            CuratedExercisePhotos.illustrationAsset("Odwodzenie z mini band", 0))
        assertEquals("plank-main.webp", CuratedExercisePhotos.illustrationAsset("Plank (60 sekund)", 0))
        assertEquals("dead-bug-peak.webp", CuratedExercisePhotos.illustrationAsset("Dead bug (na stronę)", 2))
        assertEquals("dumbbell-floor-press-start.webp", CuratedExercisePhotos.illustrationAsset("Floor press", 0))
        assertNull(CuratedExercisePhotos.illustrationAsset("Zakroki z nieznanym sprzętem", 0))
        assertNull(CuratedExercisePhotos.illustrationAsset("Odwodzenie z mini band na maszynie", 0))
        assertTrue(MangoExerciseDiagrams.has("Prostowanie tricepsa z gumą", 2))
        assertTrue(MangoExerciseDiagrams.has("Side lying z gumą (na nogę)", 2))
        assertTrue(MangoExerciseDiagrams.has("Wyprost biodra z gumą", 2))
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
