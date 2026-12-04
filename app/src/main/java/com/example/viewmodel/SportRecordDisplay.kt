package com.example.viewmodel

import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToLong

/** Read-only presentation; the imported workout, calories and plan links are never edited here. */
internal object SportRecordDisplay {
    private val pl = Locale.forLanguageTag("pl-PL")

    fun kind(record: SportSession): TodaySessionKind = when (SportSessionPresentation.typeKey(record.activityType)) {
        "RUNNING" -> TodaySessionKind.RUN
        "RUNNING_TREADMILL", "TREADMILL" -> TodaySessionKind.TREADMILL
        "BIKING", "BIKING_STATIONARY" -> TodaySessionKind.BIKE
        "WALKING", "HIKING" -> TodaySessionKind.WALK
        "STRENGTH_TRAINING", "WEIGHTLIFTING", "CALISTHENICS" -> TodaySessionKind.STRENGTH
        "STRETCHING", "YOGA", "PILATES" -> TodaySessionKind.MOBILITY
        "HIGH_INTENSITY_INTERVAL_TRAINING", "ELLIPTICAL", "ROWING_MACHINE", "STAIR_CLIMBING" -> TodaySessionKind.CARDIO
        else -> if (record.activityType == null || ActivityRecoverySupport.manual(record)) {
            // Only recognize unambiguous labels when a recording provides no specific type.
            when (record.title.trim().lowercase(pl)) {
                "bieg", "bieganie", "running", "run", "long run" -> TodaySessionKind.RUN
                "bieżnia", "bieg na bieżni", "treadmill" -> TodaySessionKind.TREADMILL
                "rower", "rower stacjonarny", "cycling" -> TodaySessionKind.BIKE
                "spacer", "walking", "walk" -> TodaySessionKind.WALK
                "trening siłowy", "siłowy", "strength training", "wzmacnianie" -> TodaySessionKind.STRENGTH
                "stretching", "rozciąganie", "mobilność i stretching", "yoga", "joga", "pilates" -> TodaySessionKind.MOBILITY
                "cardio" -> TodaySessionKind.CARDIO
                else -> TodaySessionKind.OTHER
            }
        } else TodaySessionKind.OTHER
    }

    fun metrics(record: SportSession): String {
        val elapsed = runCatching { Duration.between(Instant.parse(record.start), Instant.parse(record.end)).seconds }
            .getOrNull()?.takeIf { it > 0 }
        val km = record.distanceKm?.takeIf { it.isFinite() && it >= .01 }
        val type = SportSessionPresentation.typeKey(record.activityType)
        val running = type in setOf("RUNNING", "RUNNING_TREADMILL") ||
            record.activityType == null && kind(record) == TodaySessionKind.RUN
        val pace = if (running && km != null && elapsed != null) {
            (elapsed / km).takeIf { it in 90.0..2400.0 }?.roundToLong()
        } else null
        return listOfNotNull(
            km?.let { "${String.format(pl, "%.2f", it).trimEnd('0').trimEnd(',')} km" },
            elapsed?.let { if (it < 60) "< 1 min" else "${it / 60} min" },
            pace?.let { String.format(pl, "%d:%02d /km", it / 60, it % 60) },
            record.activeKcal?.takeIf { it.isFinite() && it >= 0 }?.let { "${it.roundToLong()} kcal akt." },
        ).joinToString(" · ")
    }
}
