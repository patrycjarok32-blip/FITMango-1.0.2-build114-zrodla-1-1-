package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import com.example.data.MealPlanEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.WeightLogEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Explicit, local consultation snapshot. Only the selected report text may be exported.
 * No photos, profile identity, credentials, source IDs, notes or raw backup data. */
internal data class DietitianHistoryReport(
    val from: LocalDate, val through: LocalDate, val preview: String,
) {
    val fileName: String get() = "FITMango-raport-${from}-${through}.txt"
}

internal object DietitianHistoryReportSupport {
    private val pl = Locale.forLanguageTag("pl-PL")
    private fun date(raw: String): LocalDate? = runCatching { LocalDate.parse(raw) }.getOrNull()
    private fun number(value: Double): String = String.format(pl, "%.1f", value)
    private fun kind(kind: CompletedSportKind): String = when (kind) {
        CompletedSportKind.STRENGTH -> "siłowy"
        CompletedSportKind.RUN -> "bieg"
        CompletedSportKind.TREADMILL -> "bieżnia"
        CompletedSportKind.MOBILITY -> "mobilność"
        CompletedSportKind.CYCLING -> "rower"
        CompletedSportKind.WALK -> "spacer"
        CompletedSportKind.CARDIO -> "cardio"
        CompletedSportKind.OTHER -> "inna aktywność"
    }

