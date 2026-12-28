package com.example.viewmodel

import com.example.data.UserProfileEntity
import java.time.LocalDate
import kotlin.math.abs

/** A checkpoint records a choice to observe one change, not a calorie or workout edit. */
enum class EffectsReviewStep(val instruction: String) {
    KEEP("Utrzymaj uzgodniony plan i obserwuj średnią wagi, obwód i siłę."),
    RECOVERY("Priorytet: regeneracja. Nie dokładaj cardio ani obciążenia."),
    AUDIT("Sprawdź wskazane porcje i kompletność zapisów, bez zmiany limitu."),
    MEASURE("Porównaj pomiary z tych samych warunków; nie zmieniaj celu z pojedynczego ważenia."),
    CYCLE("Porównaj ważenia z odpowiadających sobie dni cyklu."),
    ACTIVITY("Sprawdź zmianę codziennego ruchu i nakładające się zapisy aktywności; nie dokładaj intensywnego cardio."),
    DIETITIAN("Omów zapisany okres z dietetykiem przed zmianą kalorii lub treningu."),
    MAINTENANCE("Cel wagi jest blisko lub osiągnięty w średniej. Omów przejście do utrzymania zamiast dalszej redukcji.")
}
data class EffectsReviewCheckpoint(val date: String, val step: EffectsReviewStep)

internal object EffectsGoalJourneySupport {
    data class Journey(
        val target: Double?, val targetValid: Boolean, val actualMean: Double?, val trend: Double?,
        val stage: String?, val nearTarget: Boolean, val paused: Boolean,
        val step: EffectsReviewStep?, val checkpoint: EffectsReviewCheckpoint?,
        val reviewAfter: LocalDate?, val reviewReady: Boolean, val reviewStatus: String
    )

    fun validTarget(target: Double?, profile: UserProfileEntity?): Boolean {
        if (target == null) return true
        if (profile == null || profile.age < 18 || profile.heightCm !in 100f..250f ||
            !target.isFinite() || target !in 30.0..400.0) return false
        val height = profile.heightCm / 100.0
        return target / (height * height) >= 18.5
    }

    fun build(report: EffectsActionSupport.Result, settings: EffectsSettings, profile: UserProfileEntity?, today: LocalDate, audit: EffectsCalorieAuditSupport.Result? = null): Journey {
        val target = settings.targetWeightKg
        val valid = validTarget(target, profile)
        val paused = report.finding == EffectsActionSupport.Finding.PAUSED
        val w = report.current
        val mean = w?.lastMean
        val reduction = profile?.goal == "Redukcja"
        val near = !paused && valid && target != null && mean != null && reduction && mean <= target + .5
        val recovery = report.recoveryReason != null
        val currentAudit = audit?.takeIf { w != null && it.from == w.from && it.through == w.through }
        val auditConcern = currentAudit?.let { it.portionDays > 0 || (it.comparison?.difference ?: 0.0) >= 100.0 } == true
        val ready = !paused && w != null && w.calendarDays >= 21 && w.sufficientDiary &&
            w.tdee != null && w.firstMean != null && w.lastMean != null && w.waist != null
        val saved = settings.reviewCheckpoint?.takeIf { cp ->
            val date = runCatching { LocalDate.parse(cp.date) }.getOrNull()
            !paused && w != null && date != null && date >= w.from && date <= today &&
                listOfNotNull(settings.goalChanged, settings.lastAdjustment).none { it > cp.date }
        }
        val reviewAfter = saved?.let { LocalDate.parse(it.date).plusDays(28) }
        val waiting = reviewAfter != null && today < reviewAfter
        val step = when {
            paused -> null
            recovery -> EffectsReviewStep.RECOVERY
            !valid -> EffectsReviewStep.DIETITIAN
            near -> EffectsReviewStep.MAINTENANCE
            waiting && saved != null -> saved.step
            w == null || w.calendarDays < 21 -> null
            !w.sufficientDiary -> EffectsReviewStep.AUDIT
            w.weightChange == null || w.waist == null -> EffectsReviewStep.MEASURE
            report.finding == EffectsActionSupport.Finding.POSSIBLE_RECOMPOSITION -> EffectsReviewStep.KEEP
            auditConcern || (currentAudit == null && w.meanGoalDifference?.let { it >= 100.0 } == true) -> EffectsReviewStep.AUDIT
            w.possibleOverlaps.isNotEmpty() || w.stepChange?.let { it <= -1500 && w.firstSteps != null && it <= -w.firstSteps * .2 } == true -> EffectsReviewStep.ACTIVITY
            w.cycle?.changeKg?.let { it < -.3 } == true && abs(w.weightChange ?: 0.0) <= .3 -> EffectsReviewStep.CYCLE
            report.finding == EffectsActionSupport.Finding.NO_VISIBLE_CHANGE -> EffectsReviewStep.DIETITIAN
            else -> EffectsReviewStep.KEEP
        }
        val status = when {
            paused -> "Plan wstrzymany na czas Diet Break."
            recovery -> "Regeneracja ma pierwszeństwo przed kolejną oceną."
            !valid -> "Sprawdź cel z dietetykiem i aktualny wzrost w Profilu."
            near -> "Etap utrzymania do rozważenia. Bez dalszego automatycznego odchudzania."
            waiting -> "Kolejna ocena po $reviewAfter (28 dni nowych obserwacji)."
            ready -> "Zebrano dane do oceny etapu. Możesz zapisać jeden krok na kolejne 4 tygodnie."
            w == null || w.calendarDays < 21 -> "Ocena po 21–28 zakończonych dniach tego etapu."
            else -> "Ocena po uzupełnieniu porównywalnych zapisów; bez automatycznej korekty."
        }
        return Journey(target, valid, mean.takeUnless { paused || !valid }, w?.trendKgWeek.takeUnless { paused || !valid },
            profile?.goal, near, paused, step, saved?.takeIf { waiting }, reviewAfter?.takeIf { waiting },
            ready && !waiting && valid && !recovery && step != null, status)
    }
}
