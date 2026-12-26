package com.example.viewmodel

import java.time.LocalDate

object SportRecoveryAssessment {
    data class Result(val message: String, val activeDays: Int)
    fun evaluate(energy: Int?, fatigue: Int?, sleepMinutes: Long?, activeDays: Int): Result {
        val e = energy?.takeIf { it in 1..5 }
        val f = fatigue?.takeIf { it in 1..5 }
        val sleep = sleepMinutes?.takeIf { it in 1L..1440L }
        val days = activeDays.coerceIn(0, 3)
        val message = when {
            e != null && e <= 2 || f != null && f >= 4 || sleep != null && sleep < 360L ->
                "Rozważ odpoczynek lub lżejszą aktywność."
            e == null || f == null || sleep == null ->
                "Niepełne dane — oceń samopoczucie i uzupełnij sen przed zwiększeniem obciążenia."
            days == 3 -> "Trzy dni z treningiem z rzędu — sprawdź regenerację przed kolejną sesją."
            e >= 4 && f <= 2 -> "Samopoczucie sprzyja aktywności; dostosuj intensywność do siebie."
            else -> "Dostosuj intensywność do samopoczucia."
        }
        return Result(message, days)
    }

    /** An optional suggestion only when recently recorded check-ins support it. */
    data class LighterWeek(val evidence: String) {
        val advice: String = "Rozważ lżejszy tydzień: mniej serii lub mniejszy ciężar i spokojniejszy ruch. To wskazówka; plan pozostaje bez zmian."
    }

    fun lighterWeek(data: SportsData, today: LocalDate, workouts: List<WorkoutSession> = emptyList()): LighterWeek? {
        val from = today.minusDays(6).toString()
        val through = today.toString()
        val notes = data.recovery.filter { it.date in from..through && it.energy in 1..5 && it.fatigue in 1..5 }
            .distinctBy { it.date }
        val latest = notes.maxByOrNull { it.date } ?: return null
        fun adverse(note: RecoveryCheck) = note.energy <= 2 || note.fatigue >= 4
        // Don't call old concerns current, or infer fatigue from hard workouts alone.
        if (latest.date < today.minusDays(1).toString() || !adverse(latest)) return null
        val adverseCount = notes.count(::adverse)
        val hardCount = workouts.asSequence().filter { it.date in from..through && it.ended > 0L &&
            it.effort in 8..10 && it.entries.any { entry -> entry.done } }.map { it.date }.distinct().count()
        if (adverseCount >= 3) return LighterWeek("Ostatnie 7 dni: mała energia lub duże zmęczenie w $adverseCount z ${notes.size} zapisanych dni.")
        if (adverseCount >= 2 && hardCount >= 2) return LighterWeek("Ostatnie 7 dni: mała energia lub duże zmęczenie w $adverseCount z ${notes.size} zapisanych dni; wysiłek 8–10/10 w $hardCount dniach treningu siłowego.")
        return null
    }
}
