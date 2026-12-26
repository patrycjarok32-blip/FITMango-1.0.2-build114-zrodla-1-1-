package com.example.viewmodel

import com.example.ui.components.MangoVideoUrl
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** A private, editable import draft; missing date/time/title never becomes a guessed saved value. */
internal object VideoPlanImport {
    data class Row(
        val day: String = "", val title: String = "", val minutes: String = "",
        val category: String = "Inne", val url: String = "", val rest: Boolean = false,
        val photo: Int? = null,
    )
    private val restWords = setOf("rest", "rest day", "odpoczynek", "regeneracja", "dzień wolny", "dzien wolny")
    private fun isRest(s: String) = s.trim().lowercase(Locale.ROOT) in restWords
    fun canonicalUrl(raw: String): String? = MangoVideoUrl.videoId(raw)?.let { "https://www.youtube.com/watch?v=$it" }
    private val urlPattern = Regex("https://[^\\s|]+", RegexOption.IGNORE_CASE)
    fun parseText(raw: String): List<Row> {
        return raw.lineSequence().map(String::trim).filter(String::isNotBlank).take(100).mapNotNull { line ->
            val parts = line.split('|').map(String::trim)
            val day = parts.firstOrNull()?.removePrefix("Dzień ")?.removePrefix("dzień ")?.toIntOrNull()?.toString()
            if (day != null && parts.size >= 2) {
                if (isRest(parts[1])) Row(day = day, rest = true)
                else Row(day, parts[1].take(120), parts.getOrNull(2).orEmpty().removeSuffix(" min").trim(),
                    parts.getOrNull(3)?.take(60)?.takeIf { it.isNotBlank() } ?: "Inne",
                    parts.getOrNull(4).orEmpty().take(500))
            } else {
                val link = urlPattern.find(line)?.value.orEmpty()
                if (link.isNotBlank()) Row(title = line.replace(link, "").trim(' ', '-', '|').take(120),
                    url = link.take(500))
                else if (isRest(line)) Row(rest = true)
                else Row(title = line.take(120))
            }
        }.toList().distinct()
    }

    private val duration = Regex("(?i)\\b(\\d{1,3})\\s*(?:min(?:ut|utes)?|m)\\b")
    private val onlyMinutes = Regex("(?i)^\\d{1,3}(\\s*min(?:ut|utes)?)?$")
    private val categoryBits = listOf("FULL BODY", "CARDIO", "WZMACNIANIE", "INTERWAŁY", "BEZ CARDIO",
        "SIŁOWY", "BRZUCH", "MIX IT", "PILATES", "JOGA", "MOBILNOŚĆ", "ROZCIĄGANIE")
    private fun label(line: String): Boolean = line.uppercase(Locale.ROOT).let { s ->
        s.startsWith("BEZ SPRZ") || s.startsWith("BEZ MAT") || s.startsWith("DLA ") ||
            s.contains("POZIOMY") || categoryBits.any { s == it } ||
            s.split(Regex("[·•|,]")).all { it.trim() in categoryBits } ||
            s in setOf("MIN", "MINUT", "ULUBIONE", "NOTATKA", "UKOŃCZENIA", "ROZPOCZNIJ",
                "POĆWICZONE?", "PLAN TRENINGOWY", "REZYGNUJĘ")
    }
    private fun category(text: String): String = when {
        text.contains("bez cardio", true) -> "Wzmacnianie"
        text.contains("tabata", true) || text.contains("interwał", true) || text.contains("cardio", true) -> "Cardio"
        text.contains("brzuch", true) -> "Core"
        text.contains("joga", true) || text.contains("stretch", true) || text.contains("rozciągan", true) -> "Mobilność"
        text.contains("pilates", true) -> "Pilates"
        text.contains("wzmacnian", true) || text.contains("full body", true) -> "Wzmacnianie"
        else -> "Inne"
    }

