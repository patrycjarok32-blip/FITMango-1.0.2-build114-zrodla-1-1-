package com.example.viewmodel

import java.time.LocalDate
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/** Source-independent text importer. Each saved draft is one explicit calendar plan,
 * never a measured workout or a video challenge. */
internal object InstagramWorkoutImport {
    const val strengthMarker = "FITMango • Schemat siłowy"
    const val timedMarker = "FITMango • Schemat czasowy"
    enum class Kind(val label: String, val category: String, val defaultTitle: String) {
        TREADMILL("Bieżnia", "Cardio", "Bieżnia – schemat z rolki"),
        STRENGTH("Siłowy", "Siłowy", "Siłowy – schemat z rolki"),
        CARDIO("Cardio", "Cardio", "Cardio – schemat z rolki"),
        MOBILITY("Mobilność", "Mobilność i stretching", "Mobilność – schemat z rolki")
    }
    data class Source(val link: String?, val error: String? = null)
    private val reelUrl = Regex("""https?://(?:www\.)?instagram\.com/(?:reel|reels|p)/[A-Za-z0-9_-]{1,100}/?""", RegexOption.IGNORE_CASE)
    fun source(raw: String, entered: String): Source {
        val found = reelUrl.findAll(raw).mapNotNull {
            InstagramTreadmillImport.sourceLink(it.value.replaceFirst(Regex("^http:", RegexOption.IGNORE_CASE), "https:"))
        }.toList()
        val manual = entered.takeIf { it.isNotBlank() }?.let(InstagramTreadmillImport::sourceLink)
        if (entered.isNotBlank() && manual == null) return Source(null, "Wpisz prawidłowy link do jednej rolki lub pozostaw pole puste.")
        // The same /reels/ and /reel/ locator can refer to the same item.
        val all = (found + listOfNotNull(manual)).map { it.replace("/reels/", "/reel/") }.distinct()
        return if (all.size > 1) Source(null, "Rozpoznano różne linki. Zaimportuj każdą rolkę osobno.")
            else Source(all.singleOrNull())
    }

    data class StrengthRow(val name: String, val sets: Int, val reps: Int, val restSeconds: Int?) {
        fun line() = "$name • $sets × $reps" + (restSeconds?.let { " • przerwa $it s" } ?: " • brak przerwy w opisie")
    }
    data class StrengthResult(val rows: List<StrengthRow>, val issues: List<String>) {
        fun problems(fallbackRest: Int?): List<String> = buildList {
            addAll(issues)
            if (rows.any { it.restSeconds == null } && (fallbackRest == null || fallbackRest !in 10..3600)) {
                add("Wybierz przerwę 10–3600 s dla ćwiczeń bez podanej przerwy.")
            }
        }
    }

