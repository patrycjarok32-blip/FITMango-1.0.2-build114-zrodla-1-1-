package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

object YoutubeEmbed {
    fun videoId(raw: String): String? = MangoVideoUrl.videoId(raw)
}

internal fun openWorkoutSpotify(context: Context): Boolean =
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/")).setPackage("com.spotify.music")
        )
    }.isSuccess

@Composable
fun EmbeddedYoutubeWorkout(
    url: String,
    modifier: Modifier = Modifier,
    offlineTechnique: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val online = rememberMangoOnline()
    val videoId = remember(url) { YoutubeEmbed.videoId(url) }
    var expandTechnique by remember(url) { mutableStateOf(false) }
    var showPlayer by remember(url) { mutableStateOf(true) }
    var launchProblem by remember(url) { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { showPlayer = false }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (offlineTechnique != null) {
            TextButton(onClick = {
                expandTechnique = !expandTechnique
                if (expandTechnique) showPlayer = false
            }) { Text(if (expandTechnique) "Ukryj technikę offline" else "Pokaż technikę offline") }
            if (expandTechnique) offlineTechnique()
        }
        when {
            videoId == null -> Text("Nie można odtworzyć tego linku. Sprawdź adres filmu YouTube.")
            !online -> Text("Film YouTube wymaga internetu.", style = MaterialTheme.typography.bodySmall)
            else -> {
                if (showPlayer) {
                    MangoInAppVideoPlayer(url, Modifier.fillMaxWidth())
                    Text("Film w aplikacji startuje bez dźwięku.", style = MaterialTheme.typography.bodySmall)
                } else {
                    TextButton(onClick = {
                        expandTechnique = false
                        showPlayer = true
                        launchProblem = null
                    }) { Text("Otwórz odtwarzacz w FITMango") }
                }
                TextButton(onClick = {
                    showPlayer = false
                    launchProblem = if (runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId")))
                    }.isSuccess) null else "Nie można otworzyć YouTube na tym urządzeniu."
                }) { Text("Otwórz w YouTube") }
                Text(
                    "Zewnętrzne YouTube może zatrzymać Spotify. FITMango nie steruje odtwarzaniem w innej aplikacji; możesz wznowić muzykę z panelu multimediów Androida.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        TextButton(onClick = {
            showPlayer = false
            launchProblem = if (openWorkoutSpotify(context)) null else "Nie udało się otworzyć aplikacji Spotify."
        }) { Text("Otwórz aplikację Spotify") }
        launchProblem?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
