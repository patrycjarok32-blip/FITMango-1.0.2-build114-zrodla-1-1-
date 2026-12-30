package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Camera-only scratch copies; the existing BodyPhotoStore owns final photos.
 * Never delete a gallery URI, a final BodyPhotoStore image, or arbitrary files. */
internal object BodyPhotoCaptureDrafts {
    private const val PREFIX = "fitmango-body-"
    private const val MAX_DIMENSION = 1600
    private const val TTL = 24L * 60 * 60 * 1000
    private fun directory(context: Context) = File(context.cacheDir, "body-photo-capture").apply { mkdirs() }
    fun create(context: Context): File = File.createTempFile(PREFIX, ".jpg", directory(context))
    fun uri(file: File): String = Uri.fromFile(file).toString()
    private fun isOwned(context: Context, file: File): Boolean = runCatching {
        val canonical = file.canonicalFile
        canonical.parentFile == directory(context).canonicalFile &&
            canonical.name.startsWith(PREFIX) && canonical.name.endsWith(".jpg")
    }.getOrDefault(false)
    fun discard(context: Context, uri: String): Boolean = runCatching {
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file" || !parsed.authority.isNullOrEmpty() || parsed.path.isNullOrBlank()) false
        else {
            val file = File(requireNotNull(parsed.path))
            isOwned(context, file) && file.delete()
        }
    }.getOrDefault(false)

    /** Clear abandoned drafts after one day, not the session's current working files. */
    fun purgeExpired(context: Context, now: Long = System.currentTimeMillis()) {
        directory(context).listFiles().orEmpty().forEach { file ->
            val modified = file.lastModified()
            if (isOwned(context, file) && modified > 0 && now - modified > TTL) file.delete()
        }
    }

    /** Use EXIF only to orient pixels, then write a fresh metadata-free JPEG in a consistent
     * portrait 3:4 frame. No pose estimation, no rescaling along one axis. */
    fun normalize(context: Context, source: File): File {
        require(isOwned(context, source))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Nie można odczytać zdjęcia." }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight).toLong() / (sample.toLong() * 2) >= MAX_DIMENSION) sample *= 2
        val orientation = runCatching { ExifInterface(source.path).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        var bitmap = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: error("Nie można odczytać zdjęcia.")
        var output: File? = null
        fun replace(next: Bitmap) { if (next !== bitmap) { bitmap.recycle(); bitmap = next } }
        try {
            replace(orient(bitmap, orientation))
            val frame = cropFrame(bitmap.width, bitmap.height)
            replace(Bitmap.createBitmap(bitmap, frame.left, frame.top, frame.width, frame.height))
            val scale = min(1f, MAX_DIMENSION.toFloat() / max(bitmap.width, bitmap.height))
            if (scale < 1f) replace(Bitmap.createScaledBitmap(bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1), true))
            output = create(context)
            output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            return output
        } catch (e: Exception) {
            output?.delete()
            throw e
        } finally { bitmap.recycle() }
    }

    /** Paint a user-positioned opaque strip. It is not face recognition.
     * Existing source remains unchanged until caller explicitly confirms the redacted copy. */
    fun redact(context: Context, normalizedSource: File, band: BodyPhotoFaceBand): File {
        require(isOwned(context, normalizedSource))
        val bitmap = BitmapFactory.decodeFile(normalizedSource.path, BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: error("Nie można odczytać zdjęcia.")
        var output: File? = null
        try {
            val top = floor(band.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            val end = ceil((band.top + band.height) * bitmap.height).toInt().coerceIn(top + 1, bitmap.height)
            Canvas(bitmap).drawRect(0f, top.toFloat(), bitmap.width.toFloat(), end.toFloat(),
                Paint().apply { color = Color.BLACK })
            output = create(context)
            output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            return output
        } catch (e: Exception) {
            output?.delete()
            throw e
        } finally { bitmap.recycle() }
    }

    internal data class Frame(val left: Int, val top: Int, val width: Int, val height: Int)
    internal fun cropFrame(width: Int, height: Int): Frame {
        require(width > 0 && height > 0)
        val units = min(width / 3, height / 4)
        val w = if (units > 0) units * 3 else width
        val h = if (units > 0) units * 4 else height
        return Frame((width - w) / 2, (height - h) / 2, w, h)
    }

    internal fun orient(bitmap: Bitmap, orientation: Int): Bitmap {
        val transform = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { transform.setRotate(90f); transform.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { transform.setRotate(-90f); transform.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
    }
}

internal data class BodyPhotoFaceBand(val top: Float = .04f, val height: Float = .20f) {
    init { require(top.isFinite() && height.isFinite() && top >= 0f && height >= .05f && top + height <= 1.00001f) }
    fun move(value: Float) = copy(top = value.coerceIn(0f, 1f - height))
    fun resize(value: Float): BodyPhotoFaceBand {
        val h = value.coerceIn(.05f, .60f)
        return BodyPhotoFaceBand(top.coerceAtMost(1f - h), h)
    }
}
