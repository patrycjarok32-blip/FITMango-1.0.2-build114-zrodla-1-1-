package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.BodyPhotoCaptureDrafts
import com.example.ui.components.BodyPhotoFaceBand
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BodyPhotoCaptureSupportTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun source(width: Int = 400, height: Int = 200): File = BodyPhotoCaptureDrafts.create(context).also { file ->
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(200, 70, 25))
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        bitmap.recycle()
    }

    @Test fun normalizedFrameIsPortraitWithoutStretchAndMaskIsBurnedIntoOnlyTheApprovedCopy() {
        val raw = source()
        val normalized = BodyPhotoCaptureDrafts.normalize(context, raw)
        val masked = BodyPhotoCaptureDrafts.redact(context, normalized, BodyPhotoFaceBand(.10f, .20f))
        try {
            val before = requireNotNull(BitmapFactory.decodeFile(normalized.path))
            val after = requireNotNull(BitmapFactory.decodeFile(masked.path))
            try {
                assertEquals(150, before.width); assertEquals(200, before.height)
                assertEquals(before.width, after.width); assertEquals(before.height, after.height)
                val black = after.getPixel(50, 40)
                assertTrue(Color.red(black) < 8 && Color.green(black) < 8 && Color.blue(black) < 8)
                assertTrue(Color.red(before.getPixel(50, 40)) > 180)
                assertTrue(Color.red(after.getPixel(50, 100)) > 180)
            } finally { before.recycle(); after.recycle() }
        } finally { raw.delete(); normalized.delete(); masked.delete() }
    }

    @Test fun orientationAndCropAreAppliedBeforeResizingAndBandStaysInsideFrame() {
        val original = Bitmap.createBitmap(24, 40, Bitmap.Config.ARGB_8888)
        val rotated = BodyPhotoCaptureDrafts.orient(original, ExifInterface.ORIENTATION_ROTATE_90)
        try { assertEquals(40, rotated.width); assertEquals(24, rotated.height) }
        finally { if (rotated !== original) rotated.recycle(); original.recycle() }
        val frame = BodyPhotoCaptureDrafts.cropFrame(400, 200)
        assertEquals(125, frame.left); assertEquals(0, frame.top)
        assertEquals(150, frame.width); assertEquals(200, frame.height)
        val clamped = BodyPhotoFaceBand().move(1f).resize(.60f)
        assertEquals(.40f, clamped.top, .001f)
        assertEquals(.60f, clamped.height, .001f)
        assertEquals(1f, clamped.top + clamped.height, .001f)
    }

    @Test fun onlyOwnedTempFilesAreRemovedAndAbandonedOnesExpire() {
        val own = source()
        val old = source()
        val outside = File(context.filesDir, "fitmango-body-existing.jpg").apply { writeText("preserve") }
        try {
            assertTrue(old.setLastModified(System.currentTimeMillis() - 26L * 60 * 60 * 1000))
            BodyPhotoCaptureDrafts.purgeExpired(context)
            assertFalse(old.exists())
            assertTrue(own.exists())
            assertFalse(BodyPhotoCaptureDrafts.discard(context, Uri.fromFile(outside).toString()))
            assertFalse(BodyPhotoCaptureDrafts.discard(context, "content://gallery/123"))
            assertTrue(outside.exists())
            assertTrue(BodyPhotoCaptureDrafts.discard(context, BodyPhotoCaptureDrafts.uri(own)))
            assertFalse(own.exists())
        } finally { own.delete(); old.delete(); outside.delete() }
    }
}
