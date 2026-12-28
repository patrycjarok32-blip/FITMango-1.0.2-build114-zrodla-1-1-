package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Section colors are presentation only; success, warning, macro and exercise category colors remain independent. */
internal enum class TropicalSection { DASHBOARD, MEAL_PLAN, RECIPES, SPORT, PROFILE }

@Immutable
internal data class TropicalAccent(
    val primary: Color,
    val onPrimary: Color,
    val container: Color,
    val onContainer: Color,
    val softSurface: Color
)

/** The ink and its backgrounds were chosen as pairs for contrast, not alpha-tinted white labels. */
internal fun tropicalAccent(section: TropicalSection, light: Boolean): TropicalAccent = when (section) {
        TropicalSection.DASHBOARD -> if (light) TropicalAccent(
            Color(0xFF126B63), Color(0xFFFFFFFF), Color(0xFFCAEFE5), Color(0xFF174B46), Color(0xFFEAF7F3))
            else TropicalAccent(Color(0xFF70E1D0), Color(0xFF103C36), Color(0xFF214E49), Color(0xFFB4F3E8), Color(0xFF233F3A))
        TropicalSection.MEAL_PLAN -> if (light) TropicalAccent(
            Color(0xFFA44800), Color(0xFFFFFFFF), Color(0xFFFFE3C3), Color(0xFF743700), Color(0xFFFFF4E4))
            else TropicalAccent(Color(0xFFFFD08F), Color(0xFF4A2400), Color(0xFF5A3618), Color(0xFFFFE4C2), Color(0xFF3A3025))
        TropicalSection.RECIPES -> if (light) TropicalAccent(
            Color(0xFF7B5600), Color(0xFFFFFFFF), Color(0xFFFFF1B8), Color(0xFF593F00), Color(0xFFFFF8E5))
            else TropicalAccent(Color(0xFFF9DB78), Color(0xFF332300), Color(0xFF514519), Color(0xFFFFECB0), Color(0xFF3B3727))
        TropicalSection.SPORT -> if (light) TropicalAccent(
            Color(0xFFA43F32), Color(0xFFFFFFFF), Color(0xFFFFE0D8), Color(0xFF772B22), Color(0xFFFFF1EC))
            else TropicalAccent(Color(0xFFFFB5A6), Color(0xFF4E1F1A), Color(0xFF65382F), Color(0xFFFFDAD1), Color(0xFF3E302B))
        TropicalSection.PROFILE -> if (light) TropicalAccent(
            Color(0xFF6842AE), Color(0xFFFFFFFF), Color(0xFFE9DFFF), Color(0xFF41276F), Color(0xFFF5EFFF))
            else TropicalAccent(Color(0xFFD4B8FF), Color(0xFF30174E), Color(0xFF4D366C), Color(0xFFF0E0FF), Color(0xFF352D46))
}

internal fun tropicalSectionForRoute(route: String?): TropicalSection = when (route) {
    "meal_plan", "shopping", "nutrition_fix", "barcode_scanner", "product_photo" -> TropicalSection.MEAL_PLAN
    "recipes", "recipe_import", "documents" -> TropicalSection.RECIPES
    "sport" -> TropicalSection.SPORT
    "profile", "body_photos", "measurements", "effects", "ai_coach" -> TropicalSection.PROFILE
    else -> TropicalSection.DASHBOARD
}

/** Keep neutral surfaces and status/error roles intact; only highlights and gently tinted cards vary. */
internal fun ColorScheme.withTropicalAccent(accent: TropicalAccent, light: Boolean): ColorScheme = copy(
    primary = accent.primary,
    onPrimary = accent.onPrimary,
    primaryContainer = accent.container,
    onPrimaryContainer = accent.onContainer,
    secondary = accent.primary,
    onSecondary = accent.onPrimary,
    secondaryContainer = accent.container,
    onSecondaryContainer = accent.onContainer,
    surfaceVariant = accent.softSurface,
    onSurfaceVariant = if (light) Color(0xFF4C655A) else Color(0xFFD0E0D5),
    surfaceTint = accent.primary,
    surfaceContainerHigh = accent.softSurface,
    surfaceContainerHighest = accent.softSurface
)

/** Local to each primary destination, so buttons and selected cards match the current section. */
@Composable
internal fun TropicalSectionTheme(section: TropicalSection, content: @Composable () -> Unit) {
    val light = MangoAppearance.light
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.withTropicalAccent(tropicalAccent(section, light), light),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content
    )
}
