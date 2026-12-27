package com.example.viewmodel

import java.time.LocalDate
import java.time.ZoneId

/** Pure calculations: never write Health Connect data or estimate calories from a video title. */
object WorkoutInsights {
    data class Summary(val sessions: Int, val minutes: Long, val sets: Int,
        val volumeKg: Double, val videoMinutes: Int, val bestKg: Map<String, Double>,
        val badges: List<String>)
    fun summary(sports: SportsData, sessions: List<WorkoutSession>,
        challenges: List<VideoChallenge>): Summary {
        val finished = sessions.filter { it.ended > 0 }
        val entries = finished.flatMap { it.entries.filter { entry -> entry.done } }
        val videos = challenges.flatMap { it.workouts }.filter { it.completedAt > 0 }
        val allSets = sports.sets
        val best = allSets.groupBy { it.exercise }.mapValues { (_, sets) -> sets.maxOf { it.kg } }
        val count = finished.size + videos.size
        val badges = buildList {
            if (count >= 1) add("🥉 Pierwszy trening")
            if (count >= 5) add("🔥 5 treningów")
            if (count >= 10) add("🏅 10 treningów")
            if (count >= 30) add("🏆 30 treningów")
            if (finished.any { it.entries.count { e -> e.done } >= 10 }) add("💪 10 serii w sesji")
            if (challenges.any { it.workouts.isNotEmpty() && it.workouts.all { w -> w.completedAt > 0 } })
                add("🌟 Ukończone wyzwanie")
        }
        return Summary(count, finished.sumOf { WorkoutSessionStore.activeDurationMillis(it) / 60000L },
            entries.size, WorkoutCompletionSupport.volume(entries) ?: 0.0, videos.sumOf { it.minutes }, best, badges)
    }
    fun previousKg(sets: List<SportSet>, exercise: String): Double? =
        sets.filter { it.exercise.equals(exercise, true) && it.kg > 0 }
            .maxByOrNull { it.time }?.kg
    fun suggestKg(sets: List<SportSet>, exercise: String, targetReps: Int): Double? {
        val previous = sets.filter { it.exercise.equals(exercise, true) }.sortedByDescending { it.time }.take(3)
        if (previous.size < 2 || previous.any { it.reps < targetReps } || previous.any { it.kg <= 0 }) return null
        val last = previous.first().kg
        return if (last >= 20) last + 2.5 else last + 1.0
    }
    data class CoachAdvice(val recommendation: String, val weightKg: Double?,
        val reasons: List<String>, val dataAvailable: Boolean)
    fun coachAdvice(sports: SportsData, exercise: String, targetReps: Int,
        today: LocalDate = LocalDate.now()): CoachAdvice {
        val reasons = mutableListOf<String>()
        val readiness = SportRecoveryAssessment.estimate(sports, today)
        reasons.add(readiness.sleepEvidence)
        val last = sports.sets.filter { it.exercise.equals(exercise, true) }
            .maxByOrNull { it.time }
        val previous = last?.kg?.takeIf { it > 0 }
        val recentTraining = CompletedSportFacts.rows(sports, emptyList(), today.minusDays(2), today)
            .filter { it.kind == CompletedSportKind.STRENGTH }.map { it.date }.distinct().size
        if (recentTraining >= 2) reasons.add("Trening siłowy w kilku dniach ostatniego okresu")
        if (readiness.level == SportRecoveryAssessment.Level.CAUTION) return CoachAdvice("Regeneracja: rozważ mniejszy ciężar lub lżejszą sesję.",
            previous?.let { kotlin.math.round(it * 0.9 * 2) / 2 }, reasons, true)
        if (recentTraining >= 2) return CoachAdvice("Duża częstotliwość aktywności: zachowaj ciężar.",
            previous, reasons, true)
        val suggested = suggestKg(sports.sets, exercise, targetReps)
        if (suggested != null) return CoachAdvice(
            "Możliwa progresja przy prawidłowej technice i zapasie powtórzeń.",
            suggested, reasons + "Ostatnie serie osiągały cel powtórzeń", true)
        return CoachAdvice("Utrzymaj dotychczasowy ciężar; zwiększaj dopiero po stabilnych seriach.",
            previous, reasons, readiness.level != SportRecoveryAssessment.Level.LIMITED || previous != null)
    }
    data class CalendarDay(val date: LocalDate, val strengthPlanned: Int, val strengthDone: Int,
        val videosDone: Int, val videosPlanned: Int, val recovery: Boolean)
    fun calendar(start: LocalDate, sports: SportsData, sessions: List<WorkoutSession>,
        challenges: List<VideoChallenge>): List<CalendarDay> = (0..6).map { offset ->
        val date = start.plusDays(offset.toLong())
        val dateString = date.toString()
        val video = challenges.flatMap { it.workouts }.filter { w ->
            w.completedAt > 0 && java.time.Instant.ofEpochMilli(w.completedAt)
                .atZone(ZoneId.systemDefault()).toLocalDate() == date
        }
        val plannedVideos = challenges.sumOf { challenge ->
            val startDay = runCatching { LocalDate.parse(challenge.startedOn) }.getOrNull()
            if (startDay == null) 0 else challenge.workouts.count { workout ->
                startDay.plusDays((workout.day - 1).toLong()) == date
            }
        }
        CalendarDay(date, sports.plans.count { it.date == dateString && !it.rest },
            sessions.count { it.date == dateString && it.ended > 0 },
            video.size, plannedVideos, sports.plans.any { it.date == dateString && it.rest })
    }
}
