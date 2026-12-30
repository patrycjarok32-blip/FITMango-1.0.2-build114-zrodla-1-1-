package com.example.sleep

import android.content.Context
import com.example.reminders.ReminderSupport
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.*

data class MangoSleepSettings(val bedtime: String = "23:00", val wakeTime: String = "07:00",
    val reminderEnabled: Boolean = false)

enum class MangoSound(val label: String) {
    RAIN("Deszcz"), WAVES("Fale"), WIND("Wiatr"), PINK("Różowy szum"), WHITE("Biały szum"), BROWN("Brązowy szum")
}

data class MangoSoundMix(val rain: Float = .45f, val waves: Float = 0f, val wind: Float = 0f,
    val pink: Float = 0f, val white: Float = 0f, val brown: Float = 0f) {
    fun level(sound: MangoSound): Float = when (sound) {
        MangoSound.RAIN -> rain; MangoSound.WAVES -> waves; MangoSound.WIND -> wind
        MangoSound.PINK -> pink; MangoSound.WHITE -> white; MangoSound.BROWN -> brown
    }
    fun with(sound: MangoSound, value: Float): MangoSoundMix {
        val v = value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        return when (sound) {
            MangoSound.RAIN -> copy(rain = v); MangoSound.WAVES -> copy(waves = v)
            MangoSound.WIND -> copy(wind = v); MangoSound.PINK -> copy(pink = v)
            MangoSound.WHITE -> copy(white = v); MangoSound.BROWN -> copy(brown = v)
        }
    }
    fun hasSound() = MangoSound.entries.any { level(it) > 0f }
}

/** Original ambient combinations. The names describe the synthesized texture, not recordings. */
enum class MangoRelaxScene(val title: String, val detail: String, val mix: MangoSoundMix) {
    RAIN("Deszcz na szybie", "Deszcz + różowy szum", MangoSoundMix(rain = .65f, pink = .15f)),
    OCEAN("Ocean nocą", "Fale + wiatr", MangoSoundMix(rain = 0f, waves = .8f, wind = .16f)),
    FOREST("Las po deszczu", "Wiatr + deszcz", MangoSoundMix(rain = .28f, wind = .62f)),
    QUIET("Cicha noc", "Różowy szum", MangoSoundMix(rain = 0f, pink = .55f)),
    DEEP("Głęboki szum", "Brązowy szum", MangoSoundMix(rain = 0f, brown = .62f)),
    WHITE("Biały szum", "Jednolity szum", MangoSoundMix(rain = 0f, white = .48f));

    companion object {
        fun forMix(mix: MangoSoundMix): MangoRelaxScene? = entries.firstOrNull { it.mix == mix }
    }
}

data class MangoSleepPreset(val mix: MangoSoundMix = MangoSoundMix(), val timerMinutes: Int = 30,
    val fadeMinutes: Int = 3, val breathing: Boolean = false)

object MangoSleepPreferences {
    private fun prefs(context: Context) = context.getSharedPreferences("FITMangoSleep", Context.MODE_PRIVATE)
    fun read(context: Context): MangoSleepSettings = prefs(context).let { p ->
        val bedtime = p.getString("bedtime", "23:00").orEmpty()
        val wake = p.getString("wake", "07:00").orEmpty()
        MangoSleepSettings(MangoSleepSupport.parseTime(bedtime)?.toString() ?: "23:00",
            MangoSleepSupport.parseTime(wake)?.toString() ?: "07:00", p.getBoolean("reminder", false))
    }
    fun save(context: Context, settings: MangoSleepSettings) {
        require(MangoSleepSupport.parseTime(settings.bedtime) != null && MangoSleepSupport.parseTime(settings.wakeTime) != null)
        check(prefs(context).edit().putString("bedtime", settings.bedtime).putString("wake", settings.wakeTime)
            .putBoolean("reminder", settings.reminderEnabled).commit())
        if (!settings.reminderEnabled) context.getSystemService(android.app.NotificationManager::class.java).cancel(4908)
        ReminderSupport.schedule(context, cancelDisabled = true)
    }
    fun preset(context: Context): MangoSleepPreset = prefs(context).let { p ->
        var mix = MangoSoundMix()
        MangoSound.entries.forEach { sound -> mix = mix.with(sound, p.getFloat("mix_" + sound.name, mix.level(sound))) }
        val timer = p.getInt("timer", 30).takeIf { it in MangoSleepSupport.timerOptions } ?: 30
        val fade = p.getInt("fade", 3).takeIf { it in MangoSleepSupport.fadeOptions && it <= timer } ?: 0
        MangoSleepPreset(mix, timer, fade, p.getBoolean("breathing", false))
    }
    fun savePreset(context: Context, preset: MangoSleepPreset) {
        require(preset.timerMinutes in MangoSleepSupport.timerOptions && preset.fadeMinutes in MangoSleepSupport.fadeOptions &&
            preset.fadeMinutes <= preset.timerMinutes)
        val e = prefs(context).edit().putInt("timer", preset.timerMinutes).putInt("fade", preset.fadeMinutes)
            .putBoolean("breathing", preset.breathing)
        MangoSound.entries.forEach { e.putFloat("mix_" + it.name, preset.mix.level(it).takeIf { value -> value.isFinite() }?.coerceIn(0f, 1f) ?: 0f) }
        check(e.commit())
    }
}

