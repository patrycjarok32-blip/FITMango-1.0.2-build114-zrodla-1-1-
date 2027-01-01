package com.example

import com.example.viewmodel.InstagramTreadmillImport
import com.example.viewmodel.InstagramWorkoutCaption
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class InstagramWorkoutCaptionTest {
    private val source = "https://www.instagram.com/reel/DfFaCmztDFu/"
    private val caption = "30-MINUTOWY TRENING\nMinuty 1–5 • Nachylenie 0–3% • Prędkość 3,5–4 km/h\n" +
        "Minuty 6–25 • Nachylenie 6–8% • Prędkość 4–4,5 km/h\nMinuty 26–30 • Nachylenie 0–3% • Prędkość 3–3,5 km/h"

    @Test fun sharedLinkWithTrackingAndPublicCaptionBuildsExactPreview() {
        val doc = Jsoup.parse("<html><head><meta property='og:url' content='$source'></head></html>")
        doc.head().appendElement("meta").attr("property", "og:description")
            .attr("content", "42 likes on Instagram: “$caption”")
        val actual = InstagramWorkoutCaption.extract(doc, source + "?hvrq=MXR5MnFxNGk0eGdrdQ==")
        assertEquals(caption, actual)
        assertEquals(30, InstagramTreadmillImport.parse(actual!!).durationHint)
        assertEquals(3, InstagramTreadmillImport.parse(actual).stages.size)
    }

    @Test fun loginOrOtherReelIsNotAValidCaption() {
        val doc = Jsoup.parse("<html><head><meta property='og:description' content='Log in to Instagram to see photos and videos.'></head></html>")
        assertNull(InstagramWorkoutCaption.extract(doc, source))
        doc.selectFirst("meta[property=og:description]")!!.attr("content", caption)
        doc.head().appendElement("link").attr("rel", "canonical").attr("href", "https://www.instagram.com/reel/different/")
        assertNull(InstagramWorkoutCaption.extract(doc, source))
        assertFalse(InstagramWorkoutCaption.samePost(source, "https://evil.example/reel/DfFaCmztDFu/"))
    }

    @Test fun explicitEnglishCaptionKeepsUnitsAndNoNumbersInvented() {
        val text = "10-minute walk\nMinutes 1–5 | Incline 1% | Speed 3 km/h\nMinutes 6–10 | Incline 4% | Speed 4 km/h"
        val result = InstagramTreadmillImport.parse(InstagramWorkoutCaption.clean(text)!!)
        assertEquals(10, result.durationHint)
        assertTrue(result.problems(10).isEmpty())
        assertEquals(4.0, result.stages.last().incline.low, 0.0)
        assertNull(InstagramWorkoutCaption.clean("A great day at the gym. Follow for more."))
    }
}
