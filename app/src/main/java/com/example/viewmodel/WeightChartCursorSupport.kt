package com.example.viewmodel

import kotlin.math.abs

/** Maps gestures to actual dated samples; gaps do not create interpolated measurements. */
internal object WeightChartCursorSupport {
    fun fraction(day: Long, first: Long, last: Long): Float =
        ((day - first).toDouble() / (last - first).coerceAtLeast(1L)).toFloat()

    fun nearest(days: List<Long>, relativeX: Float): Int? {
        if (days.isEmpty() || !relativeX.isFinite()) return null
        val first = days.first()
        val last = days.last()
        val position = relativeX.coerceIn(0f, 1f)
        return days.indices.minByOrNull { abs(fraction(days[it], first, last) - position) }
    }
}
