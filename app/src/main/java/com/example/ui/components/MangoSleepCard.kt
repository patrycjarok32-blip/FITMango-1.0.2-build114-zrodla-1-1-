package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One opt-in expander within the existing recovery card, no extra navigation or surveys. */
@Composable
internal fun MangoSleepCard(data: SportsData, today: LocalDate, workouts: List<WorkoutSession>) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf(MangoSleepPreferences.read(context)) }
    val session by MangoSleepPlayback.session.collectAsState()
    val message by MangoSleepPlayback.message.collectAsState()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Mango Sen 🌙", style = MaterialTheme.typography.titleMedium)
            Text(if (session?.running == true) "Dźwięki odtwarzają się w tle" else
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
    var preset by remember { mutableStateOf(MangoSleepPreferences.preset(context)) }
    var mixerOpen by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(session?.startedAt) {
        now = SystemClock.elapsedRealtime()
        while (session?.running == true) {
            delay(500)
            now = SystemClock.elapsedRealtime()
        }
    }
    val trends by produceState<MangoSleepSupport.Trends?>(null, data, today, workouts, saved) {
        value = withContext(Dispatchers.Default) { MangoSleepSupport.trends(data, today, workouts, saved, Instant.now()) }
    }

    // Locally dim the controls; the rest of FITMango's Tropical theme stays unchanged.
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFC3B6FC), onPrimary = Color(0xFF25203A),
        secondary = Color(0xFF95D8C9), surface = Color(0xFF1A233B), onSurface = Color(0xFFEDF0F7),
        onSurfaceVariant = Color(0xFFD1D7E5), surfaceVariant = Color(0xFF283550))) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().testTag("mango_sleep_night")) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Wieczorny rytuał", style = MaterialTheme.typography.titleMedium)
                val reminderTime = MangoSleepSupport.reminderTime(saved)
                Text("Plan: ${saved.bedtime} → ${saved.wakeTime} • wyciszenie od $reminderTime")
                Text("Przygaś światło. Przygotuj rzeczy na jutro, wybierz spokojne czytanie lub prysznic. Potem odłóż telefon; nie zmuszaj się do zaśnięcia.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { settingsOpen = !settingsOpen }, modifier = Modifier.testTag("mango_sleep_settings")) {
                    Text(if (settingsOpen) "Zwiń ustawienia" else "Ustaw godziny i przypomnienie")
                }
                if (settingsOpen) {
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
                Text("Dźwięki do zasypiania", style = MaterialTheme.typography.titleSmall)
                Text("Offline, spokojnie i cicho. Działają po wygaszeniu ekranu. Ustaw niską głośność multimediów.",
                    style = MaterialTheme.typography.bodySmall)
                val running = session?.running == true
                val mix = session?.preset?.mix ?: preset.mix
                Text("Timer: ${session?.preset?.timerMinutes ?: preset.timerMinutes} min • wyciszenie: ${session?.preset?.fadeMinutes ?: preset.fadeMinutes} min")
                session?.let {
                    Text("Pozostało ${MangoSleepSupport.formatRemaining(it.remaining(now))}",
                        modifier = Modifier.testTag("mango_sleep_remaining"))
                    if (it.preset.breathing && it.elapsed(now) < 300_000L && running) {
                        Text(MangoSleepSupport.breathCue(it.elapsed(now)), style = MaterialTheme.typography.titleSmall)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = {
                        if (running) MangoSleepPlayback.pause(context) else MangoSleepPlayback.play(context, preset)
                    }, modifier = Modifier.weight(1f).testTag("mango_sleep_play")) {
                        Text(if (running) "Pauza" else if (session != null) "Wznów" else "Odtwórz")
                    }
                    if (session != null) OutlinedButton(onClick = { MangoSleepPlayback.stop(context) },
                        modifier = Modifier.testTag("mango_sleep_stop")) { Text("Zakończ") }
                }
                TextButton(onClick = { mixerOpen = !mixerOpen }, modifier = Modifier.testTag("mango_sleep_mixer")) {
                    Text(if (mixerOpen) "Zwiń mikser" else "Mikser, timer i ulubione")
                }
                if (mixerOpen) {
                    MangoSound.entries.forEach { sound ->
                        Text("${sound.label} • ${(mix.level(sound) * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                        Slider(value = mix.level(sound), onValueChange = { value ->
                            val changed = mix.with(sound, value)
                            preset = preset.copy(mix = changed)
                            MangoSleepPlayback.changeMix(changed)
                        }, valueRange = 0f..1f, modifier = Modifier.fillMaxWidth()
                            .semantics { contentDescription = "Głośność: ${sound.label}" }.testTag("mango_sleep_mix_" + sound.name))
                    }
                    Text("Zakończ po:")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(MangoSleepSupport.timerOptions) { minutes ->
                            FilterChip(selected = preset.timerMinutes == minutes, enabled = session == null,
                                onClick = { preset = preset.copy(timerMinutes = minutes, fadeMinutes = preset.fadeMinutes.coerceAtMost(minutes)) },
                                label = { Text("$minutes min") })
                        }
                    }
                    Text("Stopniowe wyciszenie:")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(MangoSleepSupport.fadeOptions) { minutes ->
                            FilterChip(selected = preset.fadeMinutes == minutes, enabled = session == null && minutes <= preset.timerMinutes,
                                onClick = { preset = preset.copy(fadeMinutes = minutes) }, label = { Text(if (minutes == 0) "Brak" else "$minutes min") })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Delikatne prowadzenie oddechu (pierwsze 5 min)", Modifier.weight(1f))
                        Switch(preset.breathing, { preset = preset.copy(breathing = it) }, enabled = session == null)
                    }
                    OutlinedButton(onClick = {
                        try { MangoSleepPreferences.savePreset(context, preset); formMessage = "Zapisano Twój miks." }
                        catch (_: Exception) { formMessage = "Nie udało się zapisać miksu." }
                    }, modifier = Modifier.testTag("mango_sleep_save_mix")) { Text("Zapisz mój miks") }
                    formMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                OutlinedButton(enabled = session == null, onClick = {
                    MangoSleepPlayback.play(context, preset, guideOnly = true)
                }, modifier = Modifier.testTag("mango_sleep_breath")) { Text("5 min spokojnego oddechu") }
                Text("Narastający i opadający, delikatny szum to wskazówka rytmu. Oddychaj swobodnie; przerwij przy dyskomforcie.",
                    style = MaterialTheme.typography.bodySmall)
                message?.let { Text(it) }
                HorizontalDivider()
                Text("Po pobudce • dane z zegarka", style = MaterialTheme.typography.titleSmall)
                Text(trends?.durationText ?: "Sprawdzam zapisane odczyty…", modifier = Modifier.testTag("mango_sleep_trend"))
                Text(trends?.regularityText ?: "Regularność: brak odczytu.", style = MaterialTheme.typography.bodySmall)
                trends?.trainingText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text("Początek i koniec sesji snu z Health Connect, nie dokładny moment zaśnięcia. Brak odczytu nie jest brakiem snu. To wskazówki, nie diagnoza.",
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
