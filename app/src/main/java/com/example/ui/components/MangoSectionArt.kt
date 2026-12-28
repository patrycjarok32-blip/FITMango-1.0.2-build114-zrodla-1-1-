package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.*

/** Packaged 3D artwork: one consistent size and soft halo, no network or animation loop. */
@Composable
fun MangoSectionArt(resource: Int, accent: Color, size: Dp = 48.dp) {
    Box(Modifier.size(size).background(accent.copy(alpha = if (MangoAppearance.light) .16f else .24f), CircleShape),
        contentAlignment = Alignment.Center) {
        FitMangoAssetIcon(resource, contentDescription = null, modifier = Modifier.size(size * .82f))
    }
}

fun sectionArtwork(id: String): Int = when (id) {
    "calories" -> R.drawable.fit_icon_meal
    "produce" -> R.drawable.fit_icon_vegetable
    "water" -> R.drawable.fit_icon_water
    "health" -> R.drawable.fit_icon_health
    "sport" -> R.drawable.fit_icon_mass
    "effects", "effects_week", "weekly_summary" -> R.drawable.fit_icon_progress
    "effects_reduction" -> R.drawable.fit_icon_reduction
    "effects_quality" -> R.drawable.fit_icon_document
    "effects_cycle" -> R.drawable.fit_icon_calendar
    "effects_energy" -> R.drawable.fit_icon_fire
    "effects_wellbeing" -> R.drawable.fit_icon_health
    "effects_band" -> R.drawable.fit_icon_weight
    "ai", "effects_ai", "gemini", "analysis", "motion" -> R.drawable.fit_icon_ai
    "tools", "photos" -> R.drawable.fit_icon_camera
    "day_history", "reminder_settings" -> R.drawable.fit_icon_calendar
    // Meal-planner tools: the IDs come from the cards in Jadłospis → Narzędzia.
    "change_history" -> R.drawable.fit_icon_clock
    "nutrition_attention" -> R.drawable.fit_icon_document
    "saved_meal_sets" -> R.drawable.fit_icon_favorite
    "quick_meals" -> R.drawable.fit_icon_shopping
    "challenges", "sport_monthly_postcard" -> R.drawable.fit_clay_medal
    "calculator", "body_photos" -> R.drawable.fit_icon_profile
    "measurements", "renpho" -> R.drawable.fit_icon_measure
    "backup" -> R.drawable.fit_icon_document
    else -> R.drawable.fit_icon_recipes
}

fun sectionArtworkAccent(id: String): Color = when (id) {
    "water" -> WaterAccent
    "tools", "photos" -> MangoCoral
    "produce", "health", "sport" -> MangoMint
    "effects", "effects_week", "weekly_summary", "sport_monthly_postcard" -> LeafGreen
    "effects_quality" -> WaterAccent
    "effects_cycle", "effects_ai" -> MangoLavender
    "effects_energy" -> JuicyOrange
    "effects_wellbeing" -> MangoCoral
    "effects_reduction", "effects_band" -> MangoMint
    "ai", "gemini", "analysis", "motion" -> JuicyOrange
    "backup", "reminder_settings", "saved_meal_sets" -> MangoCoral
    "change_history" -> MangoLavender
    "nutrition_attention" -> WaterAccent
    "quick_meals" -> MangoMint
    else -> MangoYellow
}


@Composable
fun MangoIllustratedTitle(resource: Int, size: Dp = 28.dp, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FitMangoAssetIcon(resource, modifier = Modifier.size(size))
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { content() }
    }
}
