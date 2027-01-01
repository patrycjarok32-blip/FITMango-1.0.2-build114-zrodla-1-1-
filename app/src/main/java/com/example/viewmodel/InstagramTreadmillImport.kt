package com.example.viewmodel

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.*
import java.net.URI
import java.text.Normalizer
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Imports only explicit treadmill instructions (not video or inferred movement). */
internal object InstagramTreadmillImport {
    const val marker = "FITMango • Schemat bieżni"
    const val maxMinutes = 180
    const val maxText = 20000

    data class Range(val low: Double, val high: Double) {
        private fun format(value: Double): String =
            if (value == value.toInt().toDouble()) value.toInt().toString()
            else value.toString().replace('.', ',')
        val text: String get() = if (low == high) format(low) else "${format(low)}–${format(high)}"
    }
    data class Stage(val from: Int, val to: Int, val incline: Range, val speed: Range) {
        val minutes get() = to - from + 1
        fun line() = "Minuty $from–$to | Nachylenie: ${incline.text}% | Prędkość: ${speed.text} km/h"
    }
    data class Result(val stages: List<Stage>, val durationHint: Int?, val issues: List<String>) {
        fun problems(expected: Int?): List<String> = buildList {
            addAll(issues)
            if (expected == null || expected !in 1..maxMinutes) add("Podaj łączny czas schematu (1–$maxMinutes min).")
            else {
                if (durationHint != null && expected != durationHint) add("Czas różni się od odczytanego nagłówka. Popraw tekst źródłowy lub czas.")
                if (stages.lastOrNull()?.to != expected) add("Ostatni etap nie kończy się w podanym czasie.")
            }
        }.distinct()
    }
    data class Scheme(val stages: List<Stage>, val minutes: Int, val source: String?) {
        val description: String get() = buildString {
            append(marker)
            append("\nCzas: $minutes min")
            stages.forEach { append("\n").append(it.line()) }
            source?.let { append("\nŹródło: ").append(it) }
        }
        /** Lower end of source ranges, never exceeding the chosen cap. Gentle first/last
         * intervals; device remains under the user's manual control. */
        fun timerPlan(cap: Int, speedCap: Double = 4.5): PostStrengthTreadmill.Plan {
            val limit = cap.coerceIn(0, 12)
            val speedLimit = speedCap.takeIf { it.isFinite() && it in 0.5..12.0 } ?: 4.5
            return PostStrengthTreadmill.Plan(PostStrengthTreadmill.Variant.EASY, stages.mapIndexed { index, stage ->
                val edge = index == 0 || index == stages.lastIndex
                val incline = minOf(stage.incline.low, limit.toDouble(), if (edge) 1.0 else 12.0).toInt()
                val speed = minOf(stage.speed.low, speedLimit, if (edge) 3.0 else 12.0)
                PostStrengthTreadmill.Stage("Minuty ${stage.from}–${stage.to}", stage.minutes,
                    "Źródło: ${stage.speed.text} km/h • ${stage.incline.text}%. Ustaw ręcznie; możesz zwolnić, zmniejszyć nachylenie lub przerwać.",
                    Range(speed, speed).text, "$incline%")
            }, "Schemat z rolki; licznik nie steruje bieżnią ani nie mierzy wysiłku.")
        }
    }

