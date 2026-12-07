package com.example.viewmodel

import java.net.URI
import java.util.Locale

/** A library filter only; recipe categories and original import metadata stay unchanged. */
enum class RecipeLibrarySource(val label: String) {
    ALL("Wszystkie źródła"),
    INSTAGRAM("Instagram"),
    COOKIDOO("Cookidoo"),
    OTHER("Inne źródła");

    companion object {
        private val cookidooDomain = Regex("""(?:[a-z0-9-]+\.)*cookidoo\.(?:com|[a-z]{2}|(?:com|co)\.[a-z]{2}|international)""")

        fun classify(source: String): RecipeLibrarySource {
            val value = source.trim().lowercase(Locale.ROOT)
            when (value) {
                "instagram" -> return INSTAGRAM
                "cookidoo", "cookido" -> return COOKIDOO
            }
            val uri = runCatching { URI(if ("://" in value) value else "https://$value") }.getOrNull()
                ?: return OTHER
            if (uri.scheme !in setOf("http", "https") || uri.userInfo != null) return OTHER
            val host = uri.host?.trimEnd('.') ?: return OTHER
            return when {
                host == "instagr.am" || host == "instagram.com" || host.endsWith(".instagram.com") -> INSTAGRAM
                cookidooDomain.matches(host) -> COOKIDOO
                else -> OTHER
            }
        }
    }
}
