package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.viewmodel.TodaySessionKind
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportSessionPresentation
import com.example.viewmodel.SportRecordDisplay
import java.util.Locale

internal enum class SportGlyph {
    TODAY, PLAN, STRENGTH, PROGRESS, RUN, BIKE, MOBILITY, CARDIO, WALK, TREADMILL, OTHER, REST, LEGS, PULL, PUSH, CORE,
    WATCH, ROWING, ELLIPTICAL, STAIRS, SWIMMING, DANCE, YOGA, PILATES, HIIT, HIKING, STATIONARY_BIKE,
    RACKET, BALL, BOXING, SKI, SKATE, JUMP_ROPE
}

internal fun sportGlyph(kind: TodaySessionKind) = when (kind) {
    TodaySessionKind.STRENGTH -> SportGlyph.STRENGTH
    TodaySessionKind.RUN -> SportGlyph.RUN
    TodaySessionKind.BIKE -> SportGlyph.BIKE
    TodaySessionKind.MOBILITY -> SportGlyph.MOBILITY
    TodaySessionKind.CARDIO -> SportGlyph.CARDIO
    TodaySessionKind.WALK -> SportGlyph.WALK
    TodaySessionKind.TREADMILL -> SportGlyph.TREADMILL
    TodaySessionKind.OTHER -> SportGlyph.OTHER
}

/** Visual identity is more detailed than the plan-matching categories.
 * Never change Health Connect type, metrics or links just to choose an icon. */
internal fun sportRecordGlyph(record: SportSession): SportGlyph {
    val type = SportSessionPresentation.typeKey(record.activityType)
    val exact = when (type) {
        "ROWING_MACHINE", "ROWING" -> SportGlyph.ROWING
        "ELLIPTICAL" -> SportGlyph.ELLIPTICAL
        "STAIR_CLIMBING", "STAIR_CLIMBING_MACHINE" -> SportGlyph.STAIRS
        "SWIMMING_POOL", "SWIMMING_OPEN_WATER" -> SportGlyph.SWIMMING
        "DANCING" -> SportGlyph.DANCE
        "YOGA" -> SportGlyph.YOGA
        "PILATES" -> SportGlyph.PILATES
        "HIGH_INTENSITY_INTERVAL_TRAINING" -> SportGlyph.HIIT
        "HIKING" -> SportGlyph.HIKING
        "BIKING_STATIONARY" -> SportGlyph.STATIONARY_BIKE
        "BADMINTON", "TENNIS", "TABLE_TENNIS", "SQUASH", "RACQUETBALL", "PICKLEBALL" -> SportGlyph.RACKET
        "BASKETBALL", "SOCCER", "VOLLEYBALL", "BASEBALL", "SOFTBALL", "FOOTBALL_AMERICAN", "FOOTBALL_AUSTRALIAN", "HANDBALL", "RUGBY", "WATER_POLO" -> SportGlyph.BALL
        "BOXING", "MARTIAL_ARTS", "KICKBOXING" -> SportGlyph.BOXING
        "SKIING", "SNOWBOARDING", "CROSS_COUNTRY_SKIING" -> SportGlyph.SKI
        "SKATING", "ICE_SKATING", "ROLLER_HOCKEY" -> SportGlyph.SKATE
        "JUMP_ROPE" -> SportGlyph.JUMP_ROPE
        else -> null
    }
    if (exact != null) return exact
    // Some watch apps export a generic exercise type with a precise title.
    // Recognize only exact names, never override a specific official type.
    if (record.activityType == null || type == "OTHER_WORKOUT") {
        when (record.title.trim().lowercase(Locale.ROOT)) {
            "wioślarz", "wiosłowanie", "rowing", "rowing machine" -> return SportGlyph.ROWING
            "orbitrek", "elliptical" -> return SportGlyph.ELLIPTICAL
            "schody", "stair climbing", "stair climber" -> return SportGlyph.STAIRS
            "pływanie", "pływanie w basenie", "swimming" -> return SportGlyph.SWIMMING
            "taniec", "dancing", "dance" -> return SportGlyph.DANCE
            "joga", "yoga" -> return SportGlyph.YOGA
            "pilates" -> return SportGlyph.PILATES
            "hiit", "intensywny trening interwałowy (hiit)" -> return SportGlyph.HIIT
            "wędrówka", "hiking", "trekking" -> return SportGlyph.HIKING
            "rower stacjonarny", "stationary bike", "indoor cycling" -> return SportGlyph.STATIONARY_BIKE
            "bieżnia", "bieg na bieżni", "marsz na bieżni", "treadmill" -> return SportGlyph.TREADMILL
            "boks", "boxing", "kickboxing" -> return SportGlyph.BOXING
            "skakanka", "jump rope" -> return SportGlyph.JUMP_ROPE
            "trening siłowy", "siłowy", "strength training", "wzmacnianie" -> return SportGlyph.STRENGTH
            "spacer", "marsz", "walking", "walk" -> return SportGlyph.WALK
            "bieg", "bieganie", "running", "run", "long run" -> return SportGlyph.RUN
            "rower", "cycling", "biking" -> return SportGlyph.BIKE
            "stretching", "rozciąganie", "mobilność i stretching" -> return SportGlyph.MOBILITY
            "cardio" -> return SportGlyph.CARDIO
        }
    }
    return sportGlyph(SportRecordDisplay.kind(record))
}

