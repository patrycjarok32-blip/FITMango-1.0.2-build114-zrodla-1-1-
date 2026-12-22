package com.example.viewmodel

import android.content.Context
import android.content.SharedPreferences
import com.example.data.BodyMeasurementEntity
import com.example.data.PersonalDataGate
import com.example.data.WeightLogEntity
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** User-confirmed reference values, separate from the actual measurement diary. */
internal data class ReductionPhase(
    val start: LocalDate, val weight: Double, val waist: Double?, val hips: Double?, val calories: Int, val goal: String = "Redukcja",
) {
    init {
        require(start >= LocalDate.of(2000, 1, 1) && start < LocalDate.of(9999, 12, 30))
        require(weight in 30.0..400.0)
        require(waist == null || waist in 20.0..300.0)
        require(hips == null || hips in 20.0..300.0)
        require(calories > 0 && goal in listOf("Redukcja", "Rekompozycja"))
    }
}

internal data class DietHistoryPeriod(val from: LocalDate, val through: LocalDate, val title: String,
                                    val phase: ReductionPhase? = null) {
    fun includes(day: LocalDate) = day in from..through
}
internal data class ReductionMetric(val first: Double?, val last: Double?, val count: Int) {
    val change: Double? get() = if (first != null && last != null && count >= 2) last - first else null
}
internal data class ReductionPeriodSummary(val weight: ReductionMetric, val waist: ReductionMetric, val hips: ReductionMetric)

internal object ReductionPhaseSupport {
    fun encode(phases: List<ReductionPhase>): String = JSONArray().apply {
        phases.forEach { phase ->
            put(JSONObject().put("start", phase.start.toString()).put("weight", phase.weight)
                .put("waist", phase.waist ?: JSONObject.NULL).put("hips", phase.hips ?: JSONObject.NULL)
                .put("calories", phase.calories).put("goal", phase.goal))
        }
    }.toString()

    fun decode(raw: String): List<ReductionPhase> {
        if (raw.isBlank()) return emptyList()
        val rows = JSONArray(raw)
        val phases = (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            ReductionPhase(LocalDate.parse(row.getString("start")), row.getDouble("weight"),
                if (row.isNull("waist")) null else row.getDouble("waist"),
                if (row.isNull("hips")) null else row.getDouble("hips"), row.getInt("calories"), row.optString("goal", "Redukcja"))
        }.sortedBy { it.start }
        require(phases.distinctBy { it.start }.size == phases.size)
        return phases
    }

    fun eligibleBreak(phases: List<ReductionPhase>, breaks: List<DietBreak>, today: LocalDate): DietBreak? {
        if (breaks.any { today in it }) return null
        val last = breaks.filter { it.through < today }.maxByOrNull { it.through } ?: return null
        return last.takeIf { phases.none { p -> p.start > last.through } }
    }

    fun periods(phases: List<ReductionPhase>, breaks: List<DietBreak>, earliest: LocalDate?, today: LocalDate): List<DietHistoryPeriod> {
        val starts = phases.filter { it.start <= today }.sortedBy { it.start }
        val pauses = breaks.filter { it.start <= today }.sortedBy { it.start }
        val first = listOfNotNull(earliest?.takeIf { it <= today }, starts.firstOrNull()?.start, pauses.firstOrNull()?.start).minOrNull() ?: return emptyList()
        val boundaries = (listOf(first, today.plusDays(1)) + starts.map { it.start } +
            pauses.flatMap { listOf(it.start, minOf(it.resumes, today.plusDays(1))) }).distinct().sorted()
        return boundaries.zipWithNext().map { (from, until) ->
            val pause = pauses.firstOrNull { from in it }
            val phase = starts.lastOrNull { it.start <= from }
                ?.takeIf { p -> pauses.none { it.start >= p.start && it.start <= from } }
            val title = when {
                pause != null -> "Diet Break"
                phase != null -> "${phase.goal} ${starts.take(starts.indexOf(phase) + 1).count { it.goal == phase.goal }}"
                pauses.any { it.through < from } -> "Po przerwie • bez nowego etapu"
                else -> "Przed przerwą • wcześniejsze zapisy"
            }
            DietHistoryPeriod(from, until.minusDays(1), title, phase)
        }.asReversed()
    }

    fun date(raw: String): LocalDate? = EffectsSupport.normalizedDate(raw)?.let { LocalDate.parse(it) }

    fun summarize(period: DietHistoryPeriod, weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>): ReductionPeriodSummary {
        val phase = period.phase
        fun metric(rows: List<Pair<LocalDate, Double>>, baseline: Double?): ReductionMetric {
            val ordered = rows.filter { period.includes(it.first) && (baseline == null || it.first > period.from) }.sortedBy { it.first }
            val values = listOfNotNull(baseline) + ordered.map { it.second }
            return ReductionMetric(values.firstOrNull(), values.lastOrNull(), values.size)
        }
        val weightPoints = EffectsSupport.weightPoints(weights, measurements).mapNotNull { p -> date(p.date)?.let { it to p.kg } }
        fun circumference(value: (BodyMeasurementEntity) -> Float): List<Pair<LocalDate, Double>> =
            measurements.filter { value(it) in 20f..300f }.mapNotNull { row -> date(row.date)?.let { it to row } }
                .groupBy({ it.first }, { it.second }).map { (day, rows) ->
                    day to value(rows.maxWithOrNull(compareBy<BodyMeasurementEntity> { it.timestamp }.thenBy { it.id })!!).toDouble()
                }
        return ReductionPeriodSummary(metric(weightPoints, phase?.weight),
            metric(circumference { it.waistCm }, phase?.waist), metric(circumference { it.hipsCm }, phase?.hips))
    }
}

internal class ReductionPhaseStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
    fun read() = ReductionPhaseSupport.decode(prefs.getString(KEY, "").orEmpty())
    val phases = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == KEY || key == null) trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun start(today: LocalDate, phase: ReductionPhase) = withContext(Dispatchers.IO) {
        PersonalDataGate.mutex.withLock {
            val existing = read()
            val pause = requireNotNull(ReductionPhaseSupport.eligibleBreak(existing, DietBreakStore(app).read(), today)) {
                "Nowy etap można rozpocząć po zakończonej przerwie, tylko raz."
            }
            require(phase.start in pause.resumes..today) { "Wybierz dzień po zakończeniu przerwy, nie później niż dziś." }
            val old = prefs.getString(KEY, null)
            if (!prefs.edit().putString(KEY, ReductionPhaseSupport.encode(existing + phase)).commit()) {
                val rollback = prefs.edit()
                if (old == null) rollback.remove(KEY) else rollback.putString(KEY, old)
                rollback.commit()
                error("Nie udało się zapisać etapu.")
            }
            Unit
        }
    }
    companion object { const val KEY = "reduction_phases_v1" }
}
