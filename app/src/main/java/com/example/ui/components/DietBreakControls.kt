package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.DietBreak
import com.example.viewmodel.DietBreakStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun LocalDate.label() = format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

@Composable
internal fun DietBreakStatus(range: DietBreak, date: LocalDate, onManage: (() -> Unit)? = null) {
    Column(Modifier.testTag("diet_break_status"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(if (date in range) "Przerwa od diety" else "Zaplanowana przerwa od diety",
            style = MaterialTheme.typography.titleMedium)
        Text("Od ${range.start.label()} do ${range.through.label()} włącznie. Powrót: ${range.resumes.label()}.",
            style = MaterialTheme.typography.bodySmall)
        onManage?.let { TextButton(onClick = it) { Text("Zarządzaj przerwą") } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DietBreakDialog(
    store: DietBreakStore, today: LocalDate, existing: DietBreak?, onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lockedStart = existing?.let { today in it } == true
    var startText by rememberSaveable(existing?.start, today) { mutableStateOf((existing?.start ?: today).toString()) }
    var endText by rememberSaveable(existing?.through, today) { mutableStateOf((existing?.through ?: today.plusDays(6)).toString()) }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmResume by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val start = LocalDate.parse(startText)
    val through = LocalDate.parse(endText)
    fun save(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        error = null
        scope.launch {
            try { action(); onDismiss() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Nie udało się zapisać zmian." }
            finally { saving = false }
        }
    }

    if (choosing != null) {
        val pickingStart = choosing == "start"
        val earliest = if (pickingStart) today else maxOf(today, start)
        val latest = today.plusYears(2)
        val initial = (if (pickingStart) start else through).coerceIn(earliest, latest)
        val selectable = remember(earliest, latest) { object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                Instant.ofEpochMilli(utcTimeMillis).atOffset(ZoneOffset.UTC).toLocalDate() in earliest..latest
            override fun isSelectableYear(year: Int) = year in earliest.year..latest.year
        } }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = earliest.year..latest.year, selectableDates = selectable)
        DatePickerDialog(onDismissRequest = { choosing = null },
            confirmButton = { TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let {
                    val selected = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()
                    if (pickingStart) {
                        startText = selected.toString()
                        if (through < selected) endText = selected.toString()
                    } else endText = selected.toString()
                }
                choosing = null
            }) { Text("Wybierz") } },
            dismissButton = { TextButton(onClick = { choosing = null }) { Text("Wróć") } }) {
            DatePicker(picker, showModeToggle = false)
        }
    } else if (confirmResume) {
        AlertDialog(onDismissRequest = { if (!saving) confirmResume = false },
            title = { Text(if (lockedStart) "Wrócić do celów od dziś?" else "Anulować zaplanowaną przerwę?") },
            text = {
                Column {
                    Text("Twoje dotychczasowe wpisy i cele zostaną bez zmian.")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(enabled = !saving, onClick = { save { store.resume(today) } },
                modifier = Modifier.testTag("diet_break_confirm_resume")) { Text(if (lockedStart) "Wróć do celów" else "Anuluj przerwę") } },
            dismissButton = { TextButton(enabled = !saving, onClick = { confirmResume = false }) { Text("Wróć") } })
    } else {
        MangoEditSheet(
            dismissEnabled = !saving, onDismissRequest = onDismiss,
            title = { Text("Przerwa od diety") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Na święta, wakacje albo po prostu na odpoczynek od celów. Nadal możesz wpisywać posiłki, jeśli chcesz.")
                    OutlinedButton(onClick = { choosing = "start" }, enabled = !lockedStart && !saving) {
                        Text("Od: ${start.label()}")
                    }
                    OutlinedButton(onClick = { choosing = "end" }, enabled = !saving) {
                        Text("Do włącznie: ${through.label()}")
                    }
                    Text("Dotychczasowe cele wrócą ${through.plusDays(1).label()}. W Postępach możesz wtedy rozpocząć redukcję lub rekompozycję i sprawdzić cel kalorii.", style = MaterialTheme.typography.bodySmall)
                    if (existing != null) TextButton(enabled = !saving, onClick = { confirmResume = true }) {
                        Text(if (lockedStart) "Wznów od dziś" else "Anuluj zaplanowaną przerwę")
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(enabled = !saving, onClick = { save { store.set(today, start, through) } },
                modifier = Modifier.testTag("diet_break_save")) { Text("Zapisz przerwę") } },
            dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Zamknij") } },
        )
    }
}
