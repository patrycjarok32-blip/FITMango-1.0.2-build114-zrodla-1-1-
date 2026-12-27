package com.example.viewmodel

import java.time.LocalDate
import kotlin.math.floor

/** Local, conservative coaching rule. History and the training plan are never edited here. */
internal object StrengthLoadProgression {
    data class Evidence(val day: String, val effort: Int, val sets: List<WorkoutEntry>)
    data class Hint(val action: String, val reason: String, val evidence: List<Evidence>,
                    val currentKg: Double? = null, val ceilingKg: Double? = null,
                    val quickAdvice: String = action, val currentRir: Int? = null)

    fun evaluate(exercise: String, targetSets: Int, targetReps: Int, workouts: List<WorkoutSession>,
                 day: LocalDate, before: Long = Long.MAX_VALUE,
                 latestActual: WorkoutSetSupport.PreviousLoad? = null,
                 currentRir: Int? = null): Hint {
        val evidence = workouts.asSequence()
            .filter { it.ended > 0L && it.ended <= before && it.date <= day.toString() }
            .sortedByDescending { it.ended }
            .distinctBy { it.id }
            .mapNotNull { workout ->
                val sets = workout.entries.filter { it.exercise.trim().equals(exercise.trim(), ignoreCase = true) }
                if (sets.isEmpty()) null else Evidence(workout.date, workout.effort, sets)
            }.take(2).toList()

        fun hint(action: String, reason: String, currentKg: Double? = null, ceilingKg: Double? = null,
                 quickAdvice: String = action) =
            Hint(action, reason, evidence, currentKg, ceilingKg, quickAdvice, currentRir)

        if (currentRir != null && currentRir in 0..1)
            return hint("Nie zwiększaj ciężaru ani powtórzeń", "W dzisiejszej serii zgłoszono mały zapas ($currentRir RIR). Nie próbuj serii do upadku; odpocznij i dostosuj wysiłek.",
                latestActual?.kg, quickAdvice = "Mały zapas w tej sesji — nie zwiększaj ciężaru ani powtórzeń.")
        if (targetSets !in 1..12 || targetReps !in 1..30)
            return hint("Brak porównywalnego celu", "Potrzebuję stałej liczby serii i powtórzeń z planu.",
                quickAdvice = "Trzymaj się planu — brak porównywalnego celu.")
        if (evidence.isEmpty() && latestActual == null)
            return hint("Dobierz komfortowy ciężar", "Brak zapisów tego ćwiczenia. Zacznij od znanego, lekkiego obciążenia lub masy własnej, które pozwalają kontrolować ruch. Nie testuj maksymalnego ciężaru.",
                quickAdvice = "Pierwsze ćwiczenie: wybierz komfortowy ciężar, bez testu maksimum.")
        if (evidence.size < 2 || evidence[0].day == evidence[1].day ||
            evidence.any { it.day < day.minusWeeks(8).toString() })
            return hint("Zbierz dwa porównywalne treningi", "Zapisz serie tego ćwiczenia w dwa różne dni w ostatnich 8 tygodniach.",
                quickAdvice = "Bez podwyżki — zbierz dwa porównywalne treningi.")
        if (evidence.any { it.sets.size != targetSets || it.sets.any { set -> !set.done } })
            return hint("Najpierw wykonaj wszystkie serie", "Dwie ostatnie sesje muszą odpowiadać liczbie serii w bieżącym planie.",
                quickAdvice = "Utrzymaj obciążenie — najpierw wszystkie serie.")
        val weights = evidence.flatMap { it.sets }.map { it.kg }
        if (weights.any { !it.isFinite() || it < 0.0 || it > 2000.0 })
            return hint("Brak poprawnych danych", "Sprawdź zapisane obciążenia.",
                quickAdvice = "Bez podwyżki — sprawdź zapisane obciążenia.")
        if (latestActual != null && (latestActual.workoutId == null || latestActual.kg !in weights))
            return hint("Sprawdź najnowszy zapis", "Najnowsze obciążenie nie odpowiada porównywalnym pełnym sesjom. Nie proponuję podwyżki.",
                quickAdvice = "Utrzymaj obciążenie — najnowszy zapis wymaga porównania.")
        if (weights.all { it == 0.0 })
            return hint("Bez sugestii w kilogramach", "W zapisach nie ma dodatkowego ciężaru. Nie zgaduję obciążenia dla ćwiczenia bez ciężaru.",
                quickAdvice = "Bez dodatkowego ciężaru — wykonuj cel z planu.")
        val weight = weights.distinct().singleOrNull()?.takeIf { it > 0.0 }
            ?: return hint("Porównaj serie przy tym samym ciężarze", "Dwie ostatnie sesje mają różne obciążenia. Nie proponuję podwyżki.",
                quickAdvice = "Bez podwyżki — porównaj serie przy tym samym ciężarze.")
        if (evidence.any { sample -> sample.sets.any { set -> set.done && set.rir?.let { it in 0..1 } == true } })
            return hint("Zostań przy obecnym ciężarze", "W jednej z dwóch sesji zapisano mały zapas powtórzeń (0–1). Nie zwiększaj ciężaru ani liczby powtórzeń na siłę.", weight,
                quickAdvice = "Utrzymaj obciążenie — poprzednio mały zapas powtórzeń.")
        if (evidence.any { it.effort in 8..10 })
            return hint("Zostań przy obecnym ciężarze", "Co najmniej jeden z dwóch treningów miał wysiłek 8/10 lub wyższy.", weight,
                quickAdvice = "Utrzymaj obciążenie — poprzednio wysoki wysiłek.")
        // Optional RIR already saved with every set can supply conservative reserve evidence
        // when a whole-session effort rating is missing. Never guess an unrated set.
        if (evidence.any { row -> row.effort !in 1..7 &&
                (row.effort != 0 || row.sets.any { it.rir?.let { r -> r in 3..5 } != true }) })
            return hint("Zostań przy obecnym ciężarze", "Brak pełnych danych o wysiłku lub zapasie powtórzeń.",
                weight, quickAdvice = "Utrzymaj obciążenie — brak pełnej oceny wysiłku.")
        if (evidence.any { it.sets.any { set -> set.reps < targetReps } })
            return hint("Zostań przy obecnym ciężarze", "Nie wszystkie serie osiągnęły cel $targetReps powt. Najpierw powtórz ten ciężar.", weight,
                quickAdvice = "Utrzymaj obciążenie — najpierw osiągnij cel powtórzeń.")
        if (evidence.any { it.sets.any { set -> set.reps <= targetReps } })
            return hint("Jeszcze nie zwiększaj", "Cel $targetReps powt. osiągnięty. Poczekaj, aż przy dobrej technice zrobisz co najmniej jedno powtórzenie więcej w każdej serii na dwóch sesjach. Nie rób powtórzeń na siłę.", weight,
                quickAdvice = "Ten sam ciężar; rozważ +1 powt. przy dobrej technice.")
        // Conservative app cap (5%), rounded down, not a required jump or an equipment assumption.
        val ceiling = (floor((weight * 1.05 + 1e-8) * 10.0) / 10.0).coerceAtMost(2000.0)
        if (ceiling <= weight)
            return hint("Zostań przy obecnym ciężarze", "Nie ma wystarczająco małego kroku w kilogramach.", weight,
                quickAdvice = "Utrzymaj obciążenie — brak bezpiecznie małego kroku.")
        return hint("Możesz rozważyć mały wzrost", "W dwóch sesjach przy tym samym ciężarze wszystkie serie przekroczyły cel o co najmniej jedno powtórzenie. Zwiększ tylko, jeśli ruch był kontrolowany, bez bólu i masz dostępny tak mały skok.", weight, ceiling,
            quickAdvice = "Rozważ mały wzrost (maks. ${kg(ceiling)} kg), przy dobrej technice i bez bólu.")
    }

