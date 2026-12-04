package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

private sealed interface InlineStatus {
    data object Loading : InlineStatus
    data object Ready : InlineStatus
    data class Failed(val code: Int? = null) : InlineStatus
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MangoInAppVideoPlayer(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val applicationId = context.packageName
    val origin = remember(applicationId) { MangoVideoUrl.origin(applicationId) }
    val document = remember(url, applicationId) {
        MangoVideoUrl.videoId(url)?.let { MangoVideoUrl.iframeDocument(it, applicationId) }
    }
    if (document == null || origin == null) {
        Text("Ten materiał nie obsługuje odtwarzania w aplikacji.",
            style = MaterialTheme.typography.bodySmall)
        return
    }

    var attempt by remember(url) { mutableIntStateOf(0) }
    key(url, attempt) {
        var status by remember { mutableStateOf<InlineStatus>(InlineStatus.Loading) }
        LaunchedEffect(Unit) {
            delay(18_000L)
            if (status == InlineStatus.Loading) status = InlineStatus.Failed()
        }
        val failure = status as? InlineStatus.Failed
        if (failure != null) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(youtubePlaybackMessage(failure.code), modifier = Modifier.testTag("exercise_video_error"))
                if (failure.code !in setOf(100, 101, 150)) {
                    TextButton(onClick = { attempt++ }) { Text("Spróbuj ponownie w FITMango") }
                }
            }
        } else {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AndroidView(
                    modifier = Modifier.fillMaxWidth().height(220.dp).testTag("exercise_video_player"),
                    factory = { owner ->
                        val host = FrameLayout(owner)
                        val web = try {
                            WebView(owner)
                        } catch (_: RuntimeException) {
                            status = InlineStatus.Failed()
                            return@AndroidView host
                        }
                        host.addView(web, FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                        ))
                        web.apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.mediaPlaybackRequiresUserGesture = true
                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView, title: String?) {
                                    val signal = title ?: return
                                    if (signal.startsWith(MangoVideoUrl.ERROR_TITLE_PREFIX)) {
                                        status = InlineStatus.Failed(
                                            signal.removePrefix(MangoVideoUrl.ERROR_TITLE_PREFIX).toIntOrNull()
                                        )
                                    } else if (signal == MangoVideoUrl.READY_TITLE && status == InlineStatus.Loading) {
                                        status = InlineStatus.Ready
                                    }
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                                    request.isForMainFrame
                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) status = InlineStatus.Failed()
                                }
                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                                    if (request.isForMainFrame) status = InlineStatus.Failed()
                                }
                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    (view.parent as? ViewGroup)?.removeView(view)
                                    view.destroy()
                                    status = InlineStatus.Failed()
                                    return true
                                }
                            }
                            // The HTML is local; this base URL identifies FITMango as the iframe's client.
                            loadDataWithBaseURL("$origin/", document, "text/html", "UTF-8", null)
                        }
                        host
                    },
                    update = {},
                    onRelease = { host ->
                        val web = host.getChildAt(0) as? WebView
                        if (web != null) {
                            host.removeView(web)
                            web.stopLoading()
                            web.onPause()
                            web.destroy()
                        }
                    }
                )
                if (status == InlineStatus.Loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Ładowanie odtwarzacza YouTube…", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