internal fun sportRecordGlyphLabel(glyph: SportGlyph, record: SportSession): String = when (glyph) {
    SportGlyph.ROWING -> "Wioślarz"
    SportGlyph.ELLIPTICAL -> "Orbitrek"
    SportGlyph.STAIRS -> "Schody"
    SportGlyph.SWIMMING -> "Pływanie"
    SportGlyph.DANCE -> "Taniec"
    SportGlyph.YOGA -> "Joga"
    SportGlyph.PILATES -> "Pilates"
    SportGlyph.HIIT -> "Interwały HIIT"
    SportGlyph.HIKING -> "Wędrówka"
    SportGlyph.STATIONARY_BIKE -> "Rower stacjonarny"
    SportGlyph.RACKET -> "Sport rakietowy"
    SportGlyph.BALL -> "Sport z piłką"
    SportGlyph.BOXING -> "Sport walki"
    SportGlyph.SKI -> "Sport na śniegu"
    SportGlyph.SKATE -> "Jazda na łyżwach lub rolkach"
    SportGlyph.JUMP_ROPE -> "Skakanka"
    SportGlyph.TREADMILL -> "Bieżnia"
    SportGlyph.STRENGTH -> "Trening siłowy"
    SportGlyph.RUN -> "Bieg"
    SportGlyph.WALK -> "Spacer"
    SportGlyph.BIKE -> "Rower"
    SportGlyph.MOBILITY -> "Mobilność / stretching"
    SportGlyph.CARDIO -> "Cardio"
    else -> SportRecordDisplay.kind(record).label
}

