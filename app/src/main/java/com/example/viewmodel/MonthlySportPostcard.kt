package com.example.viewmodel

import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Only these opt-in aggregate sport metrics can reach pixels in the export. */
internal data class MonthlySportPostcard(
    val month: YearMonth,
    val strengthCount: Int,
    val runCount: Int,
    val runDistanceKm: Double?,
    val runsWithDistance: Int
) {
    val hasActivity: Boolean get() = strengthCount + runCount > 0
    val heading: String get() = month.format(monthFormat).replaceFirstChar { it.titlecase(pl) }
    val fileName: String get() = "FITMango-sport-${month}.png"

    fun metrics(): List<Pair<String, String>> = buildList {
        add("Treningi siłowe" to strengthCount.toString())
        add("Biegi" to runCount.toString())
        runDistanceKm?.let { distance ->
            add("Zapisany dystans ($runsWithDistance/$runCount biegów)" to String.format(pl, "%.1f km", distance))
        }
    }

    companion object {
        private val pl = Locale.forLanguageTag("pl-PL")
        private val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", pl)

        fun from(month: YearMonth, facts: List<CompletedSportFact>): MonthlySportPostcard {
            val rows = facts.filter { YearMonth.from(it.date) == month }
            val runs = rows.filter { it.kind.isRun }
            val known = runs.mapNotNull { it.distanceKm?.takeIf { km -> km.isFinite() && km > 0 } }
            return MonthlySportPostcard(month, rows.count { it.kind == CompletedSportKind.STRENGTH },
                runs.size, known.takeIf { it.isNotEmpty() }?.sum(), known.size)
        }
    }
}
