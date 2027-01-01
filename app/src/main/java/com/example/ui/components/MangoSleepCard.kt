package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.reminders.HabitNotifications
import com.example.reminders.ReminderSupport
import com.example.sleep.*
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutSession
import java.time.LocalDate
import kotlinx.coroutines.delay

/** One opt-in expander within the existing recovery card, no extra navigation or surveys. */
@Composable
internal fun MangoSleepCard(data: SportsData, today: LocalDate, workouts: List<WorkoutSession>) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf(MangoSleepPreferences.read(context)) }
    val session by MangoSleepPlayback.session.collectAsState()
    val message by MangoSleepPlayback.message.collectAsState()
    val narration by MangoNarrationPlayback.session.collectAsState()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Mango Sen 🌙", style = MaterialTheme.typography.titleMedium)
            Text(if (narration != null) "Narracja • odtwarzanie" else if (session?.running == true) "Dźwięki odtwarzają się w tle" else
                if (session != null) "Dźwięki • pauza" else "Wyciszenie, dźwięki i regularny sen",
                style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("mango_sleep_expand")) {
            Text(if (expanded) "Zwiń" else "Rozwiń")
        }
    }
    if (!expanded) return

    var bedtime by rememberSaveable(saved.bedtime) { mutableStateOf(saved.bedtime) }
    var wake by rememberSaveable(saved.wakeTime) { mutableStateOf(saved.wakeTime) }
    var reminder by rememberSaveable(saved.reminderEnabled) { mutableStateOf(saved.reminderEnabled) }
    var allowed by remember { mutableStateOf(HabitNotifications.allowed(context)) }
    var formMessage by remember { mutableStateOf<String?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted && HabitNotifications.allowed(context)
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        allowed = HabitNotifications.allowed(context)
    }
    var favorite by remember { mutableStateOf(MangoSleepPreferences.preset(context)) }
    var preset by remember { mutableStateOf(session?.preset?.takeIf { it.mix.hasSound() } ?: favorite) }
    var moreScenes by rememberSaveable { mutableStateOf(false) }
    var sourceName by rememberSaveable { mutableStateOf(MangoRelaxSource.MEDITATION.name) }
    val source = MangoRelaxSource.entries.firstOrNull { it.name == sourceName } ?: MangoRelaxSource.MEDITATION
    var nightTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var awakeningMinutes by rememberSaveable { mutableIntStateOf(10) }
    var visualStart by remember { mutableStateOf<Long?>(null) }
    var mixerOpen by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(session?.startedAt, visualStart) {
        now = SystemClock.elapsedRealtime()
        while (session?.running == true || visualStart != null) {
            delay(if (visualStart != null || session?.preset?.breathing == true) 100 else 500)
            now = SystemClock.elapsedRealtime()
            if (visualStart?.let { now - it >= 300_000L } == true) visualStart = null
        }
    }

    // Locally dim the controls; the rest of FITMango's Tropical theme stays unchanged.
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFC3B6FC), onPrimary = Color(0xFF25203A),
        secondary = Color(0xFF95D8C9), surface = Color(0xFF1A233B), onSurface = Color(0xFFEDF0F7),
        onSurfaceVariant = Color(0xFFD1D7E5), surfaceVariant = Color(0xFF283550))) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().testTag("mango_sleep_night")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Strefa relaksu", style = MaterialTheme.typography.titleLarge)
                val stopOffline = {
                    if (MangoSleepPlayback.session.value != null) MangoSleepPlayback.stop(context)
                    if (MangoNarrationPlayback.session.value != null) MangoNarrationPlayback.stop(context)
                    visualStart = null
                    nightTitle = null
                }
                MangoRelaxYoutubePanel(source, onSelect = { sourceName = it.name },
                    beforeOpen = stopOffline, offlineActive = session != null || narration != null || visualStart != null,
                    onStopOffline = stopOffline)
                if (source == MangoRelaxSource.OFFLINE) {
                    // Local sound and TTS features remain available, separate from YouTube.
                    val silentGuideBusy = visualStart != null
                    val narrationBusy = narration != null
                    val canStartNight = !narrationBusy && !silentGuideBusy
                    Button(enabled = canStartNight, onClick = {
                        if (session == null) {
                            val next = MangoNightSupport.goodnight(favorite)
                            MangoSleepPlayback.play(context, next)
                        }
                        nightTitle = "Dobranoc"
                    }, modifier = Modifier.fillMaxWidth().testTag("mango_goodnight")) {
                        Text(if (session == null) "☾ Tryb Dobranoc" else "☾ Otwórz ciemny ekran")
                    }
                    if (session == null) Text("Odtwórz ulubiony miks • ${favorite.timerMinutes} min • przygaszony ekran",
                        style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Pobudka w nocy", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        listOf(10, 15).forEach { minutes ->
                            FilterChip(selected = awakeningMinutes == minutes, enabled = session == null && canStartNight,
                                onClick = { awakeningMinutes = minutes }, label = { Text("$minutes min") },
                                modifier = Modifier.testTag("mango_awakening_duration_$minutes"))
                        }
                    }
                    OutlinedButton(enabled = session == null && canStartNight, onClick = {
                        val next = MangoNightSupport.awakening(awakeningMinutes)
                        MangoSleepPlayback.play(context, next)
                        nightTitle = "Spokojny powrót do odpoczynku"
                    }, modifier = Modifier.fillMaxWidth().testTag("mango_night_awakening")) {
                        Text("Włącz bardzo cichy miks")
                    }
                    Text("Wybierz swój dźwięk • offline", style = MaterialTheme.typography.bodySmall)
                    val running = session?.running == true
                    val mix = session?.preset?.mix ?: preset.mix
                    val guideOnly = session?.preset?.let { it.breathing && !it.mix.hasSound() } == true
                    val canChooseScene = !guideOnly && visualStart == null && !narrationBusy
                    val selectedScene = MangoRelaxScene.forMix(mix)
                    Text(if (guideOnly) "Spokojny oddech" else selectedScene?.title ?: "Twój miks",
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("mango_relax_now"))
                    val shownPreset = session?.preset ?: preset
                    Text("Timer: ${shownPreset.timerMinutes} min • wyciszenie: ${shownPreset.fadeMinutes} min",
                        style = MaterialTheme.typography.bodySmall)
                    session?.let { current ->
                        val remaining = current.remaining(now)
                        Text((if (running) "Pozostało " else "Pauza • ") + MangoSleepSupport.formatRemaining(remaining),
                            modifier = Modifier.testTag("mango_sleep_remaining"), style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator(progress = { (1f - remaining.toFloat() / current.totalMillis.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)))
                        if (running && current.preset.fadeMinutes > 0 && remaining <= current.preset.fadeMinutes * 60_000L)
                            Text("Stopniowe wyciszanie…", style = MaterialTheme.typography.bodySmall)
                        if (current.preset.breathing && current.elapsed(now) < 300_000L && running)
                            RelaxBreathingCue(current.elapsed(now))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(enabled = visualStart == null && !narrationBusy, onClick = {
                            if (running) MangoSleepPlayback.pause(context) else MangoSleepPlayback.play(context, preset)
                        }, modifier = Modifier.weight(1f).testTag("mango_sleep_play")) {
                            Text(if (running) "Pauza" else if (session != null) "Wznów" else "Odtwórz miks")
                        }
                        if (session != null) OutlinedButton(onClick = { MangoSleepPlayback.stop(context) },
                            modifier = Modifier.testTag("mango_sleep_stop")) { Text("Zakończ") }
                    }
                    Text("Czas relaksu", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(listOf(15, 30, 45, 60, 5, 10, 20, 90, 120)) { minutes ->
                            FilterChip(selected = shownPreset.timerMinutes == minutes, enabled = session == null,
                                onClick = { preset = preset.copy(timerMinutes = minutes, fadeMinutes = preset.fadeMinutes.coerceAtMost(minutes)) },
                                label = { Text("$minutes min") }, modifier = Modifier.testTag("mango_relax_timer_$minutes"))
                        }
                    }
                    Text(if (session == null) "Dotknij sceny, aby odtworzyć." else
                        if (guideOnly) "Zakończ oddech, aby wybrać scenę." else "Dotknij sceny, aby zmienić dźwięk bez resetowania timera.",
                        style = MaterialTheme.typography.bodySmall)
                    (if (moreScenes) MangoRelaxScene.entries else MangoRelaxScene.entries.take(4)).chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { scene ->
                                RelaxSceneTile(scene,selectedScene == scene,canChooseScene,
                                    if (session == null) "Odtwórz" else "Zmień miks", onClick = {
                                        preset = preset.copy(mix = scene.mix)
                                        if (session == null) MangoSleepPlayback.play(context, preset)
                                        else MangoSleepPlayback.changeMix(scene.mix)
                                    }, modifier = Modifier.weight(1f))
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    TextButton(onClick = { moreScenes = !moreScenes }, modifier = Modifier.testTag("mango_relax_more_scenes")) {
                        Text(if (moreScenes) "Mniej scen" else "Więcej dźwięków (+2)")
                    }
                    OutlinedButton(enabled = session == null && visualStart == null, onClick = {
                        preset = favorite
                    }, modifier = Modifier.testTag("mango_relax_favorite")) { Text("♡ Wczytaj mój miks") }
                    TextButton(onClick = { mixerOpen = !mixerOpen }, modifier = Modifier.testTag("mango_sleep_mixer")) {
                        Text(if (mixerOpen) "Zwiń mikser" else "Mikser, timer i ulubione")
                    }
                    if (mixerOpen) {
                        Text("Dźwięki • osobna głośność", style = MaterialTheme.typography.titleSmall)
                        MangoSound.entries.forEach { sound ->
                            Text("${sound.label} • ${(mix.level(sound) * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                            Slider(value = mix.level(sound), onValueChange = { value ->
                                val changed = mix.with(sound, value)
                                preset = preset.copy(mix = changed)
                                MangoSleepPlayback.changeMix(changed)
                            }, enabled = !guideOnly, valueRange = 0f..1f, modifier = Modifier.fillMaxWidth()
                                .semantics { contentDescription = "Głośność: ${sound.label}" }.testTag("mango_sleep_mix_" + sound.name))
                        }
                        Text("Stopniowe wyciszenie:")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(MangoSleepSupport.fadeOptions) { minutes ->
                                FilterChip(selected = shownPreset.fadeMinutes == minutes, enabled = session == null && minutes <= preset.timerMinutes,
                                    onClick = { preset = preset.copy(fadeMinutes = minutes) }, label = { Text(if (minutes == 0) "Brak" else "$minutes min") })
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Oddech z dźwiękiem (pierwsze 5 min)", Modifier.weight(1f))
                            Switch(preset.breathing, { preset = preset.copy(breathing = it) }, enabled = session == null)
                        }
                        OutlinedButton(enabled = !guideOnly, onClick = {
                            try {
                                val chosen = session?.preset ?: preset
                                MangoSleepPreferences.savePreset(context, chosen)
                                favorite = chosen
                                formMessage = "Zapisano Twój miks."
                            } catch (_: Exception) { formMessage = "Nie udało się zapisać miksu." }
                        }, modifier = Modifier.testTag("mango_sleep_save_mix")) { Text("Zapisz mój miks") }
                        formMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                    Text("Dźwięki działają przy wygaszonym ekranie. Ustaw niską głośność multimediów.",
                        style = MaterialTheme.typography.labelSmall)
                    message?.let { Text(it) }
                    HorizontalDivider()
                    Text("Spokojny oddech", style = MaterialTheme.typography.titleMedium)
                    val visual = visualStart
                    if (visual != null) {
                        val elapsed = (now - visual).coerceIn(0L, 300_000L)
                        RelaxBreathingCue(elapsed)
                        Text("Pozostało " + MangoSleepSupport.formatRemaining(300_000L - elapsed), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { visualStart = null }, modifier = Modifier.testTag("mango_relax_visual_stop")) {
                            Text("Zakończ oddech")
                        }
                    } else {
                        OutlinedButton(enabled = session == null && !narrationBusy, onClick = {
                            now = SystemClock.elapsedRealtime()
                            visualStart = now
                        }, modifier = Modifier.fillMaxWidth().testTag("mango_relax_visual_start")) { Text("5 min • bez dźwięku") }
                        OutlinedButton(enabled = session == null && !narrationBusy, onClick = {
                            MangoSleepPlayback.play(context, preset, guideOnly = true)
                        }, modifier = Modifier.fillMaxWidth().testTag("mango_sleep_breath")) { Text("5 min • z delikatnym szumem") }
                    }
                    Text("Koło rośnie przy wdechu i maleje przy wydechu. Oddychaj swobodnie, przerwij przy dyskomforcie.",
                        style = MaterialTheme.typography.labelSmall)
                    HorizontalDivider()
                    MangoNarrationLibrary(ambientBusy = session != null, silentGuideBusy = visualStart != null)
                }
                HorizontalDivider()
                Text("Wieczorny rytuał", style = MaterialTheme.typography.titleMedium)
                val reminderTime = MangoSleepSupport.reminderTime(saved)
                Text("Plan: ${saved.bedtime} → ${saved.wakeTime} • wyciszenie od $reminderTime")
                TextButton(onClick = { settingsOpen = !settingsOpen }, modifier = Modifier.testTag("mango_sleep_settings")) {
                    Text(if (settingsOpen) "Zwiń ustawienia" else "Ustaw godziny i przypomnienie")
                }
                if (settingsOpen) {
                    Text("Przygaś światło, przygotuj rzeczy na jutro i wybierz spokojne czytanie lub prysznic. Potem odłóż telefon.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(bedtime, { bedtime = it.take(5) }, singleLine = true,
                        label = { Text("Planowana pora snu (HH:mm)") }, modifier = Modifier.fillMaxWidth().testTag("mango_sleep_bed"))
                    OutlinedTextField(wake, { wake = it.take(5) }, singleLine = true,
                        label = { Text("Planowana pobudka (HH:mm)") }, modifier = Modifier.fillMaxWidth().testTag("mango_sleep_wake"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Przypomnij raz, godzinę przed snem", Modifier.weight(1f))
                        Switch(reminder, { reminder = it }, modifier = Modifier.testTag("mango_sleep_reminder"))
                    }
                    if (reminder) {
                        Text("Jedno lokalne powiadomienie, z uwzględnieniem ustawionych godzin ciszy. Android może je opóźnić.",
                            style = MaterialTheme.typography.bodySmall)
                        val alertTime = MangoSleepSupport.parseTime(bedtime)?.minusHours(1)
                        if (alertTime != null && ReminderSupport.quiet(alertTime, ReminderSupport.read(context)))
                            Text("Ta pora przypada w godzinach ciszy. Aby otrzymać alert, zmień godzinę snu lub ciszy w ustawieniach przypomnień.", style = MaterialTheme.typography.bodySmall)
                        if (!allowed) OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        }) { Text("Włącz powiadomienia") }
                    }
                    val valid = MangoSleepSupport.parseTime(bedtime) != null && MangoSleepSupport.parseTime(wake) != null
                    Button(enabled = valid, onClick = {
                        val denied = reminder && !allowed
                        val next = MangoSleepSettings(bedtime, wake, reminder && allowed)
                        try {
                            MangoSleepPreferences.save(context, next)
                            saved = next
                            reminder = next.reminderEnabled
                            formMessage = if (denied) "Godziny zapisane. Przypomnienie nieaktywne bez zgody telefonu." else "Zapisano."
                        } catch (_: Exception) { formMessage = "Nie udało się zapisać. Spróbuj ponownie." }
                    }, modifier = Modifier.testTag("mango_sleep_save")) { Text("Zapisz") }
                    if (!valid) Text("Podaj godzinę w formacie HH:mm.", style = MaterialTheme.typography.bodySmall)
                    formMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }

                HorizontalDivider()
                MangoSleepInsightsCard(data, today, workouts, saved)
            }
        }
    }
    nightTitle?.let { title ->
        MangoNightScreen(title, session, now, message, onDismiss = { nightTitle = null })
    }
}
