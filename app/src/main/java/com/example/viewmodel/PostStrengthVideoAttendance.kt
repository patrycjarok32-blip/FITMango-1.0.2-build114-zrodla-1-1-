package com.example.viewmodel

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A confirmation of a selected, externally played treadmill workout, not a sensor reading.
 * openedAt and confirmedAt are interaction times, never used as measured exercise duration.
 * The real watch record is the sole source of distance, active calories and workout time.
 */
data class PostStrengthVideoAttendance(
    val id: String,
    val workoutId: String,
    val videoId: String,
    val title: String,
    val date: String,
    val openedAt: Long,
    val confirmedAt: Long = 0L,
) {
    val key: String get() = "video-cardio:" + id
    val completed: Boolean get() = confirmedAt > 0L
    val url: String get() = "https://www.youtube.com/watch?v=$videoId"
}

internal object PostStrengthVideoAttendanceSupport {
    const val PREFIX = "video-cardio:"
    private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")

    fun validate(rows: List<PostStrengthVideoAttendance>) {
        require(rows.size <= 5000 && rows.map { it.id }.distinct().size == rows.size &&
            rows.map { it.workoutId }.distinct().size == rows.size)
        require(rows.count { !it.completed } <= 1)
        rows.forEach { row ->
            require(row.id.length in 1..100 && row.workoutId.length in 1..200 && videoIdPattern.matches(row.videoId) &&
                row.title.length in 1..200 && row.openedAt > 0L &&
                (row.confirmedAt == 0L || row.confirmedAt >= row.openedAt))
            LocalDate.parse(row.date)
        }
    }

    fun opened(data: SportsData, workoutId: String, videoId: String, title: String,
               now: Long, id: String, zone: ZoneId = ZoneId.systemDefault()): SportsData {
        require(data.postStrengthVideos.none { it.workoutId == workoutId }) {
            "Cardio dla tego treningu jest już zapisane."
        }
        require(data.postStrengthVideos.none { !it.completed }) {
            "Najpierw dokończ lub anuluj rozpoczęty trening wideo."
        }
        val row = PostStrengthVideoAttendance(id, workoutId, videoId, title.trim().take(200),
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString(), now)
        val rows = data.postStrengthVideos + row
        validate(rows)
        return data.copy(postStrengthVideos = rows)
    }

    fun confirm(data: SportsData, id: String, now: Long): SportsData {
        val row = data.postStrengthVideos.firstOrNull { it.id == id } ?: error("Nie znaleziono rozpoczętego cardio.")
        if (row.completed) return data // repeated tap must not duplicate or change timestamps
        require(now >= row.openedAt) { "Sprawdź datę i godzinę urządzenia." }
        return data.copy(postStrengthVideos = data.postStrengthVideos.map { if (it.id == id) it.copy(confirmedAt = now) else it })
    }

    fun cancel(data: SportsData, id: String): SportsData {
        val row = data.postStrengthVideos.firstOrNull { it.id == id } ?: return data
        require(!row.completed) { "Ten trening został już oznaczony jako ukończony." }
        return data.copy(postStrengthVideos = data.postStrengthVideos.filterNot { it.id == id })
    }

    /** Explicit options only: same recorded day, wearable cardio, no measured duplication.
     * A recorded treadmill walk may be classified as treadmill running by the watch. */
    fun matches(row: PostStrengthVideoAttendance, record: SportSession,
                zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!row.completed || ActivityRecoverySupport.manual(record)) return false
        val start = runCatching { Instant.parse(record.start) }.getOrNull() ?: return false
        val end = runCatching { Instant.parse(record.end) }.getOrNull() ?: return false
        if (start.atZone(zone).toLocalDate().toString() != row.date || end <= start) return false
        val type = SportSessionPresentation.typeKey(record.activityType)
        val title = java.text.Normalizer.normalize(record.title.lowercase(java.util.Locale.ROOT),
            java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val treadmill = "treadmill" in title || "biezni" in title || "biezna" in title
        return when (type) {
            "RUNNING_TREADMILL", "WALKING" -> true
            null, "OTHER_WORKOUT", "UNKNOWN", "RUNNING" -> treadmill
            else -> false
        }
    }
}
