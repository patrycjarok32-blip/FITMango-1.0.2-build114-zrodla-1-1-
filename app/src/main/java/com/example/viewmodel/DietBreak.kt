package com.example.viewmodel

import android.content.Context
import android.content.SharedPreferences
import com.example.data.PersonalDataGate
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class DietBreak(val start: LocalDate, val through: LocalDate) {
    init { require(!through.isBefore(start)) }
    operator fun contains(day: LocalDate) = !day.isBefore(start) && !day.isAfter(through)
    val resumes: LocalDate get() = through.plusDays(1)

    companion object {
        fun decode(raw: String): List<DietBreak> = raw.lineSequence().mapNotNull { line ->
            val dates = line.split('/')
            if (dates.size != 2) null else runCatching {
                DietBreak(LocalDate.parse(dates[0]), LocalDate.parse(dates[1]))
                    .takeIf { it.start >= LocalDate.of(2000, 1, 1) && it.through <= LocalDate.of(9999, 12, 30) }
            }.getOrNull()
        }.distinct().sortedBy { it.start }.toList().takeLast(60)

        fun pausedDays(ranges: List<DietBreak>, from: LocalDate, count: Int): Set<LocalDate> =
            (0 until count).map { from.plusDays(it.toLong()) }.filter { day -> ranges.any { day in it } }.toSet()

        /** Current goal analysis never joins data across a diet break. During a break the floor
         * is in the future, leaving an intentionally empty analysis. */
        fun analysisFloor(ranges: List<DietBreak>, today: LocalDate, phases: List<ReductionPhase> = emptyList()): LocalDate? {
            val resume = ranges.filter { it.start <= today }.maxOfOrNull { it.resumes } ?: return null
            return maxOf(resume, phases.filter { it.start in resume..today }.maxOfOrNull { it.start } ?: resume)
        }

        fun end(ranges: List<DietBreak>, today: LocalDate): List<DietBreak> = ranges.mapNotNull {
            when {
                it.through < today -> it
                it.start < today -> DietBreak(it.start, today.minusDays(1))
                else -> null
            }
        }
    }
}

/** Stored with FITMango's usual backed-up settings; never changes profiles, targets, or diary data. */
internal class DietBreakStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
    fun read(): List<DietBreak> = DietBreak.decode(prefs.all[KEY] as? String ?: "")

    val ranges = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY || key == null) trySend(Unit)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun set(today: LocalDate, start: LocalDate, through: LocalDate) = change { ranges ->
        val current = ranges.firstOrNull { today in it }
        require(start >= today || start == current?.start) { "Początek nowej przerwy nie może być w przeszłości." }
        require(through >= start && through >= today && through <= today.plusYears(2)) { "Wybierz prawidłową datę końca przerwy." }
        val keep = if (start == current?.start) ranges.filter { it.through < today } else DietBreak.end(ranges, today)
        keep + DietBreak(start, through)
    }

    suspend fun resume(today: LocalDate) = change { DietBreak.end(it, today) }

    private suspend fun change(update: (List<DietBreak>) -> List<DietBreak>) = withContext(Dispatchers.IO) {
        PersonalDataGate.mutex.withLock {
            val old = prefs.all[KEY] as? String
            val next = update(DietBreak.decode(old.orEmpty())).takeLast(60).joinToString("\n") { "${it.start}/${it.through}" }
            if (!prefs.edit().putString(KEY, next).commit()) {
                val rollback = prefs.edit()
                if (old == null) rollback.remove(KEY) else rollback.putString(KEY, old)
                rollback.commit()
                error("Nie udało się zapisać przerwy.")
            }
            Unit
        }
    }

    companion object { private const val KEY = "diet_break_ranges_v1" }
}
