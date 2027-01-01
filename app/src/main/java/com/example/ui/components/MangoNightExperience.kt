package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.sleep.*

/** Local window-only brightness; no system brightness or wake-screen permission, no auto-play. */
@Composable
internal fun MangoNightScreen(title: String, session: MangoSleepSession?, now: Long,
    message: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            val brightness = window?.attributes?.screenBrightness
            val dim = window?.attributes?.dimAmount
            if (window != null) {
                window.attributes = window.attributes.apply {
                    screenBrightness = .04f
                    dimAmount = .96f
                }
            }
            onDispose {
                if (window != null && brightness != null && dim != null) {
                    window.attributes = window.attributes.apply {
                        screenBrightness = brightness
                        dimAmount = dim
                    }
                }
            }
        }
        MaterialTheme(colorScheme = darkColorScheme(
            primary = Color(0xFFBAC5D8), onPrimary = Color(0xFF10141C),
            surface = Color(0xFF0B1018), onSurface = Color(0xFFC7CEDC),
            onSurfaceVariant = Color(0xFFB3BDCD), outline = Color(0xFF67758A))) {
            Box(Modifier.fillMaxSize().background(Color(0xFF080C13)).testTag("mango_night_screen"),
                contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().padding(24.dp).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("☾", color = Color(0xFFA5B6D0), style = MaterialTheme.typography.displayMedium)
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    if (session != null) {
                        Text(if (session.running) "Pozostało" else "Pauza", style = MaterialTheme.typography.bodySmall)
                        Text(MangoSleepSupport.formatRemaining(session.remaining(now)), style = MaterialTheme.typography.displaySmall)
                        if (session.running && session.preset.fadeMinutes > 0 &&
                            session.remaining(now) <= session.preset.fadeMinutes * 60_000L) Text("Łagodne wyciszanie…")
                        Button(onClick = {
                            if (session.running) MangoSleepPlayback.pause(context) else MangoSleepPlayback.play(context, session.preset)
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("mango_night_pause")) {
                            Text(if (session.running) "Pauza" else "Wznów")
                        }
                        OutlinedButton(onClick = {
                            MangoSleepPlayback.stop(context)
                            onDismiss()
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("mango_night_stop")) {
                            Text("Zakończ dźwięk")
                        }
                    } else Text(message ?: "Sesja zakończona.")
                    TextButton(onClick = onDismiss, modifier = Modifier.testTag("mango_night_close")) {
                        Text(if (session != null) "Wróć do panelu • dźwięk bez zmian" else "Wróć do panelu")
                    }
                    if (session?.running == true) Text("Możesz wygasić ekran. Timer zatrzyma dźwięk.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** One compact expandable library. Explicit narration and reading are separate; never speak on selection. */
@Composable
internal fun MangoNarrationLibrary(ambientBusy: Boolean, silentGuideBusy: Boolean) {
    val context = LocalContext.current
    val active by MangoNarrationPlayback.session.collectAsState()
    val message by MangoNarrationPlayback.message.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf(MangoNarrationCategory.GUIDED.name) }
    var selected by rememberSaveable { mutableStateOf(MangoNarration.MUSCLES.name) }
    var reading by rememberSaveable { mutableStateOf(false) }
    var showAllInCategory by rememberSaveable { mutableStateOf(false) }
    val kind = MangoNarrationCategory.entries.firstOrNull { it.name == category } ?: MangoNarrationCategory.GUIDED
    val options = remember(kind) { MangoNarration.entries.filter { it.category == kind } }
    val chosen = options.firstOrNull { it.name == selected } ?: options.first()
    val visible = if (showAllInCategory) options else options.take(3).let { if (chosen in it) it else it.take(2) + chosen }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Narracje offline • głos telefonu (TTS)", style = MaterialTheme.typography.titleMedium)
            Text(if (active != null) "Narracja • ${active?.narration?.title.orEmpty()}" else "Po polsku • ${MangoNarration.entries.size} sesji",
                style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("mango_narration_expand")) {
            Text(if (expanded) "Zwiń" else "Rozwiń")
        }
    }
    active?.let { current ->
        Text(if (current.loading) "Sprawdzam polski głos offline…" else
            "Czytanie: ${current.segment + 1}/${current.narration.segments.size}",
            modifier = Modifier.testTag("mango_narration_status"))
        OutlinedButton(onClick = { MangoNarrationPlayback.stop(context) },
            modifier = Modifier.fillMaxWidth().testTag("mango_narration_stop")) { Text("Zakończ narrację") }
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("mango_narration_message")) }
    if (!expanded) return
    Text("Wybierz sesję. Głos działa tylko z zainstalowanym polskim głosem offline Androida. Tekst jest dostępny zawsze.",
        style = MaterialTheme.typography.bodySmall)
    MangoNarrationCategory.entries.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            row.forEach { option ->
                val label = when (option) {
                    MangoNarrationCategory.GUIDED -> "Relaks"
                    MangoNarrationCategory.STORY -> "Opowieści"
                    MangoNarrationCategory.VISUALIZATION -> "Wizualizacje"
                    MangoNarrationCategory.MIND -> "Spokojne myśli"
                }
                FilterChip(selected = kind == option, onClick = {
                    category = option.name
                    selected = MangoNarration.entries.first { it.category == option }.name
                    reading = false
                    showAllInCategory = false
                }, label = { Text(label) }, modifier = Modifier.weight(1f)
                    .testTag("mango_narration_category_" + option.name))
            }
        }
    }
    Text("${options.size} ${if (options.size == 4) "narracje" else "narracji"} • ${kind.label}", style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("mango_narration_category_count"))
    visible.forEach { story ->
        OutlinedButton(onClick = { selected = story.name; reading = false },
            modifier = Modifier.fillMaxWidth().testTag("mango_narration_select_" + story.name)) {
            Text((if (chosen == story) "✓ " else "") + story.title)
        }
    }
    if (options.size > 3) TextButton(onClick = { showAllInCategory = !showAllInCategory },
        modifier = Modifier.testTag("mango_narration_more")) {
        Text(if (showAllInCategory) "Pokaż mniej" else "Pokaż pozostałe (${options.size - 3})")
    }
    Text(chosen.description, style = MaterialTheme.typography.bodySmall)
    if (ambientBusy || silentGuideBusy) Text("Najpierw zakończ poprzednią sesję relaksu.", style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(enabled = active == null && !ambientBusy && !silentGuideBusy, onClick = {
            MangoNarrationPlayback.play(context, chosen)
        }, modifier = Modifier.weight(1f).testTag("mango_narration_play")) { Text("Posłuchaj") }
        OutlinedButton(onClick = { reading = !reading }, modifier = Modifier.weight(1f).testTag("mango_narration_read")) {
            Text(if (reading) "Zwiń tekst" else "Czytaj")
        }
    }
    if (reading) Column(Modifier.fillMaxWidth().testTag("mango_narration_text"),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(chosen.title, style = MaterialTheme.typography.titleMedium)
        chosen.segments.forEach { Text(it.text, style = MaterialTheme.typography.bodyMedium) }
    }
    Text("Dla odpoczynku w wygodnym miejscu. Nie używaj podczas prowadzenia pojazdu; przerwij przy dyskomforcie.",
        style = MaterialTheme.typography.labelSmall)
}