    fun build(
        today: LocalDate, range: Int,
        weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>,
        diary: List<HabitDay>, confirmations: List<EnergyConfirmation>,
        sports: SportsData, workouts: List<WorkoutSession>,
        breaks: List<DietBreak>, phases: List<ReductionPhase>, settings: EffectsSettings,
        energy: List<DailyEnergy> = emptyList(), meals: List<MealPlanEntity> = emptyList(),
        ingredients: List<RecipeIngredientEntity> = emptyList(),
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(),
    ): DietitianHistoryReport {
        require(range in listOf(14, 30, 90))
        val from = today.minusDays(range.toLong())
        val through = today.minusDays(1)
        val dates = (0 until range).map { from.plusDays(it.toLong()) }
        val selected = from..through
        val paused = breaks.any { today in it }
        val daysByDate = diary.distinctBy { it.date }.associateBy { it.date }
        val audit = PlateauAuditSupport.analyze(from, through, today, diary, energy, confirmations,
            sports.history, meals, ingredients, zone)
        val approved = audit.approvedFoodDates.toSet()
        val estimated = audit.estimatedPortionDates.toSet()
        val overlaps = audit.overlappingSessionsDates.toSet()
        val weightsByDate = EffectsSupport.weightPoints(weights, measurements).mapNotNull { p ->
            date(p.date)?.takeIf { it in selected }?.let { it to p.kg }
        }.toMap()
        val measurementDates = measurements.mapNotNull { row ->
            date(row.date)?.takeIf { it in selected }?.let { it to row }
        }.groupBy({ it.first }, { it.second })
        val sessions = CompletedSportFacts.rows(sports, workouts, from, through, zone, now)
            .groupBy { it.date }
        val daily = sports.daily.mapNotNull { row ->
            date(row.date)?.takeIf { it in selected }?.let { it to row }
        }.groupBy({ it.first }, { it.second }).mapValues { (_, rows) -> rows.maxBy { it.readAt } }

        // A break, a new phase and a dated calorie goal change each start a separate stage.
        val floor = listOfNotNull(
            breaks.filter { it.through < today }.maxOfOrNull { it.resumes },
            phases.filter { it.start <= today }.maxOfOrNull { it.start },
            settings.goalChanged?.let(::date)?.takeIf { it <= today },
            settings.lastAdjustment?.let(::date)?.takeIf { it <= today },
            from,
        ).maxOrNull() ?: from
        val datedGoals = dates.filter { it >= floor }.mapNotNull { d ->
            daysByDate[d.toString()]?.takeIf { it.meals.isNotEmpty() && it.targetCalories > 0 }?.let { d to it.targetCalories }
        }
        val savedGoal = datedGoals.lastOrNull()?.second
        val changedAt = datedGoals.lastOrNull { it.second != savedGoal }?.let { changed ->
            datedGoals.firstOrNull { it.first > changed.first && it.second == savedGoal }?.first
        }
        val currentFloor = maxOf(floor, changedAt ?: floor)
        fun inBreak(d: LocalDate) = breaks.any { d in it }
        fun current(d: LocalDate) = !paused && d >= currentFloor && !inBreak(d)
        val activeDates = dates.filter(::current)
        val validActive = activeDates.mapNotNull { d ->
            daysByDate[d.toString()]?.takeIf { d in approved && d !in estimated && it.nutritionComplete && it.calories > 0 }
        }
        fun measurementLine(row: BodyMeasurementEntity): String? = listOf(
            "pas" to row.waistCm, "biodra" to row.hipsCm, "klatka" to row.chestCm,
            "ramiona" to row.armsCm, "uda" to row.thighsCm,
        ).mapNotNull { (name, value) ->
            value.takeIf { it.isFinite() && it in 20f..300f }?.let { "$name ${number(it.toDouble())} cm" }
        }.takeIf { it.isNotEmpty() }?.joinToString(", ")

        val text = buildString {
            appendLine("FITMango • raport dla dietetyka")
            appendLine("Zakres: $from – $through ($range zakończonych dni, bez dzisiaj).")
            appendLine("Dane z zapisów użytkownika. Kalorie i makro są szacunkami; nie stanowią pomiaru metabolizmu.")
            appendLine("Dni przerwy i wcześniejszych etapów zachowano w historii, ale nie w podsumowaniu bieżącego etapu.")
            appendLine("Brak zapisu nie oznacza zera, a brak zapisanej sesji nie oznacza braku aktywności.")
            appendLine()
            appendLine("BIEŻĄCY ETAP")
            if (paused) appendLine("Przerwa od diety – brak bieżącej oceny.")
            else if (activeDates.isEmpty()) appendLine("Brak zakończonych dni bieżącego etapu.")
            else {
                appendLine("Od ${activeDates.first()} do ${activeDates.last()}.")
                appendLine("Zatwierdzone, pełne zapisy bez oznaczonych szacunkowych porcji: ${validActive.size}/${activeDates.size} dni.")
                // Do not present a sparse average as the true intake for the entire period.
                if (validActive.isNotEmpty()) {
                    appendLine("Średnia wyłącznie z tych ${validActive.size} dni: ${number(validActive.map { it.calories.toDouble() }.average())} kcal/dzień; B ${number(validActive.map { it.protein.toDouble() }.average())} g/dzień.")
                } else appendLine("Średnia spożycia: brak porównywalnych zapisów.")
                val currentWeights = activeDates.mapNotNull { d -> weightsByDate[d]?.let { d to it } }
                appendLine("Pomiary wagi: ${currentWeights.size}" + if (currentWeights.isEmpty()) "." else
                    "; pierwszy ${number(currentWeights.first().second)} kg (${currentWeights.first().first}), ostatni ${number(currentWeights.last().second)} kg (${currentWeights.last().first}).")
                appendLine("Zapisane zakończone sesje: ${activeDates.sumOf { sessions[it].orEmpty().size }} (możliwe brakujące lub podobne zapisy).")
            }
            appendLine()
            appendLine("HISTORIA DZIENNA")
            dates.forEach { d ->
                val label = when { inBreak(d) -> "PRZERWA OD DIETY"; current(d) -> "bieżący etap"; else -> "wcześniejszy etap" }
                appendLine("$d • $label")
                val row = daysByDate[d.toString()]?.takeIf { it.meals.isNotEmpty() }
                if (row == null) appendLine("  Żywienie: brak zapisu.")
                else {
                    val quality = buildList {
                        add(if (inBreak(d)) "bez zatwierdzania (przerwa)" else if (d in approved) "zatwierdzono" else "niezatwierdzone lub zmienione")
                        if (!row.nutritionComplete || row.calories <= 0) add("niepełne dane")
                        if (d in estimated) add("szacunkowa porcja")
                    }.joinToString(", ")
                    appendLine("  Żywienie (${row.meals.size} zapisanych pozycji, suma): ${row.calories.takeIf { it > 0 }?.let { "$it kcal" } ?: "brak pełnych kalorii"}; B ${row.protein} g, W ${row.carbs} g, T ${row.fat} g • $quality.")
                    if (!inBreak(d)) appendLine("  Zapisany cel dnia: ${row.targetCalories.takeIf { it > 0 }?.let { "$it kcal" } ?: "brak danych"}.")
                }
                appendLine("  Waga: ${weightsByDate[d]?.let { "${number(it)} kg" } ?: "brak pomiaru"}.")
                val circumference = measurementDates[d].orEmpty()
                    .sortedWith(compareBy<BodyMeasurementEntity> { it.timestamp }.thenBy { it.id })
                    .mapNotNull(::measurementLine).distinct()
                appendLine("  Obwody: ${circumference.takeIf { it.isNotEmpty() }?.joinToString(" / ") ?: "brak pomiaru"}.")
                val activities = sessions[d].orEmpty()
                if (activities.isEmpty()) appendLine("  Zakończone sesje: brak zapisanych.")
                else activities.forEach { s ->
                    val duration = s.minutes?.let { "$it min" } ?: "czas nieodczytany"
                    val distance = s.distanceKm?.let { ", ${number(it)} km" }.orEmpty()
                    appendLine("  Aktywność: ${kind(s.kind)} • $duration$distance.")
                }
                if (d in overlaps) appendLine("  Uwaga: możliwe nakładanie się aktywności (niepotwierdzony duplikat).")
                val day = daily[d]
                val steps = day?.steps?.takeIf { it >= 0 }?.toString() ?: "brak odczytu"
                val sleep = day?.sleepMinutes?.takeIf { it in 1L..1440L }?.let {
                    "$it min" + if (day?.sleepEstimated == true) " (szacunek)" else ""
                } ?: "brak odczytu"
                appendLine("  Kroki: $steps • sen: $sleep.")
                appendLine()
            }
            appendLine("Czas sesji może obejmować przerwy. Nie sumujemy kalorii zegarka. Raport nie diagnozuje przyczyn zmian wagi.")
            append("Raport nie zawiera danych identyfikacyjnych profilu, zdjęć, kluczy API ani kopii zapasowej.")
        }
        return DietitianHistoryReport(from, through, text)
    }
}