    /** OCR sees text, not the selected chip colour. Only an explicit day label may supply a day. */
    fun parsePhoto(raw: String, photo: Int): List<Row> {
        val lines = raw.lines().map { it.trim().replace(Regex("\\s+"), " ") }.filter(String::isNotBlank).take(300)
        val explicitDay = lines.firstNotNullOfOrNull { line ->
            Regex("(?i)^(?:dzie[nń]|day)\\s+(\\d{1,3})$").matchEntire(line)?.groupValues?.get(1)
        }?.toIntOrNull()?.takeIf { it in 1..365 }?.toString().orEmpty()
        if (lines.any { it.equals("rest day", true) || it.equals("dzień wolny", true) || it.equals("dzien wolny", true) })
            return listOf(Row(day = explicitDay, rest = true, photo = photo))
        val rows = mutableListOf<Row>()
        val headings = lines.indices.filter { index ->
            val s = lines[index].uppercase(Locale.ROOT)
            s.contains("POZIOMY") || s.startsWith("DLA ŚREDNIO") || s.startsWith("DLA POCZĄT") ||
                s.startsWith("DLA ZAAWANS")
        }
        fun row(start: Int, end: Int): Row? {
            val block = lines.subList(start.coerceAtMost(end), end)
            val titles = block.takeWhile { !label(it) && !onlyMinutes.matches(it) && duration.find(it) == null }
            val first = titles.firstOrNull { it.length >= 3 && it.length <= 120 } ?: block.firstOrNull { s ->
                !label(s) && !onlyMinutes.matches(s) && s.length in 3..120 && duration.find(s) == null
            } ?: return null
            val title = if (titles.size in 2..3 && titles.joinToString(" ").length <= 120) titles.joinToString(" ") else first
            val mins = block.firstNotNullOfOrNull { duration.find(it)?.groupValues?.get(1) }
                ?: block.indices.firstNotNullOfOrNull { i ->
                    if (block[i].matches(Regex("\\d{1,3}")) &&
                        block.getOrNull(i + 1)?.equals("min", true) == true) block[i] else null
                }
            return Row(explicitDay, title.take(120), mins.orEmpty(), category(block.take(15).joinToString(" ")),
                photo = photo)
        }
        headings.forEachIndexed { index, heading ->
            val end = minOf(headings.getOrNull(index + 1) ?: lines.size, heading + 18)
            row(heading + 1, end)?.let(rows::add)
        }
        // Other layouts: preserve the existing offline OCR suggestions, but don't save its 20-minute default.
        if (rows.isEmpty()) VideoPlanPhotoParser.parse(raw).take(10).forEach {
            rows.add(Row(explicitDay, it.title, if (it.confidence.startsWith("Czas odczytany")) it.minutes.toString() else "",
                it.category, photo = photo))
        }
        return rows.distinct()
    }

    /** Exact bytes, not identical recognized text: repeated workouts on different days are legitimate. */
    fun newPhotoDigest(digest: String, seen: List<String>): Boolean = digest !in seen

    fun assignPhotoDays(rows: List<Row>, firstDay: Int = 1): List<Row> {
        val days = rows.mapNotNull { it.photo }.distinct().mapIndexed { i, group -> group to firstDay + i }.toMap()
        return rows.map { r -> if (r.photo != null && days.getValue(r.photo) in 1..365)
            r.copy(day = days.getValue(r.photo).toString()) else r }
    }

