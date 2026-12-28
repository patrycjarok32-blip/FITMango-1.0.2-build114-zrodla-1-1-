package com.example.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.BodyMeasurementEntity
import com.example.data.MealPlanEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** No generation or export until the person opens the preview. Save and share exactly that frozen text. */
@Composable
internal fun DietitianExportControl(
    today: LocalDate, range: Int,
    weights: List<WeightLogEntity>, measurements: List<BodyMeasurementEntity>,
    diary: List<HabitDay>, confirmations: List<EnergyConfirmation>,
    sports: SportsData, workouts: List<WorkoutSession>,
    breaks: List<DietBreak>, phases: List<ReductionPhase>, settings: EffectsSettings,
    energy: List<DailyEnergy> = emptyList(), meals: List<MealPlanEntity> = emptyList(),
    ingredients: List<RecipeIngredientEntity> = emptyList(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<DietitianHistoryReport?>(null) }
    var pendingSave by remember { mutableStateOf<DietitianHistoryReport?>(null) }
    var building by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val snapshot = pendingSave
        pendingSave = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (snapshot == null) {
            message = "Otwórz podgląd ponownie, aby zapisać raport."
            return@rememberLauncherForActivityResult
        }
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "w"))
                        .bufferedWriter(Charsets.UTF_8).use { it.write(snapshot.preview) }
                }
                message = "Raport zapisany."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Nie udało się zapisać raportu." }
            finally { saving = false }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        TextButton(
            enabled = !building && !saving && pendingSave == null,
            modifier = Modifier.testTag("dietitian_report_open"),
            onClick = {
                message = null
                building = true
                scope.launch {
                    try {
                        preview = withContext(Dispatchers.Default) {
                            DietitianHistoryReportSupport.build(today, range, weights, measurements,
                                diary, confirmations, sports, workouts, breaks, phases, settings,
                                energy, meals, ingredients)
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { message = "Nie udało się przygotować raportu." }
                    finally { building = false }
                }
            },
        ) { Text(if (building) "Przygotowuję raport…" else "Raport dla dietetyka • $range dni") }
        if (preview == null) message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
    preview?.let { snapshot ->
        DietitianExportPreview(snapshot, saving || pendingSave != null, message,
            onClose = { preview = null; message = null },
            onSave = {
                message = null
                pendingSave = snapshot
                try { savePicker.launch(snapshot.fileName) }
                catch (_: Exception) {
                    pendingSave = null
                    message = "Nie ma dostępnej aplikacji do zapisu pliku."
                }
            },
            onShare = {
                message = null
                try {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, snapshot.preview)
                    }
                    context.startActivity(Intent.createChooser(send, "Udostępnij raport dla dietetyka"))
                } catch (_: Exception) { message = "Nie udało się otworzyć udostępniania." }
            },
        )
    }
}

@Composable
internal fun DietitianExportPreview(
    report: DietitianHistoryReport,
    busy: Boolean,
    message: String?,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Raport dla dietetyka") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Podgląd całego pliku. Udostępnienie następuje tylko na Twoje polecenie.",
                    style = MaterialTheme.typography.bodySmall)
                SelectionContainer {
                    Text(report.preview, modifier = Modifier
                        .heightIn(max = 300.dp).verticalScroll(rememberScrollState())
                        .testTag("dietitian_report_preview"), style = MaterialTheme.typography.bodySmall)
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                Button(onClick = onSave, enabled = !busy, modifier = Modifier.testTag("dietitian_report_save")) {
                    Text("Zapisz TXT")
                }
                TextButton(onClick = onShare, enabled = !busy, modifier = Modifier.testTag("dietitian_report_share")) {
                    Text("Udostępnij")
                }
                TextButton(onClick = onClose, enabled = !busy) { Text("Zamknij") }
            }
        },
    )
}
