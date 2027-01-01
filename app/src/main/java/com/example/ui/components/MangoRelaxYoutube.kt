package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.sleep.MangoRelaxSource
import com.example.sleep.MangoRelaxYoutubeSupport

/** Open a YouTube link, preferring its installed app; use browser if unavailable. */
private fun openRelaxLink(context: Context, link: String): Boolean {
    val url = Uri.parse(link)
    fun open(packageName: String?): Boolean = try {
        val intent = Intent(Intent.ACTION_VIEW, url)
        if (packageName != null) intent.setPackage(packageName)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) { false }
    catch (_: SecurityException) { false }
    return open("com.google.android.youtube") || open(null)
}

@Composable
internal fun MangoRelaxYoutubePanel(
    source: MangoRelaxSource,
    onSelect: (MangoRelaxSource) -> Unit,
    beforeOpen: () -> Unit,
    offlineActive: Boolean,
    onStopOffline: () -> Unit
) {
    val context = LocalContext.current
    var more by rememberSaveable(source.name) { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    MangoRelaxSource.entries.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { kind ->
                FilterChip(selected = source == kind, onClick = {
                    more = false
                    error = false
                    onSelect(kind)
                }, label = { Text(kind.label) }, modifier = Modifier.weight(1f)
                    .testTag("mango_relax_source_" + kind.name))
            }
        }
    }
    if (source == MangoRelaxSource.OFFLINE) return
    if (offlineActive) {
        Text("Sesja offline nadal trwa. Otwarcie YouTube ją zakończy.", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = onStopOffline, modifier = Modifier.testTag("mango_relax_stop_offline")) {
            Text("Zakończ sesję offline")
        }
    }
    Text(when (source) {
        MangoRelaxSource.MEDITATION -> "Medytacje prowadzone • polski głos"
        MangoRelaxSource.STORY -> "Opowieści do snu • szukaj ludzkiego lektora"
        MangoRelaxSource.NATURE -> "Nagrania natury • szukaj bez muzyki"
        MangoRelaxSource.OFFLINE -> ""
    }, style = MaterialTheme.typography.titleMedium)
    val featured = MangoRelaxYoutubeSupport.recommended(source)
    if (featured.isNotEmpty()) {
        Text(if (source == MangoRelaxSource.STORY) "Polecany kanał" else "Polecane nagrania",
            style = MaterialTheme.typography.titleSmall)
        featured.forEach { item ->
            Button(onClick = {
                beforeOpen()
                error = !openRelaxLink(context, item.url)
            }, modifier = Modifier.fillMaxWidth().testTag("mango_relax_direct_" + item.id)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.bodyLarge)
                        Text(item.hint, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("▶", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        HorizontalDivider()
    }
    Text("Wyszukiwanie w YouTube • wybierasz nagranie i sprawdzasz, czy Ci odpowiada.",
        style = MaterialTheme.typography.bodySmall)
    val topics = MangoRelaxYoutubeSupport.forSource(source)
    (if (more) topics else topics.take(3)).forEach { topic ->
        OutlinedButton(onClick = {
            beforeOpen()
            error = !openRelaxLink(context, topic.url)
        }, modifier = Modifier.fillMaxWidth().testTag("mango_relax_youtube_" + topic.id)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(topic.title, style = MaterialTheme.typography.bodyLarge)
                    Text(topic.hint, style = MaterialTheme.typography.bodySmall)
                }
                Text("▶", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    if (topics.size > 3) TextButton(onClick = { more = !more }, modifier = Modifier.testTag("mango_relax_youtube_more")) {
        Text(if (more) "Pokaż mniej" else "Więcej tematów (+${topics.size - 3})")
    }
    if (error) Text("Nie można otworzyć YouTube. Sprawdź, czy masz przeglądarkę lub aplikację YouTube.",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("mango_relax_youtube_error"))
    Text("Polecane prowadzą do filmu lub kanału, pozostałe do wyszukiwania. Potrzebny internet. Reklamy, odtwarzanie przy wygaszonym ekranie i timer zależą od YouTube; timer Mango Sen nie steruje YouTube.",
        style = MaterialTheme.typography.labelSmall)
}
