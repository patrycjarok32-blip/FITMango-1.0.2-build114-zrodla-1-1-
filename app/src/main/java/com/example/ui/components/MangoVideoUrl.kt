package com.example.ui.components

import java.net.URI
import java.util.Locale

/** Explicitly recognized public YouTube links; the original address is never loaded in a WebView. */
object MangoVideoUrl {
    private val idPattern = Regex("[A-Za-z0-9_-]{11}")
    private val applicationIdPattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val longHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com")

    fun videoId(raw: String): String? {
        val address = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (!address.scheme.equals("https", ignoreCase = true) || address.userInfo != null ||
            address.port !in setOf(-1, 443)
        ) return null
        val host = address.host?.lowercase(Locale.ROOT) ?: return null
        val segments = address.rawPath.orEmpty().trimStart('/').split('/')
        val candidate = when {
            host in setOf("youtu.be", "www.youtu.be") -> segments.singleOrNull()
            host in longHosts && address.rawPath == "/watch" -> address.rawQuery
                ?.split('&')
                ?.filter { it.startsWith("v=") }
                ?.singleOrNull()
                ?.substring(2)
            host in longHosts && segments.size == 2 && segments[0] in setOf("shorts", "live", "embed") -> segments[1]
            else -> null
        }
        return candidate?.takeIf(idPattern::matches)
    }

    fun embed(url: String): String? = videoId(url)?.let { "https://www.youtube.com/embed/$it" }

    internal fun origin(applicationId: String): String? =
        applicationId.takeIf(applicationIdPattern::matches)?.lowercase(Locale.ROOT)?.let { "https://$it" }

    internal const val READY_TITLE = "fitmango-player:ready"
    internal const val ERROR_TITLE_PREFIX = "fitmango-player:error:"

    /** A locally generated app-owned page provides the required Referer, not a spoofed YouTube origin. */
    internal fun iframeDocument(videoId: String, applicationId: String): String? {
        if (!idPattern.matches(videoId)) return null
        val origin = origin(applicationId) ?: return null
        return """
            <!doctype html>
            <html lang="pl">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <meta name="referrer" content="strict-origin-when-cross-origin">
              <title>FITMango</title>
              <style>html, body, #player {margin:0; width:100%; height:100%; background:#000;}</style>
            </head>
            <body>
              <div id="player"></div>
              <script>
                var player;
                function onYouTubeIframeAPIReady() {
                  player = new YT.Player('player', {
                    width: '100%', height: '100%', videoId: '$videoId',
                    playerVars: { origin: '$origin', autoplay: 0, playsinline: 1, rel: 0 },
                    events: {
                      onReady: function (event) {
                        event.target.mute();
                        document.title = '$READY_TITLE';
                      },
                      onError: function (event) {
                        document.title = '$ERROR_TITLE_PREFIX' + Number(event.data);
                      }
                    }
                  });
                }
              </script>
              <script async src="https://www.youtube.com/iframe_api"></script>
            </body>
            </html>
        """.trimIndent()
    }
}

internal fun youtubePlaybackMessage(code: Int?): String = when (code) {
    100 -> "Film jest prywatny albo został usunięty."
    101, 150 -> "Autor filmu nie zezwala na odtwarzanie poza YouTube."
    153 -> "YouTube nie dopuścił odtwarzacza w FITMango."
    else -> "Film nie uruchomił się w FITMango."
}
