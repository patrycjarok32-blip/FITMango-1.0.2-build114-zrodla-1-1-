package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.EffectsCalorieAuditSupport
import com.example.viewmodel.EffectsCalorieAuditSupport.Issue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Compact audit inside the existing expanded analysis card, not a new dashboard. */
@Composable
internal fun EffectsCalorieAuditDetails(
    audit: EffectsCalorieAuditSupport.Result,
    onOpenDay: ((LocalDate) -> Unit)? = null,
) {
    var showDays by rememberSaveable(audit.from.toString(), audit.through.toString()) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("effects_calorie_audit"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Audyt kalorii", style = MaterialTheme.typography.titleSmall)
        val comparison = audit.comparison
        if (comparison != null) {
            val delta = comparison.difference.roundToInt()
            val signed = if (delta > 0) "+$delta" else delta.toString()
            Text("Średnio zapisane ${comparison.meanRecorded.roundToInt()} / cel ${comparison.meanTarget.roundToInt()} kcal • różnica $signed kcal/dzień.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_calorie_audit_comparison"))
            Text("${comparison.days}/${audit.calendarDays} pełnych, zatwierdzonych dni z zapisanym celem i bez oznaczonej niepewności porcji. To porównanie z celem, nie deficyt.", style = MaterialTheme.typography.bodySmall)
        } else {
            Text("Brak porównywalnych pełnych dni z zapisanym celem. Nie szacujemy różnicy.", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("effects_calorie_audit_comparison"))
        }
        if (audit.rows.isEmpty()) {
            Text("Nie znaleziono tych niezgodności w zapisach. To nie potwierdza dokładności wszystkich kalorii.", style = MaterialTheme.typography.bodySmall)
        } else {
            Text("Dni do sprawdzenia: ${audit.rows.size} • zapis: ${audit.missingOrUnconfirmedDays}, wartości: ${audit.nutritionIssueDays}, porcje: ${audit.portionDays}.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { showDays = !showDays }, modifier = Modifier.testTag("effects_calorie_audit_toggle")) {
                Text(if (showDays) "Zwiń listę dat" else "Sprawdź konkretne daty (${audit.rows.size})")
            }
            if (showDays) {
                Text("Sprawdź istniejący zapis w Jadłospisie; nie dopisuj kalorii na podstawie przypuszczeń.",
                    style = MaterialTheme.typography.bodySmall)
                audit.rows.asReversed().forEach { row ->
                    val label = row.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.testTag("effects_calorie_audit_day_${row.date}")) {
                        if (onOpenDay != null) TextButton(onClick = { onOpenDay(row.date) }) { Text(label) }
                        else Text(label, style = MaterialTheme.typography.labelLarge)
                        Text(row.kinds.joinToString(" • ") { kind -> when (kind) {
                            Issue.NO_MEALS -> "brak zapisanych posiłków"
                            Issue.NEEDS_APPROVAL -> "brak zatwierdzenia"
                            Issue.CHANGED_APPROVAL -> "zatwierdzenie nieaktualne"
                            Issue.INCOMPLETE_NUTRITION -> "niepełne wartości odżywcze"
                            Issue.NO_POSITIVE_TOTAL -> "brak dodatniej sumy spożycia"
                            Issue.ESTIMATED_PLATE -> "porcja szacowana"
                            Issue.INCONSISTENT_PORTION -> "niespójny zapis porcji"
                            Issue.UNRESOLVED_QUANTITY -> "ilości do sprawdzenia"
                            Issue.NO_SAVED_TARGET -> "brak zapisanego celu"
                        } }, style = MaterialTheme.typography.bodySmall)
                        row.portionDetails.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
