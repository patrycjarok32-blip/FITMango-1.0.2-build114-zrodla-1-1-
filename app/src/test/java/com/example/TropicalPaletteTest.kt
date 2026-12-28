package com.example

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class TropicalPaletteTest {
    private fun luminance(color: Color): Double {
        fun channel(v: Float): Double = if (v <= .04045f) v.toDouble() / 12.92
            else ((v.toDouble() + .055) / 1.055).pow(2.4)
        return .2126 * channel(color.red) + .7152 * channel(color.green) + .0722 * channel(color.blue)
    }
    private fun contrast(a: Color, b: Color): Double =
        (max(luminance(a), luminance(b)) + .05) / (min(luminance(a), luminance(b)) + .05)

    @Test fun allFiveSectionsHaveDistinctAccentsInEitherTheme() {
        for (light in listOf(true, false)) {
            val accents = TropicalSection.entries.map { tropicalAccent(it, light) }
            assertEquals(5, accents.map { it.primary }.toSet().size)
            assertEquals(5, accents.map { it.container }.toSet().size)
        }
        assertEquals(TropicalSection.DASHBOARD, tropicalSectionForRoute("dashboard"))
        assertEquals(TropicalSection.MEAL_PLAN, tropicalSectionForRoute("meal_plan"))
        assertEquals(TropicalSection.MEAL_PLAN, tropicalSectionForRoute("shopping"))
        assertEquals(TropicalSection.RECIPES, tropicalSectionForRoute("recipes"))
        assertEquals(TropicalSection.RECIPES, tropicalSectionForRoute("recipe_import"))
        assertEquals(TropicalSection.SPORT, tropicalSectionForRoute("sport"))
        assertEquals(TropicalSection.PROFILE, tropicalSectionForRoute("profile"))
        assertEquals(TropicalSection.PROFILE, tropicalSectionForRoute("effects"))
    }

    @Test fun accentLabelsAndSurfacesHaveAtLeastAAContrastInLightAndDark() {
        for (light in listOf(true, false)) {
            val surface = if (light) Color.White else Color(0xFF21382F)
            val base = if (light) lightColorScheme(surface = surface) else darkColorScheme(surface = surface)
            for (section in TropicalSection.entries) {
                val accent = tropicalAccent(section, light)
                val applied = base.withTropicalAccent(accent, light)
                val pairs = listOf(
                    accent.primary to accent.onPrimary,
                    accent.container to accent.onContainer,
                    accent.primary to surface,
                    accent.primary to accent.softSurface,
                    accent.primary to accent.container,
                    applied.onSurfaceVariant to applied.surfaceVariant
                )
                pairs.forEach { (a, b) ->
                    assertTrue("$section / light=$light: ${contrast(a, b)}", contrast(a, b) >= 4.5)
                }
            }
        }
    }

    @Test fun sectionAccentDoesNotChangeNeutralOrErrorRoles() {
        for (light in listOf(true, false)) {
            val base = if (light) lightColorScheme() else darkColorScheme()
            for (section in TropicalSection.entries) {
                val accent = tropicalAccent(section, light)
                val scheme = base.withTropicalAccent(accent, light)
                assertEquals(base.background, scheme.background)
                assertEquals(base.onBackground, scheme.onBackground)
                assertEquals(base.surface, scheme.surface)
                assertEquals(base.onSurface, scheme.onSurface)
                assertEquals(base.error, scheme.error)
                assertEquals(base.onError, scheme.onError)
                assertEquals(base.errorContainer, scheme.errorContainer)
                assertEquals(base.tertiary, scheme.tertiary)
                assertEquals(accent.primary, scheme.primary)
                assertEquals(accent.onContainer, scheme.onSecondaryContainer)
            }
        }
    }
}