    private fun norm(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ł', 'l')
    private fun nameKey(text: String) = norm(text.trim().replace(Regex("\\s+"), " "))
    private fun cleanName(text: String) = text.trim().replace(Regex("""^[•*#\-–—\s]+"""), "")
        .replace(Regex("""^\d{1,2}[.)]\s*"""), "").trim(' ', '-', '–', '—', ':', '|', '•', ',')
    private val count = Regex("""\b(\d{1,2})\s*(?:serie|serii|sets?)?\s*(?:x|×|\*|po)\s*(\d{1,3})\s*(?:powt(?:orzen|orzenia)?\.?|reps?)?\b""")
    private val rest = Regex("""\b(?:przerwa|odpoczynek|rest)\s*[:=]?\s*(\d{1,4})\s*(min(?:ut(?:y|a)?)?|s|sek(?:und(?:y|a)?)?|sec(?:onds?)?)\b""")
    private fun MatchResult.restSeconds(): Int =
        groupValues[1].toInt() * if (groupValues[2].startsWith("min")) 60 else 1

    fun strength(raw: String): StrengthResult {
        if (raw.length > InstagramTreadmillImport.maxText) return StrengthResult(emptyList(), listOf("Tekst jest za długi."))
        val issues = mutableListOf<String>()
        val byName = linkedMapOf<String, MutableList<StrengthRow>>()
        raw.split(Regex("(?m)^\\s*---\\s*$")).forEach { piece ->
            val rows = mutableListOf<StrengthRow>()
            // A rest-only line may refine the immediately preceding explicit exercise,
            // never a different screenshot or an unrelated paragraph.
            var lastExercise = -1
            var previous = ""
            piece.lineSequence().map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC) }.filter { it.isNotBlank() }.forEach { line ->
                val normalized = norm(line)
                val match = count.find(normalized)
                val restMatch = rest.find(normalized)
                if (match != null) {
                    // Name before the count or on the immediately preceding line.
                    val before = cleanName(line.substring(0, match.range.first))
                    val after = cleanName(line.substring(match.range.last + 1).substringBefore('|'))
                    val beforeValid = before.any { it.isLetter() }
                    val afterValid = after.any { it.isLetter() } && rest.find(norm(after)) == null &&
                        !norm(after).startsWith("powt") && !norm(after).startsWith("rep")
                    val name = when {
                        beforeValid -> before
                        afterValid -> after
                        else -> cleanName(previous)
                    }
                    val sets = match.groupValues[1].toInt()
                    val reps = match.groupValues[2].toInt()
                    val pause = restMatch?.restSeconds()
                    val rangePrefix = normalized.substring(0, match.range.first)
                        .contains(Regex("""\d\s*[-–—−+]\s*$"""))
                    val rangeSuffix = normalized.substring(match.range.last + 1)
                        .contains(Regex("""^\s*[-–—−+]\s*\d"""))
                    if (rangePrefix || rangeSuffix || count.findAll(normalized).count() != 1 ||
                        rest.findAll(normalized).count() > 1 || name.length !in 2..120 ||
                        !name.any { it.isLetter() } || norm(name).contains("instagram") ||
                        sets !in 1..12 || reps !in 1..100 || (pause != null && pause !in 10..3600)) {
                        issues.add("Sprawdź wiersz: ${line.take(100)}. Podaj nazwę, serie × powtórzenia i poprawną przerwę.")
                        lastExercise = -1
                    } else {
                        rows.add(StrengthRow(name, sets, reps, pause))
                        lastExercise = rows.lastIndex
                    }
                } else if (restMatch != null && lastExercise >= 0 &&
                    normalized.trimStart('•', '-', ' ').startsWith(restMatch.value.substringBefore(' ').substringBefore(':'))) {
                    val current = rows[lastExercise]
                    val pause = restMatch.restSeconds()
                    if (pause !in 10..3600 || (current.restSeconds != null && current.restSeconds != pause))
                        issues.add("Sprzeczna lub nieprawidłowa przerwa: ${current.name}.")
                    else rows[lastExercise] = current.copy(restSeconds = pause)
                    lastExercise = -1
                } else {
                    lastExercise = -1
                    // Explicit numeric-looking exercise rows with an unsupported format
                    // should not quietly vanish from preview.
                    if (normalized.contains(Regex("""\b\d+\s*(?:serii|serie|sets|powtorzen|reps)\b""")))
                        issues.add("Rozpisz jawnie serie × powtórzenia: ${line.take(100)}.")
                }
                previous = if (match == null && restMatch == null) line else ""
            }
            val repeated = rows.groupBy { nameKey(it.name) }.filterValues { it.size > 1 }
            repeated.values.forEach { issues.add("Ćwiczenie ${it.first().name} występuje kilka razy w jednej części; rozróżnij bloki w nazwie.") }
            rows.forEach { row -> byName.getOrPut(nameKey(row.name)) { mutableListOf() }.add(row) }
        }
        val rows = byName.values.mapNotNull { observations ->
            val first = observations.first()
            val reps = observations.map { it.reps }.distinct()
            val sets = observations.map { it.sets }.distinct()
            val pauses = observations.mapNotNull { it.restSeconds }.distinct()
            if (sets.size > 1 || reps.size > 1 || pauses.size > 1) {
                issues.add("Różne wartości dla ćwiczenia ${first.name}; popraw tekst.")
                null
            } else first.copy(restSeconds = pauses.singleOrNull())
        }
        if (rows.isEmpty()) issues.add("Nie znaleziono ćwiczeń. Użyj formatu: Przysiady – 3 × 12.")
        if (rows.size > 30) issues.add("Maksymalnie 30 ćwiczeń.")
        return StrengthResult(rows, issues.distinct())
    }

    data class TimedRow(val name: String, val seconds: Int) {
        fun line() = "$name • ${if (seconds % 60 == 0) "${seconds / 60} min" else "$seconds s"}"
    }
    data class TimedResult(val rows: List<TimedRow>, val issues: List<String>) {
        val seconds get() = rows.sumOf { it.seconds }
    }

    private val minuteInterval = Regex("""^\s*(?:minuty|minut|min\.?|minutes?)\s*(\d{1,3})\s*[-–—−]\s*(\d{1,3})\s*[-–—:|]\s*(.+?)\s*$""")
    private val durationRow = Regex("""^\s*(.+?)\s*[-–—:|]\s*(\d{1,4})\s*(min(?:ut(?:y|a)?)?|s|sek(?:und(?:y|a)?)?|sec(?:onds?)?)\s*$""", RegexOption.IGNORE_CASE)
    fun timed(raw: String): TimedResult {
        if (raw.length > InstagramTreadmillImport.maxText) return TimedResult(emptyList(), listOf("Tekst jest za długi."))
        val issues = mutableListOf<String>()
        val intervals = linkedMapOf<Pair<Int, Int>, MutableList<String>>()
        val durations = mutableListOf<List<TimedRow>>()
        raw.split(Regex("(?m)^\\s*---\\s*$")).forEach { piece ->
            val explicit = mutableListOf<TimedRow>()
            piece.lineSequence().map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC) }.filter { it.isNotBlank() }.forEach { line ->
                val interval = minuteInterval.matchEntire(norm(line))
                val timed = durationRow.matchEntire(line)
                if (interval != null) {
                    val a = interval.groupValues[1].toInt()
                    val b = interval.groupValues[2].toInt()
                    val name = cleanName(line.substring(interval.groups[3]!!.range.first))
                    if (a !in 1..180 || b !in a..180 || name.length !in 2..120)
                        issues.add("Nieprawidłowy zakres lub nazwa: ${line.take(100)}.")
                    else intervals.getOrPut(a to b) { mutableListOf() }.add(name)
                } else if (timed != null) {
                    val name = cleanName(timed.groupValues[1])
                    val seconds = timed.groupValues[2].toInt() * if (norm(timed.groupValues[3]).startsWith("min")) 60 else 1
                    if (name.length !in 2..120 || !name.any { it.isLetter() } || seconds !in 1..10_800 ||
                        name.contains(Regex("""[-–—:]\s*\d+\s*$""")))
                        issues.add("Nieprawidłowy etap: ${line.take(100)}.")
                    else if (nameKey(name) !in setOf("czas", "lacznie", "calosc", "total"))
                        explicit.add(TimedRow(name, seconds))
                } else if (norm(line).contains(Regex("""\b\d+\s*(?:rund[ay]?|obwod[oy]?|rounds?)\b"""))) {
                    issues.add("Rozpisz każdy etap każdej rundy z czasem.")
                }
            }
            if (explicit.isNotEmpty()) durations.add(explicit)
        }
        // Numbered intervals can safely be deduplicated by time. Unnumbered captions
        // cannot be merged across different fragments unless the complete list is identical.
        val rows = if (intervals.isNotEmpty()) {
            if (durations.isNotEmpty()) issues.add("Użyj jednego formatu: zakresów minut lub czasu każdego etapu.")
            var expected = 1
            intervals.toSortedMap(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second }).mapNotNull { (range, observations) ->
                val (a, b) = range
                if (a != expected) issues.add("Luka lub nakładające się etapy przed minutą $a.")
                expected = b + 1
                if (observations.map(::nameKey).distinct().size != 1) {
                    issues.add("Różne nazwy dla minut $a–$b.")
                    null
                } else TimedRow(observations.first(), (b - a + 1) * 60)
            }
        } else {
            val unique = durations.distinctBy { list -> list.map { nameKey(it.name) to it.seconds } }
            if (unique.size > 1) issues.add("Nie można ustalić kolejności fragmentów bez numerów minut. Połącz tekst w jeden ciąg w odpowiedniej kolejności, usuń powtórzone zrzuty.")
            unique.singleOrNull().orEmpty()
        }
        if (rows.isEmpty()) issues.add("Nie znaleziono etapów. Np. Rozgrzewka – 5 min; każdy etap w osobnym wierszu.")
        if (rows.size > 30 || rows.sumOf { it.seconds } > 10_800) issues.add("Maksymalnie 30 etapów i 180 min.")
        return TimedResult(rows, issues.distinct())
    }

    data class Draft(val title: String, val category: String, val minutes: Int?, val description: String,
        val exercises: List<PlannedExercise> = emptyList())
    fun treadmill(title: String, scheme: InstagramTreadmillImport.Scheme): Draft? =
        Draft(title.trim(), Kind.TREADMILL.category, scheme.minutes, scheme.description).takeIf(::valid)
    fun strengthDraft(title: String, result: StrengthResult, fallbackRest: Int?, source: Source): Draft? {
        if (source.error != null || result.problems(fallbackRest).isNotEmpty()) return null
        val exercises = result.rows.map { row ->
            PlannedExercise(row.name, row.sets, row.reps, row.restSeconds ?: fallbackRest ?: return null)
        }
        val description = buildString {
            append(strengthMarker)
            if (result.rows.any { it.restSeconds == null }) append("\nPrzerwa dla niepodanych wartości: $fallbackRest s (wybrana przez użytkownika).")
            source.link?.let { append("\nŹródło: ").append(it) }
        }
        return Draft(title.trim(), Kind.STRENGTH.category, null, description, exercises).takeIf(::valid)
    }
    fun timedDraft(title: String, kind: Kind, result: TimedResult, source: Source): Draft? {
        if (kind !in setOf(Kind.CARDIO, Kind.MOBILITY) || source.error != null || result.issues.isNotEmpty()) return null
        val description = buildString {
            append(timedMarker).append("\nCzas: ${result.seconds / 60} min ${result.seconds % 60} s")
            result.rows.forEachIndexed { index, row -> append("\n${index + 1}. ").append(row.line()) }
            source.link?.let { append("\nŹródło: ").append(it) }
        }
        val minutes = result.seconds.takeIf { it % 60 == 0 }?.div(60)
        return Draft(title.trim(), kind.category, minutes, description).takeIf(::valid)
    }
    private fun valid(draft: Draft): Boolean = draft.title.length in 1..120 &&
        draft.category in Kind.entries.map { it.category } && draft.description.length <= 1000 &&
        (draft.minutes == null || draft.minutes in 1..180) && draft.exercises.size <= 30
    fun append(data: SportsData, date: LocalDate, draft: Draft): SportsData {
        require(valid(draft)) { "Nieprawidłowy schemat." }
        val session = SportPlan(date.toString(), draft.title, false, exercises = draft.exercises,
            category = draft.category, description = draft.description, targetMinutes = draft.minutes,
            sessionId = UUID.randomUUID().toString())
        return ReelWorkoutLibrary.save(data, draft).copy(plans = data.plans + session)
    }
}
