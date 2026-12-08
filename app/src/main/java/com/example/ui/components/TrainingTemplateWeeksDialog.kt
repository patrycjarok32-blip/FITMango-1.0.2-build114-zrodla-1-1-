package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.ImportedWorkoutTemplate
import com.example.viewmodel.SportPlan
import com.example.viewmodel.TrainingTemplateWeeks
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun TrainingTemplateWeeksDialog(
    name: String,
    templates: List<ImportedWorkoutTemplate>,
    firstDay: LocalDate,
    existing: List<SportPlan>,
    busy: Boolean,
    saveError: String?,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    if (templates.isEmpty()) return
    val block = TrainingTemplateWeeks.blockWeeks(templates)
    var weeks by rememberSaveable(name, block) { mutableIntStateOf(block) }
    var attempted by rememberSaveable(name, block) { mutableStateOf(false) }
    val preview = remember(templates, firstDay, weeks, existing) {
        TrainingTemplateWeeks.preview(templates, firstDay, weeks, existing)
    }
    val date = remember { DateTimeFormatter.ofPattern("dd.MM.uuuu") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Zastosuj plan w kalendarzu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text("Liczba tygodni", style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = !busy && weeks > block,
                        onClick = { weeks -= block; attempted = false },
                        modifier = Modifier.testTag("training_template_weeks_decrease"),
                    ) { Text("Mniej") }
                    Text(weeks.toString(), Modifier.testTag("training_template_weeks_count"))
                    OutlinedButton(
                        enabled = !busy && weeks + block <= TrainingTemplateWeeks.MAX_WEEKS,
                        onClick = { weeks += block; attempted = false },
                        modifier = Modifier.testTag("training_template_weeks_increase"),
                    ) { Text("Więcej") }
                }
                Text("Okres: ${preview.start.format(date)} – ${preview.end.format(date)}.")
                Text(if (block == 1) "Te same sesje w każdym tygodniu."
                    else "Ten import obejmuje cykl dwutygodniowy. Powtórzymy go w całości.")
                Text("Do dodania: ${preview.additions.size}", Modifier.testTag("training_template_add_count"))
                if (preview.duplicates > 0) Text("Już w kalendarzu: ${preview.duplicates}. Nie dodamy ich ponownie.")
                if (preview.restDaysSkipped > 0) Text("Pominięte sesje w zaplanowane dni odpoczynku: ${preview.restDaysSkipped}.")
                Text("Nie nadpiszemy istniejących treningów ani historii.", style = MaterialTheme.typography.bodySmall)
                if (attempted && !busy && saveError != null) Text(saveError, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && preview.additions.isNotEmpty(),
                modifier = Modifier.testTag("training_template_confirm"),
                onClick = { attempted = true; onApply(weeks) },
            ) { Text(if (busy) "Zapisywanie…" else "Zastosuj") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Anuluj") } },
    )
}
