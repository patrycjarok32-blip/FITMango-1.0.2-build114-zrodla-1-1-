package com.example.ui.components

import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.ScaleMeasurement
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutCompletionSupport
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.PersonalProgressSupport
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

internal object UnifiedSportProgressSupport {
    enum class Metric(val label: String, val unit: String) {
        WEIGHT("Waga", "kg"), WAIST("Talia", "cm"), HIPS("Biodra", "cm"), CHEST("Klatka", "cm"),
        ARMS("Ramiona", "cm"), THIGHS("Uda", "cm"), FAT("Tkanka tłuszczowa", "%"),
        STRENGTH("Siła", "kg"), VOLUME("Objętość", "kg × powt.")
    }
    data class Point(val date: LocalDate, val value: Double, val source: String)
    data class Series(val points: List<Point>, val unit: String, val note: String)
    data class Axis(val min: Double, val max: Double, val from: LocalDate, val through: LocalDate) {
        fun x(day: LocalDate): Float {
            val days = ChronoUnit.DAYS.between(from, through)
            return if (days == 0L) .5f else (ChronoUnit.DAYS.between(from, day).toDouble() / days).toFloat().coerceIn(0f, 1f)
        }
        fun y(value: Double): Float = ((max - value) / (max - min)).toFloat().coerceIn(0f, 1f)
    }
    fun axis(points: List<Point>, from: LocalDate, through: LocalDate): Axis? {
        if (points.isEmpty()) return null
        val minimum = points.minOf { it.value }
        val maximum = points.maxOf { it.value }
        val margin = if (maximum == minimum) (abs(maximum) * .025).coerceAtLeast(.1) else (maximum - minimum) * .08
        return Axis((minimum - margin).coerceAtLeast(0.0), maximum + margin, from, through)
    }
    private fun date(raw: String) = PersonalProgressSupport.normalizedDate(raw.trim())
        ?: runCatching { LocalDate.parse(raw.trim(), java.time.format.DateTimeFormatter.ofPattern("d.M.uuuu")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT)) }.getOrNull()
    private fun weight(value: Double) = value.isFinite() && value in 30.0..400.0
    private fun circumference(value: Double) = value.isFinite() && value > 0.0 && value <= 400.0
    private fun bodySource(row: BodyMeasurementEntity) =
        if (row.source == "HEALTH_CONNECT") "Health Connect • pomiar" else "Zapisany pomiar"

    private fun countLabel(count: Int): String = "$count " + when {
        count == 1 -> "seria"
        count % 100 !in 12..14 && count % 10 in 2..4 -> "serie"
        else -> "serii"
    }

    fun strengthRows(data: SportsData, workouts: List<WorkoutSession>, today: LocalDate, now: Instant): List<RecordedStrengthHistory.Entry> =
        RecordedStrengthHistory.rows(data.sets, workouts, today, now).filterNot { WorkoutCompletionSupport.timed(it.exercise) }
    fun exercises(rows: List<RecordedStrengthHistory.Entry>): List<String> =
        rows.sortedWith(compareByDescending<RecordedStrengthHistory.Entry> { it.day }.thenByDescending { it.time })
            .map { it.exercise }.distinct()

    fun build(metric: Metric, weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>,
        scale: List<ScaleMeasurement>, strength: List<RecordedStrengthHistory.Entry>,
        exercise: String?, from: LocalDate, through: LocalDate): Series {
        fun inRange(day: LocalDate) = day in from..through
        val body = measurements.mapNotNull { row -> date(row.date)?.takeIf(::inRange)?.let { it to row } }
        val scaleRows = scale.mapNotNull { row -> date(row.date)?.takeIf(::inRange)?.let { it to row } }
        val points = when (metric) {
            Metric.WEIGHT -> {
                // Use one documented value per day: the latest valid saved diary entry
                // has priority. A scale or body measurement fills an otherwise missing day.
                val selected = mutableMapOf<LocalDate, Point>()
                scaleRows.filter { (_, row) -> row.values["weight"]?.let(::weight) == true }
                    .groupBy { it.first }.forEach { (day, rows) ->
                        val row = rows.maxBy { it.second.time }.second
                        selected[day] = Point(day, row.values.getValue("weight"), row.source)
                    }
                body.filter { (_, row) -> weight(row.weightKg.toDouble()) }.groupBy { it.first }.forEach { (day, rows) ->
                    val row = rows.maxWith(compareBy<Pair<LocalDate, BodyMeasurementEntity>> { it.second.timestamp }.thenBy { it.second.id }).second
                    selected[day] = Point(day, row.weightKg.toDouble(), bodySource(row))
                }
                weights.mapNotNull { row -> date(row.date)?.takeIf(::inRange)?.let { it to row } }
                    .filter { (_, row) -> weight(row.weightKg.toDouble()) }.groupBy { it.first }.forEach { (day, rows) ->
                        val row = rows.maxBy { it.second.id }.second
                        selected[day] = Point(day, row.weightKg.toDouble(), "Dziennik wagi")
                    }
                selected.values.toList()
            }
            Metric.FAT -> scaleRows.filter { (_, row) -> row.values["fat"]?.let { it.isFinite() && it in 0.0..100.0 } == true }
                .groupBy { it.first }.map { (day, rows) ->
                    val row = rows.maxBy { it.second.time }.second
                    Point(day, row.values.getValue("fat"), row.source + " • szacunek wagi")
                }
            Metric.STRENGTH -> {
                val chosen = strength.filter { it.exercise == exercise }
                val loaded = chosen.any { it.kg > 0.0 }
                chosen.filter { inRange(it.day) && (!loaded || it.kg > 0.0) }.groupBy { it.day }.map { (day, rows) ->
                    Point(day, rows.maxOf { if (loaded) it.kg else it.reps.toDouble() },
                        countLabel(rows.size) + " • " + (if (loaded) "największy ciężar" else "najwięcej powtórzeń"))
                }
            }
            Metric.VOLUME -> strength.filter { inRange(it.day) && it.kg > 0.0 }.groupBy { it.day }.map { (day, rows) ->
                Point(day, rows.sumOf { it.kg * it.reps }, countLabel(rows.size) + " z zapisanym ciężarem")
            }
            else -> {
                fun value(row: BodyMeasurementEntity): Double = when (metric) {
                    Metric.WAIST -> row.waistCm
                    Metric.HIPS -> row.hipsCm
                    Metric.CHEST -> row.chestCm
                    Metric.ARMS -> row.armsCm
                    Metric.THIGHS -> row.thighsCm
                    else -> 0f
                }.toDouble()
                body.filter { (_, row) -> circumference(value(row)) }.groupBy { it.first }.map { (day, rows) ->
                    val row = rows.maxWith(compareBy<Pair<LocalDate, BodyMeasurementEntity>> { it.second.timestamp }.thenBy { it.second.id }).second
                    Point(day, value(row), bodySource(row))
                }
            }
        }
        val ownWeight = metric == Metric.STRENGTH && strength.filter { it.exercise == exercise }.none { it.kg > 0.0 }
        val note = when (metric) {
            Metric.WEIGHT -> "Jeden zapis na dzień: pierwszeństwo ma dziennik wagi, potem pomiar i odczyt z wagi. Braków nie uzupełniamy."
            Metric.FAT -> "Szacunek zapisany przez wagę, zależny m.in. od nawodnienia. Porównuj odczyty z tej samej wagi."
            Metric.STRENGTH -> if (ownWeight) "Najwięcej zapisanych powtórzeń w serii, bez ciężaru zewnętrznego."
                else "Największy zapisany ciężar dla tego samego ćwiczenia; nie szacujemy 1RM."
            Metric.VOLUME -> "Suma ciężar × powtórzenia w dniu. Bez serii na czas i bez zapisanego ciężaru."
            else -> "Ostatni ważny pomiar danego obwodu w każdym dniu; brak nie oznacza zera."
        }
        return Series(points.sortedBy { it.date }, if (ownWeight) "powt." else metric.unit, note)
    }
}
