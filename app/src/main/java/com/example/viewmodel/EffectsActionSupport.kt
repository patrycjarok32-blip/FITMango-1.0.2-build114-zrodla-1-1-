package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import com.example.data.MealPlanEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.UserProfileEntity
import com.example.data.WeightLogEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Observed, read-only evidence. The current and historical windows never include a diet break.
 * A near-stable weight is not a measurement of fat mass or metabolism. */
internal object EffectsActionSupport {
    enum class Finding { PAUSED, NEW_STAGE, INSUFFICIENT, POSSIBLE_RECOMPOSITION, NO_VISIBLE_CHANGE, WEIGHT_DOWN, OTHER_TREND }
    data class CycleMatch(val count: Int, val fromDay: Int, val throughDay: Int, val changeKg: Double)
    data class Window(
        val from: LocalDate, val through: LocalDate, val calendarDays: Int,
        val approvedDays: Int, val preciseDays: Int, val missingFoodDays: Int, val unapprovedDays: Int,
        val estimatedDays: Int, val estimatedPortions: List<LocalDate>, val possibleOverlaps: List<LocalDate>,
        val meanKcal: Double?, val preciseMeanKcal: Double?, val meanProtein: Double?, val savedGoal: Int?,
        val weightDays: Int, val firstMean: Double?, val lastMean: Double?, val trendKgWeek: Double?,
        val waist: GoalChange?, val lifts: List<GoalLift>,
        val firstSteps: Double?, val lastSteps: Double?, val firstStepsDays: Int, val lastStepsDays: Int,
        val sleepDays: Int, val recentSleepHours: Double?, val shortSleepNights: Int,
        val strengthSessions: Int, val totalSessions: Int, val cycle: CycleMatch?,
        val tdee: Int?,
    ) {
        val weightChange: Double? get() = if (firstMean != null && lastMean != null) lastMean - firstMean else null
        val sufficientDiary: Boolean get() = calendarDays >= 21 && preciseDays >= ceil(calendarDays * .85).toInt()
        val meanGoalDifference: Double? get() = if (meanKcal != null && savedGoal != null) meanKcal - savedGoal else null
        val higherLifts: Int get() = lifts.count { it.change.delta > 0 }
        val lowerLifts: Int get() = lifts.count { it.change.delta < 0 }
        val stepChange: Double? get() = if (calendarDays >= 14 && firstStepsDays >= 4 && lastStepsDays >= 4 && firstSteps != null && lastSteps != null)
            lastSteps - firstSteps else null
    }
    data class Result(val finding: Finding, val action: String, val evidence: String,
        val current: Window?, val prior: Window?, val recoveryReason: String?)

