package com.example

import com.example.sleep.MangoRelaxSource
import com.example.sleep.MangoRelaxYoutubeSupport
import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class MangoRelaxYoutubeSupportTest {
    @Test fun onlineTopicsAreDistinctAndGroupedWithoutMixingOffline() {
        val topics = MangoRelaxYoutubeSupport.topics
        assertEquals(19, topics.size)
        assertEquals(topics.size, topics.map { it.id }.distinct().size)
        assertEquals(topics.size, topics.map { it.query }.distinct().size)
        assertEquals(6, MangoRelaxYoutubeSupport.forSource(MangoRelaxSource.MEDITATION).size)
        assertEquals(6, MangoRelaxYoutubeSupport.forSource(MangoRelaxSource.STORY).size)
        assertEquals(7, MangoRelaxYoutubeSupport.forSource(MangoRelaxSource.NATURE).size)
        assertTrue(MangoRelaxYoutubeSupport.forSource(MangoRelaxSource.OFFLINE).isEmpty())
        topics.filter { it.source != MangoRelaxSource.NATURE }.forEach {
            assertTrue(it.query.contains("po polsku") || it.query.contains("polskie radio"))
            assertTrue(it.query.contains("bez muzyki"))
        }
        MangoRelaxYoutubeSupport.forSource(MangoRelaxSource.NATURE).forEach {
            assertTrue(it.query.contains("no music"))
        }
    }

    @Test fun verifiedRecommendationsStayDistinctFromSearchAndIdentifyVideoOrChannel() {
        val meditation = MangoRelaxYoutubeSupport.recommended(MangoRelaxSource.MEDITATION)
        assertEquals(listOf("https://www.youtube.com/watch?v=o6gPmP20WrM",
            "https://www.youtube.com/watch?v=zYtEkZalKd4"), meditation.map { it.url })
        assertTrue(meditation.all { it.hint.contains("wersja bez muzyki") })
        val story = MangoRelaxYoutubeSupport.recommended(MangoRelaxSource.STORY).single()
        assertEquals("https://www.youtube.com/c/WolneLekturyYT", story.url)
        assertTrue(story.hint.contains("kanał"))
        assertTrue(MangoRelaxYoutubeSupport.recommended(MangoRelaxSource.NATURE).isEmpty())
        assertTrue(MangoRelaxYoutubeSupport.recommended(MangoRelaxSource.OFFLINE).isEmpty())
    }

    @Test fun everyTopicUsesOfficialEncodedYoutubeSearchNotAnUnverifiedVideo() {
        MangoRelaxYoutubeSupport.topics.forEach {
            val uri = URI(it.url)
            assertEquals("https", uri.scheme)
            assertEquals("www.youtube.com", uri.host)
            assertEquals("/results", uri.path)
            assertTrue(uri.rawQuery.startsWith("search_query="))
            assertEquals(it.query, URLDecoder.decode(uri.rawQuery.substringAfter("="), "UTF-8"))
        }
    }
}
