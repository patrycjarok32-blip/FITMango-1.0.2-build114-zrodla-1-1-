package com.example.viewmodel

import com.example.data.WeightLogEntity
import java.time.LocalDate
import kotlin.math.abs

/**
 * Describes a possible change in recorded weight, not a diagnosis or proof of energy balance.
 * Comparison windows are consecutive calendar days. Thresholds describe how much evidence
 * the app requires to show a card, not healthy or expected rates of weight change.
 */
internal object PlateauTrendSupport {
    enum class Status { DETECTED, INSUFFICIENT, UNCLEAR }
    data class Period(val from: LocalDate, val through: LocalDate, val slopeKgPerWeek: Double, val pointCount: Int)
    data class Result(
        val status: Status,
        val before: Period? = null,
        val after: Period? = null,
        val measurementCount: Int = 0
    )

    private const val BEFORE_DAYS = 28L
    private const val MIN_AFTER_DAYS = 21L
    private const val MAX_AFTER_DAYS = 56L
    private const val MIN_POINTS = 5
    private const val MIN_SPAN_DAYS = 14L
    private const val MAX_GAP_DAYS = 10L
    private const val MAX_EDGE_DAYS = 7L
    private data class Point(val day: Long, val kg: Double)
    private data class Fit(val slope: Double, val center: Double, val meanError: Double, val medianError: Double)
    private data class Candidate(val before: Period, val after: Period, val error: Double)

    fun analyze(weights: List<WeightLogEntity>, today: LocalDate, analysisFloor: LocalDate? = null): Result {
        val end = today.toEpochDay()
        val start = maxOf(end - BEFORE_DAYS - MAX_AFTER_DAYS + 1, analysisFloor?.toEpochDay() ?: Long.MIN_VALUE)
        val points = weights.asSequence()
            .filter { it.weightKg.isFinite() && it.weightKg > 0f }
            .mapNotNull { weight ->
                val day = runCatching { LocalDate.parse(weight.date).toEpochDay() }.getOrNull()
                day?.takeIf { it in start..end }?.let { Point(it, weight.weightKg.toDouble()) }
            }
            .groupBy { it.day }
            // Repeated entries on one date are one measurement day, never extra evidence.
            .map { (day, sameDay) -> Point(day, median(sameDay.map { it.kg }.distinct())) }
            .sortedBy { it.day }
        val tailStart = end - MIN_AFTER_DAYS + 1
        val tail = points.filter { it.day >= tailStart }
        if (points.size < MIN_POINTS * 2 || !covers(tail, tailStart, end)) {
            return Result(Status.INSUFFICIENT, measurementCount = points.size)
        }

        var comparable = false
        var best: Candidate? = null
        for (afterDays in MIN_AFTER_DAYS..MAX_AFTER_DAYS) {
            val split = end - afterDays + 1
            val beforeStart = split - BEFORE_DAYS
            if (beforeStart < start) continue
            val before = points.filter { it.day in beforeStart until split }
            val after = points.filter { it.day >= split }
            if (!covers(before, beforeStart, split - 1) || !covers(after, split, end)) continue
            comparable = true
            val baseline = median((before + after).map { it.kg })
            val declineThreshold = maxOf(.20, baseline * .0025)
            val flatThreshold = maxOf(.10, baseline * .00125)
            val noiseThreshold = maxOf(.40, baseline * .005)
            val old = fit(before, split, noiseThreshold)
            val recent = fit(after, split, noiseThreshold)
            if (old.slope > -declineThreshold || abs(recent.slope) > flatThreshold ||
                old.medianError > noiseThreshold || recent.medianError > noiseThreshold ||
                abs(old.center - recent.center) > noiseThreshold * 2) continue

            // The most recent 21 days must also be consistent with flattening; a long flat average
            // should not conceal an already-resumed trend at the end of the record.
            val tailFit = fit(tail, split, noiseThreshold)
            if (abs(tailFit.slope) > flatThreshold * 1.35 || tailFit.medianError > noiseThreshold) continue

            val error = old.meanError + recent.meanError + .25 * abs(old.center - recent.center)
            val current = Candidate(
                Period(LocalDate.ofEpochDay(beforeStart), LocalDate.ofEpochDay(split - 1), old.slope, before.size),
                Period(LocalDate.ofEpochDay(split), today, recent.slope, after.size),
                error
            )
            if (best?.let { current.error < it.error } != false) best = current
        }
        return best?.let { Result(Status.DETECTED, it.before, it.after, points.size) }
            ?: Result(if (comparable) Status.UNCLEAR else Status.INSUFFICIENT, measurementCount = points.size)
    }

    private fun covers(points: List<Point>, from: Long, through: Long): Boolean =
        points.size >= MIN_POINTS && points.last().day - points.first().day >= MIN_SPAN_DAYS &&
            points.first().day - from <= MAX_EDGE_DAYS && through - points.last().day <= MAX_EDGE_DAYS &&
            points.zipWithNext().all { (a, b) -> b.day - a.day <= MAX_GAP_DAYS }

    private fun fit(points: List<Point>, anchor: Long, noise: Double): Fit {
        // Use the median of slopes of measurements separated by nearly a week or more.
        val slopes = points.flatMapIndexed { index, first -> points.drop(index + 1).mapNotNull { second ->
            val days = second.day - first.day
            if (days >= 6) 7 * (second.kg - first.kg) / days else null
        } }
        val slope = median(slopes)
        val center = median(points.map { it.kg - slope * (it.day - anchor) / 7.0 })
        val residuals = points.map { abs(it.kg - (center + slope * (it.day - anchor) / 7.0)) }
        // Limit the effect of an isolated scale fluctuation or mistyped measurement.
        return Fit(slope, center, residuals.map { it.coerceAtMost(noise * 2) }.average(), median(residuals))
    }

    private fun median(numbers: List<Double>): Double {
        val ordered = numbers.sorted()
        val middle = ordered.size / 2
        return if (ordered.size % 2 == 0) (ordered[middle - 1] + ordered[middle]) / 2 else ordered[middle]
    }
}