    fun build(today: LocalDate, weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>,
              diary: List<HabitDay>, confirmations: List<EnergyConfirmation>, profile: UserProfileEntity?,
              sports: SportsData, workouts: List<WorkoutSession>, settings: EffectsSettings,
              breaks: List<DietBreak>, phases: List<ReductionPhase>,
              energy: List<DailyEnergy> = emptyList(), meals: List<MealPlanEntity> = emptyList(),
              ingredients: List<RecipeIngredientEntity> = emptyList(),
              now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Result {
        if (breaks.any { today in it }) return Result(Finding.PAUSED, "Przerwa od diety",
            "Nie oceniamy teraz efektów ani nie wymagamy zatwierdzania dni.", null, null, null)
        val end = today.minusDays(1)
        val points = EffectsSupport.weightPoints(weights, measurements)
        val approvalByDate = confirmations.associateBy { it.date }
        val diaryByDate = diary.distinctBy { it.date }.associateBy { it.date }

        // Actual dated targets in saved diary snapshots take precedence over the current
        // target when finding earlier comparable periods. A change starts a new window.
        fun stageFloor(until: LocalDate, currentStage: Boolean): LocalDate {
            val known = listOfNotNull(
                breaks.filter { it.through <= until }.maxOfOrNull { it.resumes },
                phases.filter { it.start <= (if (currentStage) today else until) }.maxOfOrNull { it.start },
                settings.goalChanged?.let(::date)?.takeIf { it <= (if (currentStage) today else until) },
                settings.lastAdjustment?.let(::date)?.takeIf { it <= (if (currentStage) today else until) },
            ).maxOrNull() ?: LocalDate.MIN
            val first = maxOf(until.minusDays(27), known)
            val datedGoals = diary.filter { date(it.date)?.let { d -> d in first..until } == true && it.targetCalories > 0 && it.meals.isNotEmpty() }
                .distinctBy { it.date }.sortedBy { it.date }
            val latestGoal = datedGoals.lastOrNull()?.targetCalories
            val latestChange = if (latestGoal == null) null else datedGoals.lastOrNull { it.targetCalories != latestGoal }?.let {
                // The exact date of the change between two different target snapshots is unknown.
                datedGoals.firstOrNull { newer -> newer.date > it.date && newer.targetCalories == latestGoal }?.date?.let(::date)
            }
            return maxOf(first, latestChange ?: LocalDate.MIN)
        }

        fun window(from: LocalDate, through: LocalDate): Window? {
            if (through < from) return null
            val dates = (0L..ChronoUnit.DAYS.between(from, through)).map(from::plusDays)
            // Defensive guard: callers must never combine a break with a live window.
            if (dates.any { d -> breaks.any { d in it } }) return null
            val range = from..through
            val logged = dates.mapNotNull { diaryByDate[it.toString()]?.takeIf { day -> day.meals.isNotEmpty() } }
            val approved = logged.filter { WeeklyEnergySupport.isFoodConfirmed(it, approvalByDate[it.date]) }
            val audit = PlateauAuditSupport.analyze(from, through, today, diary, energy, confirmations, sports.history, meals, ingredients, zone)
            val estimatedPortions = audit.estimatedPortionDates.map { it.toString() }.toSet()
            val precise = approved.filter { it.nutritionComplete && it.calories > 0 && it.date !in estimatedPortions }
            val validWeights = points.mapNotNull { p -> date(p.date)?.takeIf { it in range && p.kg in 30.0..400.0 }
                ?.let { GoalMeasure(it, p.kg) } }.distinctBy { it.date }.sortedBy { it.date }
            val first = validWeights.filter { it.date <= from.plusDays(6) }
            val last = validWeights.filter { it.date >= through.minusDays(6) }
            val comparable = dates.size >= 21 && validWeights.size >= 6 && first.size >= 2 && last.size >= 2 &&
                first.last().date < last.first().date &&
                ChronoUnit.DAYS.between(first.first().date, last.last().date) >= 14
            val a = first.takeIf { comparable }?.map { it.value }?.average()
            val b = last.takeIf { comparable }?.map { it.value }?.average()
            val slope = if (comparable) EffectsSupport.trend(validWeights.map { WeightPoint(it.date.toString(), it.value) }) else null
            val waistRows = measurements.mapNotNull { m ->
                date(m.date)?.takeIf { it in range && m.waistCm in 30f..250f }?.let { it to m }
            }.groupBy({ it.first }, { it.second }).map { (d, rows) ->
                GoalMeasure(d, rows.maxWith(compareBy<BodyMeasurementEntity> { it.timestamp }.thenBy { it.id }).waistCm.toDouble())
            }.sortedBy { it.date }
            val waist = if (waistRows.size >= 2 && waistRows.last().date >= waistRows.first().date.plusDays(14) &&
                waistRows.first().date <= from.plusDays(6) && waistRows.last().date >= through.minusDays(6))
                GoalChange(waistRows.first(), waistRows.last()) else null
            val daily = sports.daily.filter { date(it.date)?.let { d -> d in range } == true }
                .groupBy { it.date }.map { (_, rows) -> rows.maxBy { it.readAt } }
            val firstSteps = daily.filter { it.date <= from.plusDays(6).toString() }.mapNotNull { it.steps?.takeIf { n -> n >= 0 } }
            val lastSteps = daily.filter { it.date >= through.minusDays(6).toString() }.mapNotNull { it.steps?.takeIf { n -> n >= 0 } }
            val sleep = daily.filter { it.date >= through.minusDays(6).toString() && !it.sleepEstimated }
                .mapNotNull { it.sleepMinutes?.takeIf { n -> n in 1L..1440L } }
            val recentSleep = sleep.takeIf { it.isNotEmpty() }?.average()?.div(60.0)
            val lifts = GoalReviewSupport.lifts(sports.sets, from, through).filter {
                it.change.previous.value > 0 && it.change.current.value > 0 && it.change.current.date >= through.minusDays(13)
            }
            val sessions = CompletedSportFacts.rows(sports, workouts, from, through, zone, now)
            val cycleFloor = listOfNotNull(
                breaks.filter { it.through < through }.maxOfOrNull { it.resumes },
                phases.filter { it.start <= through }.maxOfOrNull { it.start },
                settings.goalChanged?.let(::date)?.takeIf { it <= through },
                settings.lastAdjustment?.let(::date)?.takeIf { it <= through },
            ).maxOrNull() ?: LocalDate.MIN
            val cycle = cycleMatch(points, settings.cycleStarts, through, breaks, cycleFloor)
            val mean = approved.filter { it.calories > 0 }.map { it.calories.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val preciseMean = precise.map { it.calories.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val meanProtein = precise.map { it.protein.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            // 21–28 completed days, enough distinct weights across the window and >=85%
            // complete approved intake. This is a rough energy-balance model, not measured EE.
            // Do not use kcal from the watch, nor infer a new calorie target.
            val tdee = if (a != null && b != null && slope != null && dates.size >= 21 &&
                precise.size >= ceil(dates.size * .85).toInt() &&
                precise.count { it.date <= from.plusDays(6).toString() } >= 4 &&
                precise.count { it.date >= through.minusDays(6).toString() } >= 4 && abs(slope) <= a * .01 &&
                abs((b - a)) <= a * .04) {
                val intake = precise.map { it.calories.toDouble() }.average()
                val estimate = intake - slope * 7700.0 / 7.0
                estimate.takeIf { it in 1000.0..5000.0 }?.let { (it / 50).roundToInt() * 50 }
            } else null
            return Window(from, through, dates.size, approved.size, precise.size, dates.size - logged.size,
                logged.size - approved.size, approved.size - precise.size, audit.estimatedPortionDates,
                audit.overlappingSessionsDates, mean, preciseMean, meanProtein, logged.lastOrNull()?.targetCalories?.takeIf { it > 0 },
                validWeights.size, a, b, slope, waist, lifts, firstSteps.takeIf { it.isNotEmpty() }?.average(),
                lastSteps.takeIf { it.isNotEmpty() }?.average(), firstSteps.size, lastSteps.size, sleep.size,
                recentSleep, sleep.count { it < 360L }, sessions.count { it.kind == CompletedSportKind.STRENGTH },
                sessions.size, cycle, tdee)
        }
        val current = window(stageFloor(end, true), end)
        // The previous period is labeled historical. No pooling or calculating a deficit across a pause.
        val lastBreak = breaks.filter { it.through < today }.maxByOrNull { it.through }
        val prior = lastBreak?.start?.minusDays(1)?.let { until -> window(stageFloor(until, false), until) }
        if (current == null) return Result(Finding.NEW_STAGE, "Zbieraj dane z nowego etapu",
            "Nie ma jeszcze zakończonych dni nowego etapu. Poprzednie zapisy pozostają osobno.", null, prior, null)

        val change = current.weightChange
        val waist = current.waist?.delta
        val stable = change != null && abs(change) <= .3 && current.trendKgWeek?.let { abs(it) <= .15 } == true
        val reductionOrRecomp = profile?.goal in setOf("Redukcja", "Rekompozycja")
        val possibleRecomp = stable && waist != null && waist <= -1.0 && current.higherLifts > 0 && current.lowerLifts == 0
        val noChange = stable && waist != null && abs(waist) < 1.0 && current.sufficientDiary
        val finding = when {
            current.calendarDays < 21 -> Finding.NEW_STAGE
            change == null -> Finding.INSUFFICIENT
            possibleRecomp -> Finding.POSSIBLE_RECOMPOSITION
            change < -.3 -> Finding.WEIGHT_DOWN
            noChange && reductionOrRecomp && current.cycle?.changeKg?.let { it < -.3 } != true -> Finding.NO_VISIBLE_CHANGE
            else -> Finding.OTHER_TREND
        }
        val recovery = SportRecoveryAssessment.estimate(sports, today, workouts, now, zone)
        val recoveryReason = when {
            recovery.level == SportRecoveryAssessment.Level.CAUTION -> recovery.cautionReason ?: "Ostrożność na podstawie odczytów regeneracji."
            current.shortSleepNights >= 3 -> "Krótki sen w ${current.shortSleepNights} odczytanych nocach ostatniego tygodnia."
            current.lowerLifts >= 2 && current.higherLifts == 0 -> "Spadek ciężaru przy tych samych powtórzeniach w co najmniej dwóch ćwiczeniach."
            else -> null
        }
        val stepChange = current.stepChange
        val action = when {
            recoveryReason != null -> "Priorytet: regeneracja, nie dokładaj cardio ani obciążenia."
            current.calendarDays < 21 -> "Utrzymaj uzgodniony plan i zbierz dane z 3–4 tygodni."
            !current.sufficientDiary -> "Sprawdź kompletność zapisów i porcje; nie zmieniaj celu na podstawie niepełnych danych."
            change == null -> "Porównaj ważenia z różnych poranków w pierwszym i ostatnim tygodniu."
            possibleRecomp -> "Utrzymaj plan; obwód i siła wskazują możliwą poprawę sylwetki."
            current.meanGoalDifference?.let { it >= 100.0 } == true && reductionOrRecomp ->
                "Sprawdź zapisane porcje i różnice od celu z dziennika; to nie powód do automatycznej zmiany celu."
            current.possibleOverlaps.isNotEmpty() -> "Sprawdź nakładające się zapisy aktywności; nie traktuj kalorii zegarka jako dokładnego deficytu."
            stepChange != null && stepChange <= -1500 && current.firstSteps != null && stepChange <= -current.firstSteps * .2 ->
                "Sprawdź zmianę codziennego ruchu; nie kompensuj jej dodatkowym intensywnym treningiem."
            current.cycle?.changeKg?.let { it < -.3 } == true && stable ->
                "Porównuj kolejne ważenia w odpowiadających dniach cyklu przed zmianą planu."
            finding == Finding.NO_VISIBLE_CHANGE -> "Omów zapisany okres z dietetykiem, zanim zmienisz kalorie lub trening."
            change < -.3 && reductionOrRecomp -> "Kontynuuj uzgodniony plan i obserwuj siłę, obwód oraz regenerację."
            waist == null -> "Porównaj obwód z początku i końca okresu, zanim ocenisz efekt."
            else -> "Utrzymaj plan do kolejnej oceny; sama masa nie określa tkanki tłuszczowej."
        }
        val evidence = when (finding) {
            Finding.NEW_STAGE -> "${current.calendarDays}/21–28 zakończonych dni porównywalnego etapu."
            Finding.INSUFFICIENT -> "Za mało porównywalnych ważeń do oceny trendu."
            Finding.POSSIBLE_RECOMPOSITION -> "Średnia wagi podobna, talia mniejsza i porównywalne ciężary wyższe. To nie pomiar składu ciała."
            Finding.NO_VISIBLE_CHANGE -> "Średnia wagi i obwód zbliżone mimo kompletnych zapisów. To nie dowód braku deficytu ani choroby."
            Finding.WEIGHT_DOWN -> "Średnia wagi niższa; nie wiemy, jaka część zmiany to tłuszcz."
            else -> "Wyniki nie pozwalają jednoznacznie ocenić stagnacji ani zmiany składu ciała."
        }
        return Result(finding, action, evidence, current, prior, recoveryReason)
    }

    private fun date(raw: String): LocalDate? = EffectsSupport.normalizedDate(raw)?.let(LocalDate::parse)

    /** Match the same actual days from two recorded cycles; never guess a hormonal phase. */
    private fun cycleMatch(points: List<WeightPoint>, starts: List<String>, through: LocalDate,
                           breaks: List<DietBreak>, floor: LocalDate): CycleMatch? {
        val cycles = starts.mapNotNull(::date).filter { it <= through }.distinct().sorted()
        if (cycles.size < 2) return null
        val now = cycles.last()
        val old = cycles[cycles.lastIndex - 1]
        val length = ChronoUnit.DAYS.between(old, now)
        val day = ChronoUnit.DAYS.between(now, through) + 1
        if (length !in 15L..60L || day !in 1L..length) return null
        val values = points.mapNotNull { p -> date(p.date)?.takeIf { d -> d >= floor && d <= through &&
            breaks.none { d in it } && p.kg in 30.0..400.0 }?.let { it to p.kg } }.toMap()
        val from = maxOf(1L, day - 6L)
        val match = (from..day).mapNotNull { d ->
            val a = values[old.plusDays(d - 1)] ?: return@mapNotNull null
            val b = values[now.plusDays(d - 1)] ?: return@mapNotNull null
            b - a
        }
        return if (match.size >= 2) CycleMatch(match.size, from.toInt(), day.toInt(), match.average()) else null
    }
}