object MangoSleepSupport {
    val timerOptions = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120)
    val fadeOptions = listOf(0, 1, 3, 5)
    fun parseTime(text: String): LocalTime? = text.takeIf { Regex("[0-2][0-9]:[0-5][0-9]").matches(it) }
        ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

    /** One slot keyed by the intended bedtime date, including bedtimes after midnight.
     * Zone-aware arithmetic handles time changes; never deliver a stale missed reminder. */
    fun windDownSlot(settings: MangoSleepSettings, now: ZonedDateTime): String? {
        if (!settings.reminderEnabled) return null
        val bed = parseTime(settings.bedtime) ?: return null
        val thisDay = now.toLocalDate().atTime(bed).atZone(now.zone)
        val nextDay = now.toLocalDate().plusDays(1).atTime(bed).atZone(now.zone)
        val start = listOf(thisDay, nextDay).firstOrNull {
            now.toInstant() >= it.minusMinutes(60).toInstant() && now.toInstant() < it.toInstant()
        } ?: return null
        return start.toLocalDate().toString()
    }

    fun reminderTime(settings: MangoSleepSettings): String =
        parseTime(settings.bedtime)?.minusHours(1)?.toString().orEmpty()

    internal fun near(a: LocalTime, b: LocalTime): Boolean {
        val diff = abs(a.toSecondOfDay() - b.toSecondOfDay())
        return min(diff, 86_400 - diff) <= 3600
    }
    data class Trends(val durationText: String, val regularityText: String, val trainingText: String?)
    fun trends(data: SportsData, today: LocalDate, workouts: List<WorkoutSession>, settings: MangoSleepSettings,
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Trends {
        val first = today.minusDays(13)
        val nights = data.daily.filter { it.date in first.toString()..today.toString() &&
            (it.sleepMinutes ?: 0L) in 1L..1440L && it.readAt <= now.toEpochMilli() }
            .sortedByDescending { it.readAt }.distinctBy { it.date }
        val recent = nights.filter { it.date >= today.minusDays(6).toString() }
        val previous = nights.filter { it.date < today.minusDays(6).toString() }
        fun duration(rows: List<com.example.viewmodel.ActivityDay>): String =
            (rows.mapNotNull { it.sleepMinutes }.average().roundToInt()).let { "${it / 60} h ${it % 60} min" }
        val durations = if (recent.isEmpty()) "Brak odczytanych nocy z ostatnich 7 dni."
            else "Sen: średnio ${duration(recent)} (${recent.size}/7 nocy)" +
                (if (previous.size >= 3 && recent.size >= 3) " • poprzednie 7 dni: ${duration(previous)} (${previous.size}/7)" else "") +
                (if (recent.any { it.sleepEstimated } || previous.any { it.sleepEstimated }) " • część wartości oszacowana" else "") + "."
        val timed = recent.mapNotNull { row ->
            val start = row.sleepStartMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
            val end = row.sleepEndMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
            if (end <= start || end > now || end.atZone(zone).toLocalDate().toString() != row.date) null
            else Triple(row, start, end)
        }
        val bed = parseTime(settings.bedtime)
        val wake = parseTime(settings.wakeTime)
        val regularity = if (timed.size < 3 || bed == null || wake == null)
            "Regularność: za mało odczytów czasu sesji (${timed.size}/7)."
        else {
            val closeBed = timed.count { near(it.second.atZone(zone).toLocalTime(), bed) }
            val closeWake = timed.count { near(it.third.atZone(zone).toLocalTime(), wake) }
            "Ostatnie 7 dni • w oknie ±1 h od planu: początek sesji $closeBed/${timed.size}, koniec $closeWake/${timed.size}."
        }
        // End times are observed, never inferred from duration or incomplete exercise logs.
        // A missing activity is not evidence that no activity occurred.
        val workoutEnds = data.history.filter { !it.id.startsWith("manual|") }.mapNotNull { entry ->
            runCatching {
                val start = Instant.parse(entry.start); val end = Instant.parse(entry.end)
                end.takeIf { it > start && it <= now &&
                    start.atZone(zone).toLocalDate() in first.minusDays(1)..today }
            }.getOrNull()
        } + workouts.mapNotNull { row ->
            Instant.ofEpochMilli(row.ended).takeIf { row.started > 0 && row.ended > row.started &&
                row.entries.any { e -> e.done } && it <= now &&
                it.atZone(zone).toLocalDate() in first.minusDays(1)..today }
        }
        val timedAll = nights.mapNotNull { row ->
            val start = row.sleepStartMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
            val end = row.sleepEndMillis?.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
            if (row.sleepEstimated || end <= start || end > now || end.atZone(zone).toLocalDate().toString() != row.date) null
            else row to start
        }
        val (late, other) = timedAll.partition { (_, start) ->
            workoutEnds.any { it <= start && it >= start.minusSeconds(10_800) }
        }
        val training = if (late.size >= 3 && other.size >= 3) {
            "W odczytach z 14 dni: przy zapisanej sesji ruchu do 3 h przed początkiem snu — średnio " +
                "${duration(late.map { it.first })} (${late.size} nocy); bez takiego zapisu — " +
                "${duration(other.map { it.first })} (${other.size} nocy). To współwystępowanie, nie przyczyna."
        } else null
        return Trends(durations, regularity, training)
    }

    fun formatRemaining(ms: Long): String {
        val seconds = (ms.coerceAtLeast(0) + 999L) / 1000L
        return "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
    }

    fun fadeGain(remainingMs: Long, fadeMs: Long): Float =
        if (remainingMs <= 0L) 0f else if (fadeMs <= 0L) 1f else (remainingMs.toDouble() / fadeMs).coerceIn(0.0, 1.0).toFloat()

    /** Matches the audible 4-second rise and 5-second fall; no breath hold. */
    fun breathExpansion(elapsedMs: Long): Float {
        if (elapsedMs !in 0 until 300_000L) return 0f
        val phase = elapsedMs % 9000L
        return if (phase < 4000L) phase / 4000f else (9000L - phase) / 5000f
    }

    /** Relaxed sound cues only, no holds; don't force a rhythm or use while driving. */
    fun breathCue(elapsedMs: Long): String = when {
        elapsedMs !in 0 until 300_000L -> "Oddychaj swobodnie"
        elapsedMs % 9000L < 4000L -> "Spokojny wdech"
        else -> "Swobodny wydech"
    }
}

