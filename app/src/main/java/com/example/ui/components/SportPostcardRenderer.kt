package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.viewmodel.MonthlySportPostcard
import java.io.OutputStream

internal fun writePostcard(postcard: MonthlySportPostcard, output: OutputStream) {
    val bitmap = renderSportPostcard(postcard)
    try {
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
    } finally {
        bitmap.recycle()
    }
}

// The preview and PNG use the same canvas, with no personal fields beyond the approved totals.
internal fun renderSportPostcard(postcard: MonthlySportPostcard, size: Int = 1080): Bitmap {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.scale(size / 1080f, size / 1080f)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun rgb(hex: Int) = (0xff shl 24) or hex
    val ink = rgb(0x18362B)
    val cream = rgb(0xFFF8EB)
    val muted = rgb(0x38594A)
    val mint = rgb(0xDDEBE0)
    val gold = rgb(0xFFB54D)
    fun round(l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int) {
        p.color = color
        c.drawRoundRect(l, t, r, b, radius, radius, p)
    }
    fun dot(x: Float, y: Float, radius: Float, color: Int) {
        p.color = color
        c.drawCircle(x, y, radius, p)
    }
    fun stroke(color: Int, width: Float, vararg xy: Float) {
        val path = Path()
        path.moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) path.lineTo(xy[i], xy[i + 1])
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        p.strokeJoin = Paint.Join.ROUND
        p.strokeCap = Paint.Cap.ROUND
        p.color = color
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }
    fun text(value: String, x: Float, y: Float, size: Float, color: Int, width: Float, bold: Boolean = true) {
        p.color = color
        p.textSize = size
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val measured = p.measureText(value)
        if (measured > width) p.textSize = size * width / measured
        c.drawText(value, x, y, p)
    }
    p.shader = LinearGradient(0f, 0f, 1080f, 1080f, rgb(0xFCF6E9), rgb(0xDAEADF), Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, 1080f, 1080f, p)
    p.shader = LinearGradient(56f, 50f, 1024f, 460f, rgb(0x123C30), rgb(0x296755), Shader.TileMode.CLAMP)
    c.drawRoundRect(48f, 48f, 1032f, 448f, 44f, 44f, p)
    p.shader = null

    // Curved lanes and a small Mango athlete, drawn offline at any display resolution.
    c.save()
    val hero = Path().apply { addRoundRect(RectF(48f, 48f, 1032f, 448f), 44f, 44f, Path.Direction.CW) }
    c.clipPath(hero)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 3f
    p.color = Color.argb(83, 220, 245, 215)
    for (i in 0..3) {
        val step = i * 20f
        c.drawOval(681f - step, 190f - step, 1100f + step, 524f + step, p)
    }
    p.style = Paint.Style.FILL
    dot(846f, 239f, 123f, rgb(0xE7F0CD))
    c.save()
    c.rotate(22f, 841f, 248f)
    p.shader = LinearGradient(785f, 180f, 901f, 329f, rgb(0xFFDB73), rgb(0xF18C2C), Shader.TileMode.CLAMP)
    c.drawOval(768f, 156f, 914f, 332f, p)
    p.shader = null
    round(773f, 196f, 909f, 217f, 10f, rgb(0xF8F7D8))
    dot(816f, 241f, 6f, ink)
    dot(875f, 241f, 6f, ink)
    stroke(ink, 5f, 832f, 266f, 845f, 273f, 859f, 265f)
    stroke(ink, 5f, 845f, 163f, 855f, 137f)
    p.color = rgb(0x48865A)
    val leaf = Path().apply { moveTo(853f, 148f); quadTo(878f, 115f, 903f, 131f); quadTo(882f, 157f, 853f, 148f); close() }
    c.drawPath(leaf, p)
    c.restore()
    c.save()
    c.rotate(-19f, 924f, 334f)
    stroke(ink, 12f, 881f, 329f, 964f, 329f)
    round(865f, 307f, 886f, 351f, 6f, ink)
    round(956f, 307f, 978f, 351f, 6f, ink)
    c.restore()
    c.restore()
    round(90f, 86f, 292f, 145f, 26f, gold)
    text("FITMango", 116f, 127f, 33f, ink, 150f)
    text("POCZTÓWKA SPORTOWA", 92f, 220f, 34f, mint, 560f)
    text(postcard.heading, 92f, 305f, 73f, cream, 610f)
    text("TWÓJ MIESIĄC W RUCHU", 94f, 384f, 28f, mint, 560f)

    fun tile(index: Int, left: Float, top: Float, right: Float, bottom: Float, label: String, value: String) {
        round(left, top, right, bottom, 34f, if (index == 1) rgb(0xFFF0D2) else cream)
        val x = left + 70f
        val y = top + 65f
        dot(x, y, 37f, if (index == 1) gold else mint)
        when (index) {
            0 -> {
                stroke(ink, 6f, x - 20f, y, x + 20f, y)
                stroke(ink, 7f, x - 14f, y - 13f, x - 14f, y + 13f)
                stroke(ink, 7f, x + 14f, y - 13f, x + 14f, y + 13f)
            }
            1 -> {
                dot(x + 8f, y - 19f, 5.5f, ink)
                stroke(ink, 5f, x - 15f, y - 5f, x - 4f, y - 12f, x + 5f, y - 9f, x + 17f, y - 3f)
                stroke(ink, 5f, x + 4f, y - 10f, x - 3f, y + 3f, x + 10f, y + 8f, x + 4f, y + 20f)
                stroke(ink, 5f, x - 3f, y + 3f, x - 12f, y + 13f, x - 23f, y + 13f)
            }
            else -> {
                dot(x - 17f, y - 12f, 6f, ink)
                dot(x + 17f, y + 11f, 6f, ink)
                stroke(ink, 5f, x - 12f, y - 12f, x + 10f, y - 12f, x + 10f, y, x - 12f, y, x - 12f, y + 11f, x + 11f, y + 11f)
            }
        }
        text(label, left + 35f, top + 133f, 35f, muted, right - left - 70f)
        text(value, left + 35f, bottom - 29f, 59f, ink, right - left - 70f)
    }
    val metrics = postcard.metrics()
    tile(0, 48f, 468f, 529f, 708f, metrics[0].first, metrics[0].second)
    tile(1, 551f, 468f, 1032f, 708f, metrics[1].first, metrics[1].second)
    metrics.getOrNull(2)?.let { (label, value) ->
        tile(2, 48f, 730f, 1032f, 970f, label, value)
    } ?: run {
        round(48f, 730f, 1032f, 970f, 34f, mint)
        text(if (postcard.hasActivity) "Bez zapisanego dystansu" else "Brak zapisanych aktywności",
            88f, 831f, 48f, ink, 900f)
        text(if (postcard.hasActivity) "Pokazujemy tylko dane z zapisanych biegów."
            else "Brak treningów siłowych lub biegów w tym miesiącu.", 90f, 896f, 33f, muted, 900f, bold = false)
    }
    text("FITMANGO  /  PODSUMOWANIE MIESIĄCA", 52f, 1033f, 25f, muted, 970f)
    return bitmap
}
