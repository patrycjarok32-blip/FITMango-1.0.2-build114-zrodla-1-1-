package com.example.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.viewmodel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MonthlySportPostcardCard(data: SportsData, workouts: List<WorkoutSession>, today: LocalDate) {
    CollapsibleMangoCard("Pocztówka z miesiąca", "sport_monthly_postcard") {
        MonthlySportPostcardContent(data, workouts, today)
    }
}

@Composable
private fun MonthlySportPostcardContent(data: SportsData, workouts: List<WorkoutSession>, today: LocalDate) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var previous by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.from(today).minusMonths(if (previous) 1L else 0L)
    val snapshot by produceState<MonthlySportPostcard?>(null, data, workouts, today, month) {
        value = withContext(Dispatchers.Default) {
            val facts = CompletedSportFacts.rows(data, workouts, month.atDay(1), minOf(today, month.atEndOfMonth()))
            MonthlySportPostcard.from(month, facts)
        }
    }
    val preview = snapshot?.takeIf { it.month == month }
    var pendingSave by remember { mutableStateOf<MonthlySportPostcard?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val selected = pendingSave
        pendingSave = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (selected == null) {
            status = "Wybierz Zapisz PNG ponownie, żeby potwierdzić podgląd."
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "w")).use { writePostcard(selected, it) }
                }
                status = "Pocztówka zapisana."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "Nie udało się zapisać pocztówki." }
            finally { busy = false }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!previous, { previous = false; status = null }, enabled = !busy && pendingSave == null,
            label = { Text("Ten miesiąc") })
        FilterChip(previous, { previous = true; status = null }, enabled = !busy && pendingSave == null,
            label = { Text("Poprzedni") })
    }
    if (preview == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else {
        key(preview) { SportPostcardPreview(preview) }
        Text("Podgląd i plik zawierają tylko podsumowanie sportowe. Aplikacja niczego sama nie udostępnia.",
            style = MaterialTheme.typography.bodySmall)
        val exportEnabled = preview.hasActivity && !busy && pendingSave == null
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = exportEnabled, modifier = Modifier.testTag("sport_postcard_save"), onClick = {
                status = null
                pendingSave = preview
                try { savePicker.launch(preview.fileName) }
                catch (_: Exception) {
                    pendingSave = null
                    status = "Nie ma dostępnej aplikacji do zapisu pliku."
                }
            }) { Text("Zapisz PNG") }
            Button(enabled = exportEnabled, modifier = Modifier.testTag("sport_postcard_share"), onClick = {
                status = null
                busy = true
                scope.launch {
                    try {
                        val uri = withContext(Dispatchers.IO) { preparePostcardShare(context, preview) }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newUri(context.contentResolver, "Pocztówka FITMango", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, "Udostępnij pocztówkę"))
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "Nie udało się otworzyć udostępniania." }
                    finally { busy = false }
                }
            }) { Text("Udostępnij") }
        }
    }
    status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

private fun preparePostcardShare(context: Context, postcard: MonthlySportPostcard): android.net.Uri {
    val dir = File(context.cacheDir, "sport_postcards").apply { mkdirs() }
    check(dir.isDirectory)
    val now = System.currentTimeMillis()
    dir.listFiles()?.filter { now - it.lastModified() > 24 * 60 * 60 * 1000L }?.forEach { it.delete() }
    val file = File.createTempFile("FITMango-sport-${postcard.month}-", ".png", dir)
    try {
        file.outputStream().use { writePostcard(postcard, it) }
        return FileProvider.getUriForFile(context, "${context.packageName}.nutrition_labels", file)
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

@Composable
private fun SportPostcardPreview(postcard: MonthlySportPostcard) {
    val image by produceState<ImageBitmap?>(null, postcard) {
        value = withContext(Dispatchers.Default) { renderSportPostcard(postcard, 540).asImageBitmap() }
    }
    val description = buildList {
        add("Pocztówka sportowa FITMango, ${postcard.heading}.")
        addAll(postcard.metrics().map { (label, count) -> "$label: $count." })
        if (!postcard.hasActivity) add("Brak zapisanych treningów siłowych lub biegów.")
    }.joinToString(" ")
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large)) {
        val ready = image
        if (ready == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Image(bitmap = ready, contentDescription = description,
            modifier = Modifier.fillMaxSize().testTag("sport_postcard_preview"))
    }
}