/** Pure, reproducible, non-musical sound synthesis. No loops, recordings, melodies, network, or files. */
internal class MangoNoiseMixer(seed: Long = System.nanoTime()) {
    private val random = java.util.Random(seed)
    private var rainLow = 0.0; private var drop = 0.0
    private var seaLow = 0.0; private var seaFast = 0.0; private var windLow = 0.0
    private var pink0 = 0.0; private var pink1 = 0.0; private var pink2 = 0.0
    private var breathLow = 0.0; private var brownLow = 0.0
    private var frame = 0L
    private val gains = DoubleArray(MangoSound.entries.size)

    fun fill(target: ShortArray, mix: MangoSoundMix, fade: Float, breathing: Boolean, elapsedMs: Long) {
        val wanted = MangoSound.entries.map { mix.level(it).toDouble().coerceIn(0.0, 1.0) }
        val safeFade = fade.toDouble().coerceIn(0.0, 1.0)
        for (index in target.indices) {
            val white = random.nextDouble() * 2 - 1
            val a = random.nextDouble() * 2 - 1
            val b = random.nextDouble() * 2 - 1
            val c = random.nextDouble() * 2 - 1
            rainLow = .82 * rainLow + .18 * a
            if (random.nextDouble() < .0015) drop = .45 + random.nextDouble() * .5
            drop *= .985
            val rain = (a - rainLow) * .55 + drop * b * .35
            seaLow = .9993 * seaLow + .0007 * b
            seaFast = .95 * seaFast + .05 * b
            val swell = .50 + .40 * sin(frame / (24_000.0 * 9.5) * 2 * PI)
            val waves = ((seaLow * 12 + seaFast * 1.4) * swell).coerceIn(-1.0, 1.0)
            windLow = .997 * windLow + .003 * c
            val wind = (windLow * 7).coerceIn(-1.0, 1.0)
            pink0 = .99765 * pink0 + white * .0990460
            pink1 = .96300 * pink1 + white * .2965164
            pink2 = .57000 * pink2 + white * 1.0526913
            val pink = ((pink0 + pink1 + pink2 + white * .1848) * .13).coerceIn(-1.0, 1.0)
            brownLow = .999 * brownLow + .001 * c
            val brown = (brownLow * 15).coerceIn(-1.0, 1.0)
            var gainSum = 0.0
            for (i in gains.indices) {
                gains[i] += (wanted[i] - gains[i]) * .001
                gainSum += gains[i]
            }
            var sum = rain * gains[0] + waves * gains[1] + wind * gains[2] + pink * gains[3] + white * .35 * gains[4] + brown * gains[MangoSound.BROWN.ordinal]
            // Soft unpitched breathing guide for the first 5 minutes, audible with the screen off.
            if (breathing && elapsedMs < 300_000L) {
                breathLow = .92 * breathLow + .08 * a
                val sec = (elapsedMs + index * 1000.0 / 24_000) % 9000
                val envelope = if (sec < 4000) sec / 4000 else (9000 - sec) / 5000
                sum += breathLow * (.05 + envelope * .30)
                gainSum += .35
            }
            // Never normalize to full scale or change the system's media volume.
            val attack = min(1.0, frame / 24000.0)
            target[index] = (sum / max(1.0, gainSum) * safeFade * attack * 8500)
                .coerceIn(-8500.0, 8500.0).roundToInt().toShort()
            frame++
        }
    }
}
