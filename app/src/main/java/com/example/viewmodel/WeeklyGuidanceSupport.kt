package com.example.viewmodel

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class WeeklyGuidance(val action: String, val evidence: String, val cycle: String?)

internal object WeeklyGuidanceSupport {
    fun build(today: LocalDate, confirmedDays: Int, weights: List<WeightPoint>, cycleStarts: List<String>, analysisFloor: LocalDate? = null): WeeklyGuidance {
        val end = today.minusDays(1)
        val start = maxOf(today.minusDays(7), analysisFloor ?: LocalDate.MIN)
        if (analysisFloor != null && analysisFloor > today)
            return WeeklyGuidance("Przerwa od diety • nie zatwierdzaj dni.", "Dni przerwy nie wchodzą do oceny efektów.", null)
        if (start > end)
            return WeeklyGuidance("Nowy etap • poczekaj na zakończone dni.", "Przerwa nie wchodzi do oceny efektów.", null)
        val eligibleDays = java.time.temporal.ChronoUnit.DAYS.between(start, today).toInt()
        val valid = weights.mapNotNull { point ->
            date(point.date)?.takeIf { it <= end && (analysisFloor == null || it >= analysisFloor) && point.kg.isFinite() && point.kg in 30.0..400.0 }?.let { it to point.kg }
        }.toMap()
        val weighIns = valid.keys.count { it in start..end }
        val confirmed = confirmedDays.coerceIn(0, eligibleDays)
        val cycle = cycleEvidence(cycleStarts, valid, end)
        return when {
            confirmed < minOf(4, eligibleDays) -> WeeklyGuidance(
                "Przez najbliższy tydzień zapisuj posiłki i zatwierdzaj dzień dopiero, gdy wpisy są kompletne.",
                "Zatwierdzone dni: $confirmed z ostatnich $eligibleDays. Brakujących wpisów nie liczymy jako zera.", cycle
            )
            weighIns < 2 -> WeeklyGuidance(
                "Zapisz dwa ważenia w różne poranki przed kolejnym raportem, w podobnych warunkach.",
                "Pomiary wagi z ostatnich $eligibleDays dni: $weighIns. To za mało, by je porównać.", cycle
            )
            else -> WeeklyGuidance(
                "Porównaj średnią wagi dopiero po kolejnym tygodniu obserwacji, zamiast oceniać pojedyncze ważenie.",
                "Masz pomiary z $weighIns różnych dni. Sam tydzień nie przesądza o trendzie.", cycle
            )
        }
    }

    private fun cycleEvidence(starts: List<String>, valid: Map<LocalDate, Double>, end: LocalDate): String? {
        val dates = starts.mapNotNull(::date).filter { it <= end }.distinct().sorted()
        if (dates.isEmpty()) return null // No inference that cycle tracking is relevant for this person.
        if (dates.size < 2) return "Porównanie w podobnym momencie cyklu będzie możliwe po zapisaniu dwóch początków cyklu i po co najmniej dwóch ważeniach w odpowiadających dniach każdego cyklu."
        val current = dates.last()
        val previous = dates[dates.lastIndex - 1]
        val length = current.toEpochDay() - previous.toEpochDay()
        val day = end.toEpochDay() - current.toEpochDay() + 1
        if (length !in 15L..60L || day > length) {
            return "Z zapisanych dat nie ma teraz porównywalnego okna cyklu. Porównuj ważenia z odpowiadających dni liczonych od początku dwóch cykli."
        }
        val from = (day - 3).coerceAtLeast(1)
        val label = if (from == day) "dzień $day" else "dni $from–$day"
        val recent = (from..day).mapNotNull { offset ->
            valid[current.plusDays(offset - 1)]?.let { offset to it }
        }.toMap()
        val older = (from..day).mapNotNull { offset ->
            valid[previous.plusDays(offset - 1)]?.let { offset to it }
        }.toMap()
        val matched = recent.keys.intersect(older.keys)
        if (matched.size < 2) {
            return "Porównanie cyklu ($label): potrzeba co najmniej dwóch takich samych dni cyklu z pomiarami w obu cyklach. Na razie: ${recent.size} w bieżącym i ${older.size} w poprzednim, wspólnych dni: ${matched.size}."
        }
        val change = matched.map { recent.getValue(it) - older.getValue(it) }.average()
        val diff = String.format(Locale.forLanguageTag("pl-PL"), "%+.2f kg", change)
        return "Porównanie cyklu ($label): zmiana średniej $diff z ${matched.size} odpowiadających dni. To porównanie dni od początku cyklu, nie potwierdzenie fazy hormonalnej."
    }

    private fun date(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
}
