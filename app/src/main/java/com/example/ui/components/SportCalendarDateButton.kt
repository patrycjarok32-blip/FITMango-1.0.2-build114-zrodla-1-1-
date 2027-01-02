package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object SportCalendarDates {
    fun millis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
}

@Composable
internal fun SportCalendarDateButton(date: LocalDate, label: String, tag: String,
    enabled: Boolean = true, excluded: LocalDate? = null, onDate: (LocalDate) -> Unit) {
    var open by rememberSaveable(tag) { mutableStateOf(false) }
    var monthKey by rememberSaveable(tag) { mutableStateOf(YearMonth.from(date).toString()) }
    var targetKey by rememberSaveable(tag) { mutableStateOf(date.toString()) }
    val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = {
            if (!open) {
                monthKey = YearMonth.from(date).toString()
                targetKey = date.toString()
            }
            open = !open
        }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(tag)) {
            Text("📅 $label: ${date.format(formatter)}")
        }
        if (open) {
            val month = YearMonth.parse(monthKey)
            val target = LocalDate.parse(targetKey)
            val firstOffset = month.atDay(1).dayOfWeek.value - 1
            val rows = (firstOffset + month.lengthOfMonth() + 6) / 7
            OutlinedCard(Modifier.fillMaxWidth().testTag("${tag}_picker")) {
                Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { monthKey = month.minusMonths(1).toString() },
                            enabled = enabled && (month.year > 1900 || month.monthValue > 1),
                            modifier = Modifier.testTag("${tag}_prev")) { Text("‹") }
                        Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("pl-PL"))),
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { monthKey = month.plusMonths(1).toString() },
                            enabled = enabled && (month.year < 2100 || month.monthValue < 12),
                            modifier = Modifier.testTag("${tag}_next")) { Text("›") }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd").forEach { name ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(name, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    repeat(rows) { row ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { col ->
                                val number = row * 7 + col - firstOffset + 1
                                if (number !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(44.dp))
                                else {
                                    val day = month.atDay(number)
                                    val selectable = enabled && day != excluded
                                    Surface(
                                        modifier = Modifier.weight(1f).height(44.dp)
                                            .testTag("${tag}_day_$day")
                                            .semantics { contentDescription = day.format(formatter) }
                                            .clickable(enabled = selectable) { targetKey = day.toString() },
                                        shape = MaterialTheme.shapes.small,
                                        color = if (day == target) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surface
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(number.toString(), color = if (selectable) MaterialTheme.colorScheme.onSurface
                                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text("Wybrano: ${target.format(formatter)}", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { open = false }) { Text("Anuluj") }
                        Button(enabled = enabled && target != excluded, onClick = { open = false; onDate(target) },
                            modifier = Modifier.testTag("${tag}_confirm")) { Text("Wybierz") }
                    }
                }
            }
        }
    }
}