    fun error(rows: List<Row>, name: String, days: Int?): String? {
        if (name.trim().isBlank() || name.trim().length > 120) return "Wpisz nazwę planu (maks. 120 znaków)."
        if (days == null || days !in 1..365) return "Podaj długość planu: 1–365 dni."
        if (rows.isEmpty() || rows.size > 100 || rows.none { !it.rest }) return "Dodaj co najmniej jeden trening (maks. 100 w imporcie)."
        if (rows.any { it.day.toIntOrNull()?.let { d -> d in 1..days } != true }) return "Sprawdź numer dnia każdej pozycji."
        if (rows.any { !it.rest && (it.title.isBlank() || it.title.length > 120 ||
                it.minutes.toIntOrNull()?.let { m -> m in 1..300 } != true || it.category.isBlank() ||
                it.category.length > 60 || (it.url.isNotBlank() && canonicalUrl(it.url) == null)) })
            return "Uzupełnij nazwę i czas (1–300 min); popraw błędne linki YouTube lub pozostaw je puste."
        val rests = rows.filter { it.rest }.map { it.day.toInt() }
        if (rests.distinct().size != rests.size || rows.any { !it.rest && it.day.toInt() in rests })
            return "Dzień odpoczynku nie może mieć także treningu. Sprawdź powtórzone dni odpoczynku."
        val duplicates = rows.filterNot { it.rest }.map { r ->
            listOf(r.day.toInt().toString(), r.title.trim().lowercase(Locale.ROOT), r.minutes.toInt().toString(),
                canonicalUrl(r.url).orEmpty())
        }
        if (duplicates.distinct().size != duplicates.size) return "Usuń identyczne powtórzenia treningu w tym samym dniu."
        return null
    }
    fun create(rows: List<Row>, name: String, days: Int): VideoChallenge {
        require(error(rows, name, days) == null) { error(rows, name, days) ?: "Nieprawidłowy plan." }
        return VideoChallenge(UUID.randomUUID().toString(), name.trim(), days,
            rows.filterNot { it.rest }.map { r -> VideoWorkout(UUID.randomUUID().toString(), r.day.toInt(),
                r.title.trim(), r.minutes.toInt(), r.category.trim(), canonicalUrl(r.url).orEmpty()) }
                .sortedBy { it.day },
            restDays = rows.filter { it.rest }.map { it.day.toInt() }.toSet())
    }
    fun addTemplate(items: List<VideoChallenge>, template: VideoChallenge): List<VideoChallenge> {
        require(template.startedOn.isEmpty() && template.workouts.all { it.completedAt == 0L })
        fun fingerprint(c: VideoChallenge) = c.workouts.map { listOf(it.day.toString(), it.title.lowercase(Locale.ROOT),
            it.minutes.toString(), it.category.lowercase(Locale.ROOT), it.url) }.sortedBy { it.joinToString("|") }
        require(items.none { c -> c.startedOn.isBlank() && c.title.equals(template.title, true) &&
            c.days == template.days && c.restDays == template.restDays && fingerprint(c) == fingerprint(template) }) {
            "Ten plan jest już zapisany w bibliotece."
        }
        return items + template
    }
    /** Start another copy, never rewrite completion timestamps or existing dates. */
    fun startCopy(items: List<VideoChallenge>, id: String, start: LocalDate, today: LocalDate): List<VideoChallenge> {
        require(!start.isBefore(today)) { "Wybierz dziś lub dzień w przyszłości." }
        val template = items.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Nie znaleziono planu.")
        require(template.workouts.isNotEmpty()) { "Plan nie ma treningów." }
        val origin = template.sourceTemplateId.ifBlank { template.id }
        require(items.none { it.startedOn == start.toString() && (it.id == origin || it.sourceTemplateId == origin) }) {
            "Ten plan jest już dodany od tej daty."
        }
        return items + template.copy(id = UUID.randomUUID().toString(), startedOn = start.toString(), sourceTemplateId = origin,
            workouts = template.workouts.map { it.copy(id = UUID.randomUUID().toString(), completedAt = 0L) })
    }

    data class Dated(val challenge: VideoChallenge, val workout: VideoWorkout)
    data class Day(val workouts: List<Dated>, val restPlans: List<VideoChallenge>)
    fun day(items: List<VideoChallenge>, date: LocalDate): Day {
        val dated = items.mapNotNull { challenge ->
            val start = runCatching { LocalDate.parse(challenge.startedOn) }.getOrNull() ?: return@mapNotNull null
            val day = java.time.temporal.ChronoUnit.DAYS.between(start, date) + 1
            if (day in 1L..challenge.days.toLong()) challenge to day.toInt() else null
        }
        return Day(dated.flatMap { (challenge, day) -> challenge.workouts.filter { it.day == day }.map { Dated(challenge, it) } },
            dated.filter { (challenge, day) -> day in challenge.restDays }.map { it.first })
    }

    const val exampleName = "Halloween • Codziennie Fit"
    const val exampleDays = 7
    // User-provided plan (titles and durations only), with public creator links verified separately.
    val exampleText = """
        1 | Halloween Full Body | 30 | Wzmacnianie + cardio | https://www.youtube.com/watch?v=ZEG-EerKMtY
        2 | Halloween | 44 | Cardio + wzmacnianie | https://www.youtube.com/watch?v=qcY7gPNxWdA
        3 | Odpoczynek
        4 | Halloween special | 45 | Wzmacnianie | https://www.youtube.com/watch?v=t68CC6dhBfk
        5 | Halloween | 33 | Cardio + wzmacnianie | https://www.youtube.com/watch?v=x43PsBeOaEw
        6 | Brzuch na stojąco | 10 | Core | https://www.youtube.com/watch?v=WiEzv9Ze4dQ
        6 | Przerażająca tabata | 33 | Cardio | https://www.youtube.com/watch?v=ufzOQn4aIUo
        7 | Odpoczynek
    """.trimIndent()

    fun textFor(c: VideoChallenge): String = (1..c.days).flatMap { day ->
        if (day in c.restDays) listOf("$day | Odpoczynek")
        else c.workouts.filter { it.day == day }.map { "$day | ${it.title} | ${it.minutes} | ${it.category} | ${it.url}" }
    }.joinToString("\n")
}
