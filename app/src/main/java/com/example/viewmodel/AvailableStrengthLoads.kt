package com.example.viewmodel

import java.util.Locale

/** User-entered, achievable external loads in the same kilogram convention as the workout log. */
internal object AvailableStrengthLoads {
    const val MAX_LOADS = 80
    fun key(exercise: String) = exercise.trim().lowercase(Locale.ROOT)

    fun normalize(loads: List<Double>): List<Double> {
        require(loads.size <= MAX_LOADS && loads.all { it.isFinite() && it in 0.0..2000.0 }) {
            "Wpisz maksymalnie 80 poprawnych ciężarów (0–2000 kg)."
        }
        return loads.map { if (it == 0.0) 0.0 else it }.distinct().sorted()
    }

    /** Semicolon or whitespace separates values; comma is a decimal mark, not a list separator. */
    fun parse(text: String): List<Double>? {
        if (text.isBlank()) return emptyList()
        val values = text.trim().split(Regex("[;\\s]+")).map { token ->
            if (!token.matches(Regex("\\d+(?:[.,]\\d+)?"))) return null
            token.replace(',', '.').toDoubleOrNull() ?: return null
        }
        return runCatching { normalize(values) }.getOrNull()
    }

    fun update(data: SportsData, exercise: String, loads: List<Double>): SportsData {
        val name = key(exercise)
        require(name.length in 1..120) { "Brak prawidłowej nazwy ćwiczenia." }
        val normalized = normalize(loads)
        return data.copy(availableExerciseLoads = if (normalized.isEmpty()) data.availableExerciseLoads - name
            else data.availableExerciseLoads + (name to normalized))
    }

    fun forExercise(data: SportsData, exercise: String) = data.availableExerciseLoads[key(exercise)].orEmpty()

    /**
     * Only refine an existing conservative hint. A list can never turn a hold/no-increase
     * recommendation into an increase. Pick the smallest actual available step within the cap.
     */
    fun adjustHint(hint: StrengthLoadProgression.Hint, loads: List<Double>): StrengthLoadProgression.Hint {
        if (loads.isEmpty()) return hint
        val current = hint.currentKg ?: return hint
        if (current !in loads) return hint.copy(
            ceilingKg = null,
            action = "Sprawdź dostępne ciężary",
            reason = hint.reason + " Ostatni ciężar nie jest na Twojej liście. Nie proponuję podwyżki; wybierz świadomie dostępne obciążenie.",
            quickAdvice = "Ostatni ciężar poza listą — nie zwiększaj ciężaru ani powtórzeń na siłę."
        )
        val ceiling = hint.ceilingKg ?: return hint
        val step = loads.filter { it.isFinite() && it > current && it <= ceiling }.minOrNull()
        return if (step == null) hint.copy(
            ceilingKg = null,
            action = "Zostań przy obecnym ciężarze",
            reason = hint.reason + " Na Twojej liście nie ma odpowiednio małego kroku.",
            quickAdvice = "Utrzymaj obciążenie — brak małego dostępnego skoku."
        ) else hint.copy(
            ceilingKg = step,
            action = "Rozważ najmniejszy dostępny wzrost",
            reason = hint.reason + " Najmniejszy dostępny krok: ${StrengthLoadProgression.kg(step)} kg.",
            quickAdvice = "Rozważ ${StrengthLoadProgression.kg(step)} kg przy dobrej technice i bez bólu."
        )
    }
}