    /** Today's observed recovery can veto a progression, never create one. */
    fun withRecovery(hint: Hint, recovery: SportRecoveryAssessment.Result?): Hint {
        if (recovery?.level != SportRecoveryAssessment.Level.CAUTION) return hint
        if (hint.currentRir?.let { it in 0..1 } == true) return hint
        if (hint.ceilingKg == null && !hint.quickAdvice.contains("+1 powt.")) return hint
        return hint.copy(
            action = "Dziś bez zwiększania obciążenia",
            reason = (recovery.cautionReason ?: recovery.message) +
                " Wcześniejsze wyniki sugerują możliwość progresji, ale dziś rozważ lżejszy wysiłek.",
            ceilingKg = null,
            quickAdvice = "Dziś bez podwyżki ciężaru ani powtórzeń — zadbaj o regenerację."
        )
    }

    fun rirLabel(value: Int?): String = when (value) {
        null -> "nie oceniono"
        5 -> "5+"
        else -> value.toString()
    }

    fun kg(value: Double): String = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', ',')

    fun aiDraft(exercise: String, targetSets: Int, targetReps: Int, hint: Hint): String = buildString {
        append("Pomóż mi ocenić progresję w ćwiczeniu: ").append(exercise.trim().take(120)).append(". ")
        append("Bieżący cel: ${targetSets} serii po ${targetReps} powtórzeń.\n")
        hint.evidence.forEach { sample ->
            append(sample.day).append(": ")
            append(sample.sets.joinToString("; ") { set ->
                if (!set.done) "seria niewykonana" else "${kg(set.kg)} kg × ${set.reps} · RIR ${rirLabel(set.rir)}"
            })
            append(". Ocena wysiłku całej sesji: ")
            append(if (sample.effort in 1..10) "${sample.effort}/10" else "brak").append(".\n")
        }
        if (hint.evidence.isEmpty()) append("Brak porównywalnych zapisów.\n")
        hint.currentRir?.let { append("Najmniejszy zgłoszony zapas w bieżącej sesji: RIR ${rirLabel(it)}.\n") }
        append("Lokalna wskazówka: ").append(hint.action).append(". ").append(hint.reason).append("\n")
        if (hint.ceilingKg != null) append("Nie proponuj więcej niż ${kg(hint.ceilingKg)} kg i nie zgaduj dostępnych skoków. ")
        else append("Nie proponuj zwiększenia ciężaru w kilogramach na podstawie tych zapisów. ")
        append("Wyjaśnij, co sprawdzić w następnym treningu. Nie zakładaj, że znasz technikę, ból, sprzęt albo nieoceniony zapas powtórzeń. Nie zmieniaj mojego planu.")
    }
}
