package com.example.sleep

import com.example.viewmodel.ActivityDay
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Read-only, local guidance. A sleep date is the wake date. Comparing only
 * measured nights with a usable recorded session start avoids guessing either
 * the day of exercise or sleep onset from the reported number of minutes.
 */
object MangoSleepInsightsSupport {
    private val trainingWindow = Duration.ofHours(24)
    private val lateWindow = Duration.ofHours(3)
    private val dayLength = Duration.ofHours(24)
    private const val MIN_GROUP = 3

    data class Group(
        val nights: Int,
        val averageMinutes: Int?,
        val startsWithinPlan: Int?,
        val endsWithinPlan: Int?
    ) {
        fun description(): String {
            val mean = averageMinutes?.let { " • średnio " + MangoSleepInsightsSupport.minutes(it) } ?: ""
            val regular = if (startsWithinPlan != null && endsWithinPlan != null)
                " • blisko planu: początek $startsWithinPlan/$nights, koniec $endsWithinPlan/$nights"
            else ""
            return "$nights nocy$mean$regular"
        }
    }
    data class Report(
        val observedNights: Int,
        val measuredTimedNights: Int,
        val withTraining: Group,
        val withoutRecord: Group,
        val comparisonReady: Boolean,
        val eveningTip: String,
        val legacy: MangoSleepSupport.Trends
    ) {
        fun coverageText() =
            "Ostatnie 14 dni • zapisane noce: $observedNights/14 • z godzinami sesji i bez szacowanej długości: $measuredTimedNights/14."
    }

    private data class Night(val row: ActivityDay, val day: LocalDate, val start: Instant, val end: Instant)
    private data class Training(val start: Instant, val end: Instant)

    fun report(
        data: SportsData,
        today: LocalDate,
        workouts: List<WorkoutSession>,
        settings: MangoSleepSettings,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Report {
        val first = today.minusDays(13)
        val rows = data.daily.asSequence().filter {
            it.date >= first.toString() && it.date <= today.toString() &&
                (it.sleepMinutes ?: 0L) in 1L..1440L && it.readAt in 0L..now.toEpochMilli() &&
                runCatching { LocalDate.parse(it.date) <= now.atZone(zone).toLocalDate() }.getOrDefault(false)
        }.sortedByDescending { it.readAt }.distinctBy { it.date }.toList()
        val nights = rows.mapNotNull { row -> timedNight(row, now, zone) }
        val records = data.history.mapNotNull { validImportedTraining(it, now) }
            .filter { it.end >= first.minusDays(2).atStartOfDay(zone).toInstant() }
            .distinctBy { it.start to it.end }
        val bed = MangoSleepSupport.parseTime(settings.bedtime)
        val wake = MangoSleepSupport.parseTime(settings.wakeTime)
        val (training, other) = nights.partition { night ->
            records.any { record -> record.end <= night.start && record.end >= night.start.minus(trainingWindow) }
        }
        // Don't publish group averages or plan adherence when a tiny sample
        // on either side would look like a reliable comparative result.
        val ready = training.size >= MIN_GROUP && other.size >= MIN_GROUP
        fun group(n: List<Night>) = Group(
            nights = n.size,
            averageMinutes = if (ready) n.mapNotNull { it.row.sleepMinutes }.average().roundToInt() else null,
            startsWithinPlan = if (ready && bed != null)
                n.count { MangoSleepSupport.near(it.start.atZone(zone).toLocalTime(), bed) } else null,
            endsWithinPlan = if (ready && wake != null)
                n.count { MangoSleepSupport.near(it.end.atZone(zone).toLocalTime(), wake) } else null
        )
        return Report(rows.size, nights.size, group(training), group(other), ready,
            eveningTip(nights, records, today, settings, now, zone),
            // Keep the existing comparison of late movement records separate;
            // it may additionally include actual completed app workouts.
            MangoSleepSupport.trends(data, today, workouts, settings, now, zone))
    }

    private fun timedNight(row: ActivityDay, now: Instant, zone: ZoneId): Night? {
        if (row.sleepEstimated) return null
        val day = runCatching { LocalDate.parse(row.date) }.getOrNull() ?: return null
        val start = row.sleepStartMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: return null
        val end = row.sleepEndMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: return null
        if (end <= start || end > now || end.atZone(zone).toLocalDate() != day ||
            Duration.between(start, end) > dayLength ||
            (row.sleepMinutes ?: 0L) > Duration.between(start, end).toMinutes() + 1L) return null
        return Night(row, day, start, end)
    }

    private fun validImportedTraining(s: SportSession, now: Instant): Training? {
        // Current history is imported from Health Connect or explicitly manual.
        // Never match a plan, a local journal entry or a manual activity as watch proof.
        if (s.id.startsWith("manual|") || s.source.isBlank() || s.source.equals("Wpis ręczny", true)) return null
        val start = runCatching { Instant.parse(s.start) }.getOrNull() ?: return null
        val end = runCatching { Instant.parse(s.end) }.getOrNull() ?: return null
        if (end <= start || end > now) return null
        return Training(start, end)
    }

    private fun eveningTip(nights: List<Night>, records: List<Training>, today: LocalDate,
                           settings: MangoSleepSettings, now: Instant, zone: ZoneId): String {
        val bed = MangoSleepSupport.parseTime(settings.bedtime)
        val localNow = now.atZone(zone)
        if (bed != null) {
            // Choose the applicable plan near tonight, including bedtimes past
            // midnight and a plan whose hour passed within the last three hours.
            val localDay = localNow.toLocalDate()
            val choices = listOf(localDay.minusDays(1), localDay, localDay.plusDays(1))
                .map { it.atTime(bed).atZone(zone).toInstant() }
            val nextBed = choices.filter { it >= now.minus(lateWindow) }.minOrNull()
            val latest = records.maxByOrNull { it.end }
            if (latest != null && nextBed != null &&
                latest.end >= nextBed.minus(lateWindow) && latest.end <= nextBed.plus(lateWindow) &&
                latest.end >= now.minus(lateWindow)) {
                val hhmm = latest.end.atZone(zone).toLocalTime().withSecond(0).withNano(0)
                return "Trening zapisany do $hhmm, blisko planu snu. Wybierz dziś spokojne wyciszenie."
            }
        }
        val recent = nights.filter { it.day >= today.minusDays(6) }
        val before = nights.filter { it.day < today.minusDays(6) }
        if (recent.size >= MIN_GROUP && bed != null) {
            val close = recent.count { MangoSleepSupport.near(it.start.atZone(zone).toLocalTime(), bed) }
            if (close * 2 < recent.size)
                return "Tylko $close z ${recent.size} początków sesji snu było blisko planu. Dziś zacznij rytuał około ${MangoSleepSupport.reminderTime(settings)}."
            if (before.size >= MIN_GROUP) {
                val delta = (before.mapNotNull { it.row.sleepMinutes }.average() -
                    recent.mapNotNull { it.row.sleepMinutes }.average()).roundToInt()
                if (delta >= 30)
                    return "Zapisany sen był ostatnio średnio o $delta min krótszy niż w poprzednim tygodniu. Zostaw dziś czas na wyciszenie."
            }
            return "W $close z ${recent.size} ostatnich odczytów początek sesji był blisko planu. Możesz utrzymać swój wieczorny rytuał."
        }
        return "Za mało pełnych odczytów godzin snu, by dopasować wskazówkę. Możesz skorzystać z wieczornego wyciszenia."
    }

    private fun minutes(value: Int): String = "${value / 60} h ${value % 60} min"
}
