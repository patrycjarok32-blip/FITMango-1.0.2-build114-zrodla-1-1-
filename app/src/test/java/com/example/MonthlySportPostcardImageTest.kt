package com.example

import android.graphics.BitmapFactory
import com.example.ui.components.renderSportPostcard
import com.example.ui.components.writePostcard
import com.example.viewmodel.MonthlySportPostcard
import java.io.ByteArrayOutputStream
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthlySportPostcardImageTest {
    private val model = MonthlySportPostcard(YearMonth.of(2026, 12), 11, 2, 3.5, 2)

    @Test fun exportedPngAndPreviewRenderTheSameIllustratedPostcard() {
        val bytes = ByteArrayOutputStream().use { stream ->
            writePostcard(model, stream)
            stream.toByteArray()
        }
        assertEquals(listOf(-119, 80, 78, 71), bytes.take(4).map(Byte::toInt))
        val exported = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        val preview = renderSportPostcard(model, 540)
        try {
            assertEquals(1080, exported.width)
            assertEquals(1080, exported.height)
            assertEquals(540, preview.width)
            assertEquals(540, preview.height)
            for ((x, y) in listOf(200 to 520, 700 to 520, 840 to 135)) {
                assertEquals(exported.getPixel(x, y), preview.getPixel(x / 2, y / 2))
            }
            assertNotEquals(exported.getPixel(200, 520), exported.getPixel(700, 520))
            assertNotEquals(exported.getPixel(840, 135), exported.getPixel(715, 135))
        } finally {
            exported.recycle()
            preview.recycle()
        }
    }

    @Test fun noDistanceUsesTheEmptyPanelRatherThanAnInventedValue() {
        val missing = renderSportPostcard(model.copy(runDistanceKm = null, runsWithDistance = 0), 540)
        val complete = renderSportPostcard(model, 540)
        try {
            assertNotEquals(missing.getPixel(460, 400), complete.getPixel(460, 400))
        } finally {
            missing.recycle()
            complete.recycle()
        }
    }
}
