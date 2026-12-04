package com.example

import com.example.ui.components.MangoVideoUrl
import com.example.ui.components.youtubePlaybackMessage
import org.junit.Assert.*
import org.junit.Test

class MangoVideoUrlTest {
    private val id = "dQw4w9WgXcQ"

    @Test fun watchShortAndEmbedLinksYieldTheExactValidatedId() {
        assertEquals(id, MangoVideoUrl.videoId("https://www.youtube.com/watch?feature=share&v=$id"))
        assertEquals(id, MangoVideoUrl.videoId("https://youtu.be/$id?si=abc"))
        assertEquals(id, MangoVideoUrl.videoId("https://m.youtube.com/shorts/$id"))
        assertEquals(id, MangoVideoUrl.videoId("https://www.youtube.com/embed/$id"))
        assertEquals("https://www.youtube.com/embed/$id", MangoVideoUrl.embed("https://youtu.be/$id"))
    }

    @Test fun lookalikeDomainsAndAmbiguousOrMalformedInputsCannotBecomePlayerUrls() {
        listOf(
            "http://youtu.be/$id",
            "https://www.youtube.com.evil.test/watch?v=$id",
            "https://example.com/watch?v=$id",
            "https://example.com@www.youtube.com/watch?v=$id",
            "https://www.youtube.com:1234/watch?v=$id",
            "https://www.youtube.com/watch?v=$id&v=AAAAAAAAAAA",
            "https://youtu.be/$id/other-path",
            "https://www.youtube.com/watch?v=%27%3C%2Fscript%3E"
        ).forEach { assertNull(it, MangoVideoUrl.videoId(it)) }
    }

    @Test fun iframeUsesAppIdentityDoesNotAutoplayAndMutesViaPlayerApi() {
        val html = MangoVideoUrl.iframeDocument(id, "com.example")!!
        assertEquals("https://com.example", MangoVideoUrl.origin("com.example"))
        assertTrue(html.contains("origin: 'https://com.example'"))
        assertTrue(html.contains("strict-origin-when-cross-origin"))
        assertTrue(html.contains("autoplay: 0"))
        assertTrue(html.contains("event.target.mute()"))
        assertTrue(html.contains("fitmango-player:ready"))
        assertTrue(html.contains("fitmango-player:error:"))
        assertNull(MangoVideoUrl.iframeDocument("bad' input", "com.example"))
        assertNull(MangoVideoUrl.iframeDocument(id, "example.com/path"))
    }

    @Test fun embeddingProhibitedAndClientIdentificationHaveDifferentMessages() {
        assertEquals(youtubePlaybackMessage(101), youtubePlaybackMessage(150))
        assertNotEquals(youtubePlaybackMessage(150), youtubePlaybackMessage(153))
        assertNotEquals(youtubePlaybackMessage(153), youtubePlaybackMessage(null))
    }
}
