package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal data class MeasurementHistoryRow(
    val measurement: BodyMeasurementEntity,
    val displayDate: String,
    val hasKnownDate: Boolean,
)

internal object MeasurementHistorySupport {
    private val legacy = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val display = DateTimeFormatter.ofPattern("dd.MM.uuuu")

    private fun parse(raw: String): LocalDate? {
        val date = raw.trim()
        return runCatching { LocalDate.parse(date) }.getOrNull()
            ?: runCatching { LocalDate.parse(date, legacy) }.getOrNull()
    }

    fun displayDate(raw: String): String = parse(raw)?.format(display) ?: raw

    /** The saved calendar day wins over import/insertion order. Never rewrite or drop a record. */
    fun newestFirst(measurements: List<BodyMeasurementEntity>): List<MeasurementHistoryRow> =
        measurements.map { it to parse(it.date) }
            .sortedWith(
                compareByDescending<Pair<BodyMeasurementEntity, LocalDate?>> { it.second }
                    .thenByDescending { it.first.timestamp.takeIf { time -> time > 0L } }
                    .thenByDescending { it.first.id }
            )
            .map { (row, day) -> MeasurementHistoryRow(row, day?.format(display) ?: row.date, hasKnownDate = day != null) }
}
