package com.example.viewmodel

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.*
import java.util.Locale
import java.text.Normalizer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A user-selected local clip. Only still video frames reach OCR; no audio, network or file export. */
internal object InstagramWorkoutVideo {
    const val maxDurationMs = 120_000L
    private const val maxSamples = 121
    private const val maxEdge = 1600
    private const val maxText = InstagramTreadmillImport.maxText

    fun sampleTimes(durationMs: Long): List<Long> {
        require(durationMs in 1..maxDurationMs) { "Wybierz nagranie do 2 minut. Przytnij dłuższy film w galerii." }
        val step = maxOf(500L, (durationMs + maxSamples - 2) / (maxSamples - 1))
        return ((0L until durationMs step step).toList() + (durationMs - 1)).distinct()
    }

    private fun normalized(text: String) = text.trim().lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ")
    // Java word boundaries do not consistently classify accented Polish letters (e.g. ć).
    // Match a normalized copy; retain the original OCR text for the editable preview.
    private fun cueText(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ł', 'l')
    private val treadmillCue = Regex("""(?i)\b(minuty|minut|min\.?|minutes?|czas|duration|nachylenie|incline|gradient|prędkość|predkosc|speed)\b|\b\d{1,3}\s*[-–—−]?\s*(?:minutow\w+|minute)\b""")
    private val setCue = Regex("""(?i)\b\d{1,2}\s*(?:serie|serii|sets?)?\s*(?:x|×|\*|po)\s*\d{1,3}\b|\b(?:przerwa|odpoczynek|rest)\b""")
    private val timedCue = Regex("""(?i)\b\d{1,3}\s*(?:min(?:ut(?:y|a)?)?|s|sek(?:und(?:y|a)?)?|sec(?:onds?)?)\b|\b(?:minuty|minut|minutes?)\s*\d+\s*[-–—−]\s*\d+|\b\d+\s*(?:rund[ay]?|obwod[oy]?|rounds?)\b""")

    /** Keep only explicit OCR evidence. Repeated frames are not repeated exercises or stages.
     * A changed count/speed is deliberately preserved so the existing parser can reject conflict.
     * Numbered intervals from independently sampled frames are never joined across boundaries.
     */
    fun assemble(frames: List<String>, kind: InstagramWorkoutImport.Kind): String {
        require(frames.size <= maxSamples)
        val unique = linkedMapOf<String, String>()
        val orderedPieces = mutableListOf<String>()
        for (frame in frames) {
            val lines = frame.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
            val selected = linkedSetOf<Int>()
            lines.forEachIndexed { index, line ->
                val match = when (kind) {
                    InstagramWorkoutImport.Kind.TREADMILL -> treadmillCue.containsMatchIn(cueText(line))
                    InstagramWorkoutImport.Kind.STRENGTH -> setCue.containsMatchIn(line)
                    else -> timedCue.containsMatchIn(line)
                }
                if (match) {
                    selected.add(index)
                    // A name may be on the preceding line; a value may be on the next.
                    if (kind != InstagramWorkoutImport.Kind.TREADMILL && index > 0) selected.add(index - 1)
                    if (index < lines.lastIndex &&
                            lines[index + 1].matches(Regex("""^[\d\s.,%–—\-/]+(?:km\s*/\s*h|s|min)?$""", RegexOption.IGNORE_CASE)))
                        selected.add(index + 1)
                }
            }
            val piece = selected.sorted().joinToString("\n") { lines[it] }
            if (piece.isNotBlank()) {
                unique.putIfAbsent(normalized(piece), piece)
                if (orderedPieces.lastOrNull()?.let(::normalized) != normalized(piece)) orderedPieces.add(piece)
            }
        }
        val pieces = unique.values.toList()
        require(pieces.isNotEmpty()) { "Nie znaleziono czytelnych instrukcji na obrazie. Wybierz wyraźniejszy fragment lub wklej opis." }
        // Video frames have chronological order. For explicit, unnumbered timed steps
        // combine only exact adjacent overlaps, retaining later repetitions after intervening steps.
        // Numbered or ambiguous fragments still go through the original conflict/gap checks.
        val timed = kind == InstagramWorkoutImport.Kind.CARDIO || kind == InstagramWorkoutImport.Kind.MOBILITY
        val numbered = Regex("""(?i)\b(?:minuty|minut|minutes?)\s*\d+\s*[-–—−]\s*\d+""")
        val parsed = if (timed && orderedPieces.none { numbered.containsMatchIn(it) })
            orderedPieces.map(InstagramWorkoutImport::timed) else emptyList()
        val result = if (parsed.isNotEmpty() && parsed.all { it.issues.isEmpty() && it.rows.isNotEmpty() }) {
            val timeline = mutableListOf<InstagramWorkoutImport.TimedRow>()
            for (frame in parsed) {
                val overlap = (minOf(timeline.size, frame.rows.size) downTo 0).first {
                    timeline.takeLast(it) == frame.rows.take(it)
                }
                timeline.addAll(frame.rows.drop(overlap))
            }
            timeline.joinToString("\n") { "${it.name} — ${it.seconds} s" }
        } else pieces.joinToString("\n---\n")
        require(result.length <= maxText) { "Za dużo różniących się napisów. Przytnij film do fragmentu z instrukcjami i spróbuj ponownie." }
        return result
    }

    suspend fun read(context: Context, uri: Uri, kind: InstagramWorkoutImport.Kind,
        onProgress: (Int, Int) -> Unit): String {
        require(uri.scheme == "content") { "Wybierz film lub nagranie ekranu z galerii." }
        return try {
            withTimeout(180_000) {
                withContext(Dispatchers.IO) {
                    val retriever = MediaMetadataRetriever()
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    try {
                        retriever.setDataSource(context, uri)
                        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            ?: error("Nie udało się odczytać czasu filmu.")
                        val timestamps = sampleTimes(duration)
                        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                        require(width > 0 && height > 0) { "Wybrany plik nie zawiera czytelnego obrazu." }
                        val rotatedWidth = if (rotation == 90 || rotation == 270) height else width
                        val rotatedHeight = if (rotation == 90 || rotation == 270) width else height
                        val scale = minOf(1.0, maxEdge.toDouble() / maxOf(rotatedWidth, rotatedHeight))
                        val targetWidth = (rotatedWidth * scale).toInt().coerceAtLeast(1)
                        val targetHeight = (rotatedHeight * scale).toInt().coerceAtLeast(1)
                        if (Build.VERSION.SDK_INT < 27) require(width.toLong() * height <= 8_500_000L) {
                            "Wybierz nagranie o mniejszej rozdzielczości."
                        }
                        val texts = mutableListOf<String>()
                        timestamps.forEachIndexed { index, ms ->
                            ensureActive()
                            val frame = if (Build.VERSION.SDK_INT >= 27) {
                                retriever.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST,
                                    targetWidth, targetHeight)
                            } else {
                                retriever.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                            } ?: error("Nie udało się odczytać klatki filmu. Wybierz inne nagranie.")
                            // Task holds the bitmap until completion, even if the coroutine is cancelled.
                            val text = suspendCancellableCoroutine<String> { c ->
                                try {
                                    recognizer.process(InputImage.fromBitmap(frame, 0))
                                        .addOnSuccessListener { result ->
                                            val lines = result.textBlocks.flatMap { it.lines }.sortedWith(
                                                compareBy({ it.boundingBox?.top ?: Int.MAX_VALUE }, { it.boundingBox?.left ?: Int.MAX_VALUE }))
                                            if (c.isActive) c.resume(lines.joinToString("\n") { it.text })
                                        }.addOnFailureListener { if (c.isActive) c.resumeWithException(it) }
                                        .addOnCanceledListener { if (c.isActive) c.cancel() }
                                        .addOnCompleteListener { frame.recycle() }
                                } catch (e: Exception) {
                                    frame.recycle()
                                    if (c.isActive) c.resumeWithException(e)
                                }
                            }
                            texts.add(text)
                            withContext(Dispatchers.Main.immediate) { onProgress(index + 1, timestamps.size) }
                        }
                        assemble(texts, kind)
                    } finally {
                        recognizer.close()
                        retriever.release()
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            throw IllegalArgumentException("Odczyt filmu trwał zbyt długo. Przytnij nagranie do fragmentu z instrukcjami.")
        }
    }
}
