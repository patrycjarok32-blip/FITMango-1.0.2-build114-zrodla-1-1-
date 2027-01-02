package com.example.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal object SportCalendarDates {
    fun millis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SportCalendarDateButton(date: LocalDate, label: String, tag: String,
    enabled: Boolean = true, excluded: LocalDate? = null, onDate: (LocalDate) -> Unit) {
    var open by rememberSaveable(tag) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Text("📅 $label: ${date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}")
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = SportCalendarDates.millis(date))
        val target = state.selectedDateMillis?.let(SportCalendarDates::date)
        DatePickerDialog(onDismissRequest = { open = false },
            confirmButton = {
                TextButton(enabled = enabled && target != null && target != excluded, onClick = {
                    target?.let(onDate); open = false
                }, modifier = Modifier.testTag("${tag}_confirm")) { Text("Wybierz") }
            }, dismissButton = {
                TextButton(onClick = { open = false }) { Text("Anuluj") }
            }) {
            DatePicker(state = state, showModeToggle = false, modifier = Modifier.testTag("${tag}_picker"))
        }
    }
}
