package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import com.example.data.BodyPhotoEntity
import com.example.data.WeightLogEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal object BodyPhotoProgressSupport {
    private val legacy = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val display = DateTimeFormatter.ofPattern("dd.MM.uuuu")

    fun day(raw: String): LocalDate? = runCatching { LocalDate.parse(raw.trim()) }.getOrNull()
        ?: runCatching { LocalDate.parse(raw.trim(), legacy) }.getOrNull()
    fun displayDate(raw: String): String = day(raw)?.format(display) ?: raw

    /** Photo dates, not insertion order; unknown legacy dates retained below dated records. */
    fun newestFirst(rows: List<BodyPhotoEntity>): List<BodyPhotoEntity> =
        rows.sortedWith(compareByDescending<BodyPhotoEntity> { day(it.date) }.thenByDescending { it.id })

    data class SameDay(
        val measurement: BodyMeasurementEntity?,
        val weight: Float?,
        val weightSource: String?,
        val separateWeightRecord: Boolean,
        val sameDayMeasurementCount: Int
    ) {
        val circumferenceSource: String? get() = measurement?.let { BodyPhotoProgressSupport.measurementSource(it.source) }
        val circumferences: List<Pair<String, Float>> get() = measurement?.let { m ->
            listOf("Talia" to m.waistCm, "Biodra" to m.hipsCm, "Klatka" to m.chestCm,
                "Ramiona" to m.armsCm, "Uda" to m.thighsCm).filter { BodyPhotoProgressSupport.positive(it.second) }
        } ?: emptyList()
    }

    private fun positive(value: Float) = value.isFinite() && value > 0f
    private fun measurementSource(source: String): String = when (source) {
        "HEALTH_CONNECT" -> "Health Connect"
        "MANUAL" -> "pomiar ręczny"
        else -> "zapisany pomiar"
    }

    /** Show one latest same-calendar-day measurement (no mixed-date or synthesized values).
     * If that measurement lacks weight, a separate actual diary entry may supply it. */
    fun sameDay(raw: String, measurements: List<BodyMeasurementEntity>, logs: List<WeightLogEntity>,
        scale: List<ScaleMeasurement> = emptyList()): SameDay {
        val date = day(raw) ?: return SameDay(null, null, null, false, 0)
        val dated = measurements.filter { day(it.date) == date }
        val row = dated.sortedWith(compareByDescending<BodyMeasurementEntity> { it.timestamp.takeIf { t -> t > 0L } }
            .thenByDescending { it.id }).firstOrNull()
        val weight = row?.weightKg?.takeIf(::positive)
        val logged = logs.filter { day(it.date) == date && positive(it.weightKg) }.maxByOrNull { it.id }
        val scaleRow = scale.filter { day(it.date) == date &&
            it.values["weight"]?.let { w -> w.isFinite() && w > 0.0 && w <= 500.0 } == true }
            .maxWithOrNull(compareBy<ScaleMeasurement> { it.time }.thenBy { it.id })
        return when {
            weight != null -> SameDay(row, weight, measurementSource(requireNotNull(row).source), false, dated.size)
            scaleRow != null -> SameDay(row, requireNotNull(scaleRow.values["weight"]).toFloat(),
                if (scaleRow.source.isBlank()) "zapis wagi" else scaleRow.source, true, dated.size)
            logged != null -> SameDay(row, logged.weightKg, "dziennik wagi", true, dated.size)
            else -> SameDay(row, null, null, false, dated.size)
        }
    }

    fun defaultAngle(pair: List<BodyPhotoEntity>): BodyPhotoAngle =
        BodyPhotoAngle.entries.firstOrNull { angle -> pair.size == 2 && pair.all { it.photo(angle).isNotBlank() } }
            ?: BodyPhotoAngle.entries.firstOrNull { angle -> pair.any { it.photo(angle).isNotBlank() } }
            ?: BodyPhotoAngle.FRONT
}