    private fun norm(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ł', 'l')
    private val header = Regex("""\b(?:minuty|minut|min\.?|minutes?)\s*(\d{1,3})\s*[-–—−]\s*(\d{1,3})\b""")
    private val duration = Regex("""\b(\d{1,3})\s*[-–—]?\s*(?:minutow(?:y|a|e)|minute)\b|\b(?:czas|duration)\s*:\s*(\d{1,3})\s*min\b""")
    private val number = """(\d{1,2}(?:[.,]\d{1,2})?)"""
    private val incline = Regex("""(?:nachylenie|incline|gradient)\s*:?\s*$number(?:\s*[-–—−]\s*$number)?\s*%""")
    private val speed = Regex("""(?:predkosc|speed)\s*:?\s*$number(?:\s*[-–—−]\s*$number)?\s*km\s*/\s*h\b""")
    private fun MatchResult.range(): Range? {
        val low = groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val high = groupValues[2].takeIf { it.isNotEmpty() }?.replace(',', '.')?.toDoubleOrNull() ?: low
        return Range(low, high)
    }
    fun parse(raw: String): Result {
        if (raw.length > maxText) return Result(emptyList(), null, listOf("Tekst jest za długi. Wybierz tylko opis treningu."))
        val text = norm(raw)
        val issues = mutableListOf<String>()
        val hours = duration.findAll(text).mapNotNull {
            it.groupValues[1].ifEmpty { it.groupValues[2] }.toIntOrNull()
        }.distinct().toList()
        if (hours.size > 1) issues.add("Nagłówki podają różne czasy treningu.")
        val blocks = mutableMapOf<Pair<Int, Int>, MutableList<Pair<List<Range>, List<Range>>>>()
        // Screenshots are independent; never bind a value in a different screenshot
        // to the preceding incomplete heading. Merge by the exact minute interval.
        text.split(Regex("(?m)^\\s*---\\s*$")).forEach { piece ->
            val heads = header.findAll(piece).toList()
            heads.forEachIndexed { index, head ->
                val a = head.groupValues[1].toInt()
                val b = head.groupValues[2].toInt()
                if (a !in 1..maxMinutes || b !in a..maxMinutes) {
                    issues.add("Nieprawidłowy zakres minut $a–$b.")
                } else {
                    // Only accept explicit labels and units, not unlabeled numbers in a reel.
                    val body = piece.substring(head.range.last + 1, heads.getOrNull(index + 1)?.range?.first ?: piece.length)
                    blocks.getOrPut(a to b) { mutableListOf() }.add(
                        incline.findAll(body).mapNotNull { it.range() }.toList() to
                            speed.findAll(body).mapNotNull { it.range() }.toList()
                    )
                }
            }
        }
        if (blocks.isEmpty()) issues.add("Nie znaleziono etapów. Wklej opis z minutami, nachyleniem (%) i prędkością (km/h).")
        if (blocks.size > 20) issues.add("Maksymalnie 20 etapów.")
        val stages = blocks.toSortedMap(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
            .mapNotNull { (bounds, observations) ->
                val (a, b) = bounds
                val slopes = observations.flatMap { it.first }.distinct()
                val speeds = observations.flatMap { it.second }.distinct()
                val slope = slopes.singleOrNull()
                val pace = speeds.singleOrNull()
                if (slope == null || pace == null) {
                    issues.add("Minuty $a–$b: brakujące lub sprzeczne wartości. Popraw tekst.")
                    null
                } else if (slope.low !in 0.0..12.0 || slope.high !in slope.low..12.0 ||
                    pace.low !in 0.5..12.0 || pace.high !in pace.low..12.0) {
                    issues.add("Minuty $a–$b: sprawdź zakres (0–12%, 0,5–12 km/h).")
                    null
                } else Stage(a, b, slope, pace)
            }
        var next = 1
        stages.forEach { stage ->
            if (stage.from != next) issues.add("Oczekiwano minuty $next, znaleziono ${stage.from}. Luka lub nakładające się etapy.")
            next = stage.to + 1
        }
        return Result(stages, hours.singleOrNull(), issues.distinct())
    }
    fun sourceLink(raw: String): String? = runCatching {
        val uri = URI(extractSharedRecipeUrlOrNull(raw) ?: raw.trim())
        val host = uri.host?.lowercase(Locale.ROOT)
        require(uri.scheme == "https" && host in setOf("instagram.com", "www.instagram.com") &&
            uri.userInfo == null && uri.port == -1 && uri.path.matches(Regex("/(?:reel|reels|p)/[A-Za-z0-9_-]{1,100}/?")))
        "https://www.instagram.com${uri.path.trimEnd('/')}/"
    }.getOrNull()

    fun scheme(result: Result, expected: Int?, source: String): Scheme? {
        if (result.problems(expected).isNotEmpty()) return null
        val link = if (source.isBlank()) null else sourceLink(source) ?: return null
        return Scheme(result.stages, expected ?: return null, link).takeIf { it.description.length <= 1000 }
    }

    fun fromPlan(plan: SportPlan): Scheme? {
        if (plan.rest || plan.category != "Cardio" || !plan.description.startsWith("$marker\n")) return null
        val source = plan.description.lineSequence().firstOrNull { it.startsWith("Źródło: ") }
            ?.removePrefix("Źródło: ").orEmpty()
        return scheme(parse(plan.description), plan.targetMinutes, source)
    }

    suspend fun readScreenshots(context: Context, uris: List<Uri>): String = withTimeout(60_000) {
        require(uris.size in 1..6) { "Wybierz 1–6 zrzutów jednego schematu." }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            uris.distinct().map { uri ->
                val image = withContext(Dispatchers.IO) { RecipeImageExtractor.boundedImage(context, uri) }
                suspendCancellableCoroutine<String> { c ->
                    recognizer.process(image).addOnSuccessListener { result ->
                        // ML Kit groups each caption line spatially. Sort top-to-bottom
                        // because screenshot order can overlap and blocks are often separate.
                        val lines = result.textBlocks.flatMap { it.lines }.sortedWith(
                            compareBy({ it.boundingBox?.top ?: Int.MAX_VALUE }, { it.boundingBox?.left ?: Int.MAX_VALUE }))
                        if (c.isActive) c.resume(lines.joinToString("\n") { it.text })
                    }.addOnFailureListener { if (c.isActive) c.resumeWithException(it) }
                        .addOnCanceledListener { if (c.isActive) c.cancel() }
                }
            }.joinToString("\n---\n").also {
                require(it.isNotBlank() && it.length <= maxText) { "Nie odczytano tekstu lub zrzuty są zbyt obszerne." }
            }
        } finally { recognizer.close() }
    }
}
