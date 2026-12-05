package com.example.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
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
import java.io.OutputStream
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
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().testTag("sport_postcard_preview")) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("FITMango  •  RAPORT SPORTOWY", style = MaterialTheme.typography.labelLarge)
                Text(preview.heading, style = MaterialTheme.typography.headlineSmall)
                preview.metrics().forEach { (label, value) ->
                    Column {
                        Text(label, style = MaterialTheme.typography.labelLarge)
                        Text(value, style = MaterialTheme.typography.titleLarge)
                    }
                }
                if (!preview.hasActivity) Text("Brak zapisanych treningów siłowych lub biegów w tym miesiącu.")
            }
        }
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

internal fun writePostcard(postcard: MonthlySportPostcard, output: OutputStream) {
    val bitmap = Bitmap.createBitmap(1080, 960, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(24, 31, 24))
        paint.color = Color.rgb(255, 176, 77)
        canvas.drawRoundRect(70f, 64f, 1010f, 210f, 42f, 42f, paint)
        fun text(value: String, x: Float, y: Float, size: Float, rgb: Int, bold: Boolean = true) {
            paint.color = rgb
            paint.textSize = size
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(value, x, y, paint)
        }
        val cream = Color.rgb(255, 247, 228)
        text("FITMango  •  RAPORT SPORTOWY", 105f, 151f, 43f, Color.rgb(42, 33, 22))
        text(postcard.heading, 95f, 320f, 78f, cream)
        postcard.metrics().forEachIndexed { i, (label, value) ->
            val top = 354f + 170 * i
            paint.color = Color.rgb(47, 60, 44)
            canvas.drawRoundRect(76f, top, 1000f, top + 144f, 28f, 28f, paint)
            text(label, 100f, top + 54f, 37f, cream, bold = false)
            text(value, 100f, top + 115f, 49f, Color.rgb(193, 233, 142))
        }
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
    } finally { bitmap.recycle() }
}
