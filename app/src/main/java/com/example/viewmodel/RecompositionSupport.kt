package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import java.time.LocalDate

internal data class RecompositionReport(
    val from: LocalDate, val through: LocalDate,
    val weightStartMean: Double?, val weightEndMean: Double?, val weightDays: Int,
    val waist: ReductionMetric, val hips: ReductionMetric, val lifts: List<GoalLift>,
    val approvedDays: Int, val estimatedDays: Int, val meanCalories: Double?, val meanProtein: Double?,
    val sleepHours: Double?, val sleepDays: Int, val estimatedSleepDays: Int,
    val energy: Double?, val fatigue: Double?, val recoveryDays: Int, val strengthDays: Int,
) {
    val weightChange: Double? get() = if (weightStartMean != null && weightEndMean != null) weightEndMean - weightStartMean else null
    val higherLifts: Int get() = lifts.count { it.change.delta > 0 }
    val stableLifts: Int get() = lifts.count { it.change.delta == 0.0 }
    val lowerLifts: Int get() = lifts.count { it.change.delta < 0 }

    /** One next step from observed cross-signals. Never change targets from the trend. */
    fun focus(targetProtein: Int): String? {
        val protein = meanProtein
        // Only entirely complete, approved nutrition days support a numeric recommendation.
        if (targetProtein > 0 && approvedDays >= 3 && estimatedDays == 0 && protein != null &&
            protein.isFinite() && protein >= 0 && targetProtein - protein >= 10.0)
            return "Priorytet: domykaj aktualny cel białka (średnio brakuje ok. ${kotlin.math.round(targetProtein - protein).toInt()} g)."
        if (lowerLifts >= 2 && higherLifts == 0)
            return "Priorytet: sprawdź regenerację przed zwiększaniem ciężaru."
        if (waist.change?.let { it < 0 } == true && weightChange != null && higherLifts > 0 && lowerLifts == 0)
            return "Utrzymaj plan i porównaj kolejne pomiary; nie zmieniaj celu z samej wagi."
        return null
    }

    /** Cross-signal observation only: the weight comparison never determines a verdict. */
    val overview: String get() {
        val missing = buildList {
            if (waist.change == null) add("talii")
            if (weightChange == null) add("średnich wagi")
            if (lifts.isEmpty()) add("siły")
        }
        if (missing.isNotEmpty()) return "Brakuje porównania: ${missing.joinToString(", ")}."
        val w = requireNotNull(weightChange)
        val waistDelta = requireNotNull(waist.change)
        return when {
            waistDelta < 0 && higherLifts > 0 && lowerLifts == 0 && kotlin.math.abs(w) <= 0.2 ->
                "Przy podobnej średniej wagi talia jest mniejsza, a zapisane ciężary w części ćwiczeń wzrosły."
            waistDelta < 0 && higherLifts > 0 && lowerLifts == 0 ->
                "Talia jest mniejsza, a zapisane ciężary w części ćwiczeń wzrosły."
            higherLifts > 0 && lowerLifts > 0 ->
                "W jednych ćwiczeniach zapisany ciężar wzrósł, w innych spadł. Porównaj to z obwodami."
            waistDelta < 0 ->
                "Talia jest mniejsza. Zobacz też porównania ciężarów i średniej wagi."
            higherLifts > 0 ->
                "W części ćwiczeń zapisany ciężar wzrósł. Obwody i waga są osobnymi wskaźnikami."
            else -> "Porównaj obwody, średnie wagi i rzeczywiste zapisy siłowe. Sama waga nie ocenia efektów."
        }
    }
}

/** A factual observation of recorded measures, not a body-fat or muscle-mass calculator.
 * No calorie adjustment from body weight alone; resistance training and energy availability are
 * considered together. Background: https://pubmed.ncbi.nlm.nih.gov/34623696/ and
 * https://pubmed.ncbi.nlm.nih.gov/28698222/. */
internal object RecompositionSupport {
    fun build(today: LocalDate, range: Int, goalChanged: String?, weights: List<WeightLogEntity>,
              measurements: List<BodyMeasurementEntity>, days: List<HabitDay>,
              confirmations: List<EnergyConfirmation>, sports: SportsData,
              settings: EffectsSettings, analysisFloor: LocalDate? = null): RecompositionReport {
        require(range in listOf(14, 30, 90))
        val start = maxOf(analysisFloor ?: LocalDate.MIN, today.minusDays(range - 1L),
            goalChanged?.let { ReductionPhaseSupport.date(it) }?.takeIf { it <= today } ?: today.minusDays(range - 1L))
        fun inside(raw: String) = ReductionPhaseSupport.date(raw)?.let { it in start..today } == true
        val weight = EffectsSupport.weightPoints(weights, measurements)
            .filter { inside(it.date) }.sortedBy { it.date }
        val first = weight.filter { it.date <= start.plusDays(6).toString() }
        val last = weight.filter { it.date >= today.minusDays(6).toString() }
        val compareWeight = first.size >= 2 && last.size >= 2 && first.last().date < last.first().date &&
            first.last().date < today.minusDays(6).toString()
        val circumferences = ReductionPhaseSupport.summarize(DietHistoryPeriod(start, today, "Rekompozycja"), weights, measurements)
        val approved = days.distinctBy { it.date }.filter { inside(it.date) && it.date < today.toString() && it.meals.isNotEmpty() &&
            WeeklyEnergySupport.isFoodConfirmed(it, confirmations.firstOrNull { c -> c.date == it.date }) }
        val sleep = sports.daily.filter { inside(it.date) && it.sleepMinutes?.let { n -> n in 1L..1440L } == true }
            .groupBy { it.date }.map { (_, rows) -> rows.maxBy { it.readAt } }
        val manualSleep = settings.wellbeing.filter { inside(it.date) && it.sleepHours?.let { n -> n > 0.0 && n <= 24 } == true && sleep.none { d -> d.date == it.date } }
        val sleepValues = sleep.mapNotNull { it.sleepMinutes?.div(60.0) } + manualSleep.mapNotNull { it.sleepHours }
        val recovery = sports.recovery.filter { inside(it.date) && it.energy in 1..5 && it.fatigue in 1..5 }.distinctBy { it.date }
        val strength = GoalReviewSupport.lifts(sports.sets, start, today)
            .filter { it.change.previous.value > 0.0 && it.change.current.value > 0.0 }
        return RecompositionReport(start, today, first.takeIf { compareWeight }?.map { it.kg }?.average(),
            last.takeIf { compareWeight }?.map { it.kg }?.average(), weight.size, circumferences.waist, circumferences.hips, strength,
            approved.size, approved.count { !it.nutritionComplete },
            approved.takeIf { it.isNotEmpty() }?.map { it.calories.toDouble() }?.average(),
            approved.takeIf { it.isNotEmpty() }?.map { it.protein.toDouble() }?.average(),
            sleepValues.takeIf { it.isNotEmpty() }?.average(), sleepValues.size, sleep.count { it.sleepEstimated },
            recovery.takeIf { it.isNotEmpty() }?.map { it.energy.toDouble() }?.average(),
            recovery.takeIf { it.isNotEmpty() }?.map { it.fatigue.toDouble() }?.average(), recovery.size,
            sports.sets.filter { inside(it.date) && it.reps in 1..1000 && it.kg in 0.0..2000.0 }.distinctBy { it.date }.size)
    }
}
