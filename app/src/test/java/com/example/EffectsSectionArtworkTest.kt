package com.example

import com.example.ui.components.fitMangoDecorativeResource
import com.example.ui.components.sectionArtwork
import org.junit.Assert.assertEquals
import org.junit.Test

class EffectsSectionArtworkTest {
    @Test fun threeMangoMascotsAreDistinctPackagedArtworkNotFallbackIcons() {
        val resources = listOf(R.drawable.fit_mango_3d_strength, R.drawable.fit_mango_3d_meals, R.drawable.fit_mango_3d_recovery)
        assertEquals(3, resources.toSet().size)
        resources.forEach { assertEquals(it, fitMangoDecorativeResource(it)) }
    }

    @Test fun monthlySportPostcardUsesSportMedalNotChefHat() {
        assertEquals(R.drawable.fit_clay_medal, fitMangoDecorativeResource(sectionArtwork("sport_monthly_postcard")))
    }

    @Test fun progressSectionsUseDifferentCeramicArtworkInsteadOfTheRecipeFallback() {
        val expected = mapOf(
            "effects_ai" to R.drawable.fit_clay_ai,
            "effects_reduction" to R.drawable.fit_clay_reduction,
            "effects_quality" to R.drawable.fit_clay_document,
            "effects_cycle" to R.drawable.fit_clay_calendar,
            "effects_energy" to R.drawable.fit_clay_fire,
            "effects_week" to R.drawable.fit_clay_progress,
            "effects_wellbeing" to R.drawable.fit_clay_health,
            "effects_band" to R.drawable.fit_clay_weight,
        )
        val actual = expected.keys.associateWith { fitMangoDecorativeResource(sectionArtwork(it)) }
        assertEquals(expected, actual)
        assertEquals(expected.size, actual.values.toSet().size)
    }
}