/** Original two-tone line icons, with the label already present next to every badge. */
@Composable
internal fun SportBadge(glyph: SportGlyph, selected: Boolean = false, diameter: Dp = 36.dp,
    modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val training = glyph in setOf(SportGlyph.STRENGTH, SportGlyph.RUN, SportGlyph.CARDIO, SportGlyph.ROWING,
        SportGlyph.ELLIPTICAL, SportGlyph.STAIRS, SportGlyph.HIIT, SportGlyph.TREADMILL, SportGlyph.STATIONARY_BIKE)
    val background = when {
        selected -> scheme.primaryContainer
        training -> scheme.tertiaryContainer
        else -> scheme.secondaryContainer
    }
    val ink = when {
        selected -> scheme.onPrimaryContainer
        training -> scheme.onTertiaryContainer
        else -> scheme.onSecondaryContainer
    }
    val badgeScale by animateFloatAsState(targetValue = if (selected) 1.08f else 1f,
        animationSpec = tween(if (LocalReducedMangoMotion.current) 0 else 160), label = "sport badge")
    Surface(shape = RoundedCornerShape(9.dp), color = background, modifier = modifier.size(diameter)) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(diameter * .68f).scale(badgeScale)) {
                withTransform({ scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) }) {
                    val stroke = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    fun line(vararg points: Float) {
                        val path = Path().apply {
                            moveTo(points[0], points[1])
                            for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
                        }
                        drawPath(path, ink, style = stroke)
                    }
                    fun ring(x: Float, y: Float, radius: Float) {
                        drawCircle(ink, radius, Offset(x, y), style = stroke)
                    }
                    fun dot(x: Float, y: Float) {
                        drawCircle(ink, 1.05f, Offset(x, y))
                    }
                    when (glyph) {
                        SportGlyph.TODAY -> {
                            ring(12f, 12f, 5f)
                            line(12f, 2.5f, 12f, 4.5f); line(12f, 19.5f, 12f, 21.5f)
                            line(2.5f, 12f, 4.5f, 12f); line(19.5f, 12f, 21.5f, 12f)
                            line(5.15f, 5.15f, 6.6f, 6.6f); line(17.4f, 17.4f, 18.85f, 18.85f)
                            line(5.15f, 18.85f, 6.6f, 17.4f); line(17.4f, 6.6f, 18.85f, 5.15f)
                        }
                        SportGlyph.PLAN -> {
                            line(4f, 6f, 20f, 6f, 20f, 20f, 4f, 20f, 4f, 6f)
                            line(8f, 3.5f, 8f, 8f); line(16f, 3.5f, 16f, 8f)
                            line(4.5f, 10.5f, 19.5f, 10.5f)
                            dot(8f, 15f); dot(12f, 15f); dot(16f, 15f)
                        }
                        SportGlyph.STRENGTH -> {
                            line(3f, 12f, 21f, 12f); line(5f, 8f, 5f, 16f); line(8f, 5.5f, 8f, 18.5f)
                            line(16f, 5.5f, 16f, 18.5f); line(19f, 8f, 19f, 16f)
                        }
                        SportGlyph.PROGRESS -> {
                            line(3.5f, 5f, 3.5f, 20f, 21f, 20f)
                            line(6.5f, 16f, 11f, 11.5f, 14.5f, 14f, 20f, 6f)
                            line(15.5f, 6f, 20f, 6f, 20f, 10.5f)
                        }
                        SportGlyph.RUN -> {
                            ring(15.5f, 4f, 1.6f)
                            line(6f, 9f, 10f, 7.5f, 13.5f, 8f, 17f, 11f, 20.5f, 10f)
                            line(13.5f, 8f, 10.5f, 13f, 15f, 15.5f, 14f, 21f)
                            line(10.5f, 13f, 7f, 17f, 3f, 17f)
                        }
                        SportGlyph.BIKE -> {
                            ring(5.5f, 16.5f, 3.7f); ring(18.5f, 16.5f, 3.7f)
                            line(5.5f, 16.5f, 9f, 11f, 14.5f, 11f, 12f, 16.5f, 5.5f, 16.5f)
                            line(18.5f, 16.5f, 15.8f, 7f, 18.5f, 7f); line(7.5f, 9f, 10.5f, 9f)
                        }
                        SportGlyph.MOBILITY -> {
                            ring(12f, 5f, 1.8f)
                            line(4.5f, 10f, 12f, 9.5f, 19.5f, 10f)
                            line(12f, 9.5f, 12f, 14.5f, 7f, 16f, 5f, 20f)
                            line(12f, 14.5f, 17f, 16f, 19f, 20f)
                        }
                        SportGlyph.CARDIO -> {
                            line(2.5f, 13f, 7f, 13f, 10f, 6f, 13f, 18f, 16f, 11f, 18f, 13f, 21.5f, 13f)
                        }
                        SportGlyph.LEGS -> {
                            ring(13f, 4f, 1.5f)
                            line(13f, 7f, 10f, 12f, 16f, 14f, 14.5f, 20f, 18.5f, 20f)
                            line(10f, 12f, 7f, 15f, 6f, 20f, 9f, 20f)
                            line(12f, 8f, 17f, 10f, 20f, 9f)
                        }
                        SportGlyph.PULL -> {
                            line(4f, 4.5f, 20f, 4.5f)
                            ring(12f, 10f, 1.6f)
                            line(6f, 6f, 7.5f, 12.5f, 12f, 14f, 16.5f, 12.5f, 18f, 6f)
                            line(12f, 14f, 12f, 17.5f, 9.5f, 21f)
                            line(12f, 17.5f, 14.5f, 21f)
                        }
                        SportGlyph.PUSH -> {
                            ring(7f, 15f, 1.5f)
                            line(9.5f, 16.5f, 15f, 14.5f, 20f, 13f)
                            line(12f, 15.5f, 10f, 20f, 6f, 20f)
                            line(13.5f, 14.8f, 15f, 10f, 15f, 5f)
                            line(11.5f, 5f, 18.5f, 5f); line(13f, 3.5f, 13f, 6.5f); line(17f, 3.5f, 17f, 6.5f)
                        }
                        SportGlyph.CORE -> {
                            ring(12f, 12f, 8f); ring(12f, 12f, 4f)
                            dot(12f, 12f)
                        }
                        SportGlyph.TREADMILL -> {
                            // Person on a moving belt, console and upright.
                            ring(10.5f, 3.5f, 1.5f)
                            line(10f, 6f, 12f, 8.5f, 16.5f, 7.5f)
                            line(10f, 6f, 8f, 11f, 13f, 13.5f, 11f, 17f)
                            line(8f, 11f, 5f, 15.5f, 3.5f, 17f)
                            line(3f, 18.5f, 19f, 18.5f, 20.5f, 8f, 17.5f, 8f)
                            line(5f, 21f, 18f, 21f)
                        }
                        SportGlyph.WATCH -> {
                            line(8f, 6f, 8f, 3f, 16f, 3f, 16f, 6f)
                            line(8f, 18f, 8f, 21f, 16f, 21f, 16f, 18f)
                            line(7f, 7f, 17f, 7f, 18.5f, 8.5f, 18.5f, 15.5f, 17f, 17f, 7f, 17f, 5.5f, 15.5f, 5.5f, 8.5f, 7f, 7f)
                            line(12f, 9f, 12f, 12.5f, 15f, 12.5f)
                        }
                        SportGlyph.ROWING -> {
                            // Seated rower, bent legs, handle and rail.
                            ring(6f, 5f, 1.7f)
                            line(7f, 8f, 8.5f, 13f, 13.5f, 10f, 17.5f, 16f)
                            line(7f, 8f, 12f, 8.5f, 16f, 11f)
                            line(15f, 9.7f, 18.5f, 12.3f)
                            line(3f, 17f, 19f, 17f, 21f, 13f)
                            line(5f, 19.5f, 5f, 21f); line(18f, 19.5f, 18f, 21f)
                        }
                        SportGlyph.ELLIPTICAL -> {
                            ring(12f, 3.5f, 1.5f)
                            line(12f, 6f, 11f, 11f, 7f, 15f, 5f, 18f)
                            line(11f, 11f, 15f, 13f, 17f, 17f)
                            line(12f, 7f, 16f, 8f, 18f, 5f)
                            line(4f, 19f, 8f, 19f); line(15f, 18f, 19f, 18f)
                            ring(12f, 19f, 2f); line(3f, 21.5f, 21f, 21.5f)
                        }
                        SportGlyph.STAIRS -> {
                            line(3f, 21f, 9f, 21f, 9f, 16f, 15f, 16f, 15f, 11f, 21f, 11f)
                            ring(11f, 3.5f, 1.5f)
                            line(11f, 6f, 10f, 10f, 15f, 12f, 16f, 10f)
                            line(10f, 10f, 6f, 14f, 6f, 17f)
                            line(11f, 6f, 15f, 7f, 18f, 5f)
                        }
                        SportGlyph.SWIMMING -> {
                            ring(16.5f, 8f, 2f)
                            line(4f, 12f, 9f, 9f, 13f, 13f, 18f, 13f)
                            line(9f, 9f, 12f, 5f, 15f, 5f)
                            line(2f, 16f, 5f, 14.5f, 8f, 16f, 11f, 14.5f, 14f, 16f, 17f, 14.5f, 20f, 16f, 22f, 15f)
                            line(2f, 20f, 5f, 18.5f, 8f, 20f, 11f, 18.5f, 14f, 20f, 17f, 18.5f, 20f, 20f, 22f, 19f)
                        }
                        SportGlyph.DANCE -> {
                            ring(12f, 4f, 1.6f)
                            line(4f, 5f, 8f, 9f, 12f, 8f, 16f, 10f, 21f, 6f)
                            line(12f, 8f, 10f, 13f, 14f, 16f, 19f, 18f)
                            line(10f, 13f, 8f, 18f, 4f, 21f)
                        }
                        SportGlyph.YOGA -> {
                            ring(12f, 5f, 1.8f)
                            line(12f, 8f, 12f, 14f)
                            line(12f, 9f, 8f, 12f, 5f, 15f)
                            line(12f, 9f, 16f, 12f, 19f, 15f)
                            line(12f, 14f, 6f, 16f, 4f, 19f, 12f, 19f, 20f, 19f, 18f, 16f, 12f, 14f)
                        }
                        SportGlyph.PILATES -> {
                            ring(5f, 13f, 1.6f)
                            line(7f, 14f, 12f, 16f, 17f, 9f, 19f, 5f)
                            line(12f, 16f, 16f, 13f, 20f, 12f)
                            line(7f, 14f, 10f, 10f, 14f, 8f)
                            line(3f, 21f, 21f, 21f)
                        }
                        SportGlyph.HIIT -> {
                            line(13f, 2.5f, 5.5f, 13f, 11.5f, 13f, 10.5f, 21.5f, 18.5f, 10.5f, 12.5f, 10.5f, 13f, 2.5f)
                        }
                        SportGlyph.HIKING -> {
                            ring(11f, 4f, 1.6f)
                            line(11f, 7f, 12f, 12f, 9f, 16f, 7f, 21f)
                            line(12f, 12f, 16f, 15f, 18f, 20f)
                            line(11f, 8f, 16f, 10f, 19f, 8f, 19f, 21f)
                            line(9f, 7.5f, 6f, 9f, 7f, 13f, 11f, 13f)
                        }
                        SportGlyph.STATIONARY_BIKE -> {
                            ring(8.5f, 16f, 4f)
                            line(8.5f, 16f, 12f, 11f, 16f, 16f, 8.5f, 16f)
                            line(12f, 11f, 10f, 7f, 7f, 7f)
                            line(16f, 16f, 18f, 6f, 21f, 6f)
                            line(3f, 21f, 21f, 21f)
                        }
                        SportGlyph.RACKET -> {
                            ring(9f, 9f, 5f); line(12.5f, 12.5f, 20f, 20f)
                            line(6f, 7f, 12f, 11f); line(7f, 11.5f, 11f, 6f)
                            dot(19f, 5f)
                        }
                        SportGlyph.BALL -> {
                            ring(12f, 12f, 8.5f)
                            line(12f, 8f, 16f, 10.5f, 14.5f, 15f, 9.5f, 15f, 8f, 10.5f, 12f, 8f)
                            line(12f, 8f, 12f, 3.5f); line(16f, 10.5f, 20f, 9f)
                            line(14.5f, 15f, 17f, 19f); line(9.5f, 15f, 7f, 19f); line(8f, 10.5f, 4f, 9f)
                        }
                        SportGlyph.BOXING -> {
                            line(5f, 20f, 5f, 15f, 3f, 12f, 4f, 7f, 8f, 5f, 12f, 7f, 12f, 13f, 9f, 16f, 9f, 20f, 5f, 20f)
                            line(15f, 20f, 15f, 16f, 13f, 13f, 14f, 8f, 18f, 6f, 21f, 8f, 21f, 13f, 19f, 16f, 19f, 20f, 15f, 20f)
                        }
                        SportGlyph.SKI -> {
                            ring(14f, 4f, 1.5f)
                            line(14f, 7f, 11f, 11f, 16f, 14f, 13f, 18f)
                            line(11f, 11f, 7f, 14f, 5f, 17f)
                            line(13f, 8f, 18f, 10f, 21f, 7f); line(18f, 10f, 19f, 18f)
                            line(2f, 19.5f, 17f, 21f, 21f, 20f)
                        }
                        SportGlyph.SKATE -> {
                            line(6f, 5f, 12f, 5f, 12f, 12f, 18f, 14f, 20f, 17f, 5f, 17f, 6f, 5f)
                            line(6f, 12f, 11f, 12f); line(8f, 17f, 8f, 20f); line(17f, 17f, 17f, 20f)
                            line(3f, 20.5f, 20f, 20.5f, 22f, 19f)
                        }
                        SportGlyph.JUMP_ROPE -> {
                            ring(12f, 5f, 1.6f)
                            line(12f, 8f, 12f, 14f, 9f, 20f)
                            line(12f, 14f, 15f, 20f)
                            line(12f, 9f, 6f, 11f, 4f, 8f); line(12f, 9f, 18f, 11f, 20f, 8f)
                            line(4f, 8f, 3f, 15f, 6f, 21f, 18f, 21f, 21f, 15f, 20f, 8f)
                        }
                        SportGlyph.OTHER -> {
                            ring(12f, 12f, 8f)
                            line(7.5f, 12f, 10f, 12f, 11.5f, 9f, 13f, 15f, 14.5f, 12f, 16.5f, 12f)
                        }
                        SportGlyph.REST -> {
                            line(5f, 16f, 8f, 9f, 18.5f, 5f, 16f, 15f, 9f, 18.5f, 5f, 16f)
                            line(5f, 20f, 14.5f, 10f)
                        }
                        SportGlyph.WALK -> {
                            ring(13.5f, 4.5f, 1.7f)
                            line(7f, 13f, 10.5f, 9.5f, 13.5f, 9f, 16f, 13f, 19f, 13f)
                            line(13.5f, 9f, 12f, 15f, 8f, 21f)
                            line(12f, 15f, 15.5f, 16.5f, 17f, 21f)
                        }
                    }
                }
            }
        }
    }
}
