package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AvailableStrengthLoadsTest {
    @Test fun userEnteredLoadsValidateAndRoundTripWithoutChangingPlanOrHistory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val original = SportsData(plans = listOf(SportPlan("2026-12-26", "LEGS", false,
            listOf(PlannedExercise("Wiosło", 3, 10)), sessionId = "plan")),
            sets = listOf(SportSet("set", "2026-12-25", "Wiosło", 10, 20.0, 1000)))
        val values = requireNotNull(AvailableStrengthLoads.parse("20; 20,5 21; 20,5; 25"))
        assertEquals(listOf(20.0, 20.5, 21.0, 25.0), values)
        val revised = AvailableStrengthLoads.update(original, " WiOSŁO ", values)
        SportsSupport.write(context, revised)
        val loaded = SportsSupport.read(context)
        assertEquals(values, AvailableStrengthLoads.forExercise(loaded, "wiosło"))
        assertEquals(original, loaded.copy(availableExerciseLoads = emptyMap()))
        assertTrue(AvailableStrengthLoads.forExercise(loaded, "Przysiad").isEmpty())
        assertEquals(original, AvailableStrengthLoads.update(loaded, "wiosło", emptyList()))
        assertTrue(SportsSupport.decode("""{"plans":[]}""").availableExerciseLoads.isEmpty())
        for (invalid in listOf("-2", "NaN", "2001", "2,3,4", "1e2", "five", (1..81).joinToString(";")))
            assertNull(invalid, AvailableStrengthLoads.parse(invalid))
    }

    @Test fun equipmentCanOnlyNarrowTheExistingSafeHint() {
        val hint = StrengthLoadProgression.Hint("increase", "evidence", emptyList(), 20.0, 21.0)
        val actual = AvailableStrengthLoads.adjustHint(hint, listOf(20.0, 20.5, 21.0, 22.5))
        assertEquals(20.5, actual.ceilingKg ?: -1.0, 0.0)
        assertEquals("Rozważ 20,5 kg przy dobrej technice i bez bólu.", actual.quickAdvice)
        assertNull(AvailableStrengthLoads.adjustHint(hint, listOf(20.0, 22.5)).ceilingKg)
        assertNull(AvailableStrengthLoads.adjustHint(hint, listOf(20.5, 21.0)).ceilingKg)
        val hold = hint.copy(action = "hold", ceilingKg = null, currentRir = 1)
        assertEquals(hold, AvailableStrengthLoads.adjustHint(hold, listOf(20.0, 20.5)))
        assertEquals(hint, AvailableStrengthLoads.adjustHint(hint, emptyList()))
    }
}
