package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

internal enum class SportClayArt(val drawable: Int) {
    DUMBBELL(R.drawable.sport_clay_strength),
    RUNNING_SHOE(R.drawable.sport_clay_run),
    WATCH(R.drawable.sport_clay_watch),
}

internal fun sportClayFor(glyph: SportGlyph): SportClayArt? = when (glyph) {
    SportGlyph.STRENGTH, SportGlyph.LEGS, SportGlyph.PULL, SportGlyph.PUSH, SportGlyph.CORE ->
        SportClayArt.DUMBBELL
    SportGlyph.RUN, SportGlyph.TREADMILL, SportGlyph.WALK -> SportClayArt.RUNNING_SHOE
    else -> null
}

/** Decorative offline rendering: the adjacent card title already describes the content. */
@Composable
internal fun SportClaySticker(art: SportClayArt, size: Dp = 48.dp) {
    Image(
        painter = painterResource(art.drawable),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}
