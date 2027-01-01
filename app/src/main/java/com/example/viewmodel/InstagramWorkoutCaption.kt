package com.example.viewmodel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** Read only publicly exposed description metadata, never videos, audio, comments or credentials. */
internal object InstagramWorkoutCaption {
    fun samePost(a: String, b: String): Boolean {
        val first = InstagramTreadmillImport.sourceLink(a)?.trimEnd('/')?.substringAfterLast('/')
        val second = InstagramTreadmillImport.sourceLink(b)?.trimEnd('/')?.substringAfterLast('/')
        return first != null && first == second
    }

    /** Metadata may wrap the real caption in a social engagement heading. Preserve line breaks. */
    fun clean(raw: String): String? {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u2028', '\n')
            .replace('\u00a0', ' ').trim()
        val wrapper = Regex("""(?is)^.{0,300}?(?:on Instagram|na Instagramie)\s*:\s*["“„](.*)["”]\s*$""")
        val body = (wrapper.matchEntire(text)?.groupValues?.get(1) ?: text).trim()
        if (body.length !in 5..InstagramTreadmillImport.maxText ||
            !body.any { it.isLetter() } || classifyRecipeInput("Instagram", body) !is RecipeImportInput.Text) return null
        // Avoid returning a generic sign-in page or a caption with no explicit workout values.
        val hasWorkout = InstagramTreadmillImport.parse(body).stages.isNotEmpty() ||
            InstagramWorkoutImport.strength(body).rows.isNotEmpty() ||
            InstagramWorkoutImport.timed(body).rows.isNotEmpty() ||
            Regex("""(?i)\b(?:minuty|minut|minutes?)\s*\d+\s*[-–—−]\s*\d+""").containsMatchIn(body)
        return body.takeIf { hasWorkout }
    }

    fun extract(document: Document, requestedUrl: String): String? {
        val source = InstagramTreadmillImport.sourceLink(requestedUrl) ?: return null
        val ogUrl = document.selectFirst("meta[property=og:url]")?.attr("content").orEmpty()
        val canonical = document.selectFirst("link[rel=canonical]")?.attr("href").orEmpty()
        if (listOf(ogUrl, canonical).filter { it.isNotBlank() }.any { !samePost(it, source) }) return null
        val candidates = mutableListOf<String>()
        fun visit(value: Any?, depth: Int = 0) {
            if (depth > 6) return
            when (value) {
                is JSONArray -> for (index in 0 until minOf(value.length(), 25)) visit(value.opt(index), depth + 1)
                is JSONObject -> {
                    val url = value.optString("url").takeIf { it.isNotBlank() }
                    if (url == null || samePost(url, source)) {
                        listOf("description", "articleBody", "caption").forEach { field ->
                            (value.opt(field) as? String)?.let(candidates::add)
                        }
                    }
                    visit(value.opt("@graph"), depth + 1)
                }
            }
        }
        document.select("meta[property=og:description]").forEach { candidates.add(it.attr("content")) }
        document.select("script[type=application/ld+json]").take(10).forEach { script ->
            runCatching { visit(JSONTokener(script.data()).nextValue()) }
        }
        return candidates.mapNotNull(::clean).maxByOrNull { it.length }
    }

    suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        val source = InstagramTreadmillImport.sourceLink(url) ?: return@withContext null
        // One bounded request, no redirects, no accounts/tokens and no media downloads.
        val response = Jsoup.connect(source).timeout(8_000).maxBodySize(1_500_000)
            .followRedirects(false).execute()
        if (response.statusCode() != 200 || !samePost(response.url().toString(), source))
            return@withContext null
        extract(response.parse(), source)
    }
}
