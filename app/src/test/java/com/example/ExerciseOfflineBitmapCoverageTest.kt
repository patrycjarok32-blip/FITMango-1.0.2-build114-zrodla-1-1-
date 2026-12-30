package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.ExerciseLibraryImageSource
import com.example.ui.components.MangoExerciseDiagrams
import com.example.ui.components.StrengthExerciseLibrary
import com.example.viewmodel.ImportedTrainingPrograms
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseOfflineBitmapCoverageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun actualPreviewCanDecodeEveryLibraryAndImportedPlanVisual() {
        val all = StrengthExerciseLibrary.exercises.map { it.name } +
            ImportedTrainingPrograms.all.flatMap { it.days }.flatMap { it.exercises }.map { it.name }
        all.distinct().forEach { name ->
            val bitmap = ExerciseLibraryImageSource.preview(context, name, thumbnail = true)
            assertNotNull("Missing decoded bitmap: $name", bitmap)
            requireNotNull(bitmap).let {
                assertTrue("Invalid bitmap dimensions: $name", it.width > 0 && it.height > 0)
                it.recycle()
            }
        }
        assertNull(ExerciseLibraryImageSource.preview(context, "Unikalny nieznany wariant z linką XYZ"))
    }

    @Test fun chosenEquipmentAndOriginalDiagramPhasesStayDistinct() {
        val name = "Wyprost biodra (na stronę)"
        val prefs = context.getSharedPreferences("FITMangoTechniqueVariants", Context.MODE_PRIVATE)
        prefs.edit().remove(name).commit()
        try {
            assertEquals("Wyprost biodra z gumą", ExerciseLibraryImageSource.mediaExercise(context, name))
            val start = requireNotNull(ExerciseLibraryImageSource.technique(context, name, "Wyprost biodra z gumą", 0))
            val end = requireNotNull(ExerciseLibraryImageSource.technique(context, name, "Wyprost biodra z gumą", 1))
            assertFalse(start.sameAs(end))
            assertTrue("The diagram must contain multiple non-background colours", varied(start))
            start.recycle(); end.recycle()
            prefs.edit().putString(name, "Wyprost biodra na wyciągu").commit()
            assertEquals("Wyprost biodra na wyciągu", ExerciseLibraryImageSource.mediaExercise(context, name))
            val cable = ExerciseLibraryImageSource.preview(context, name, thumbnail = true)
            assertNotNull(cable)
            cable?.recycle()
            prefs.edit().putString(name, "Wymyślony sprzęt").commit()
            assertEquals("Wyprost biodra z gumą", ExerciseLibraryImageSource.mediaExercise(context, name))
        } finally {
            prefs.edit().remove(name).commit()
        }
    }

    private fun varied(bitmap: Bitmap): Boolean {
        val colors = mutableSetOf<Int>()
        for (y in 0 until bitmap.height step 7) for (x in 0 until bitmap.width step 7)
            colors.add(bitmap.getPixel(x, y))
        return colors.size >= 5
    }
}
