package com.example.ui.components

import com.example.ui.components.FitMangoIcon as Icon

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.viewmodel.DietaViewModel

@Composable
fun BackupSettingsCard(viewModel: DietaViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val backup = viewModel.backup
    val lastLocalExport by backup.lastLocalExport.collectAsStateWithLifecycle()
    val saveLocal = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { backup.saveLocalTo(it) }
    }
    val backupStatus by backup.status.state.collectAsStateWithLifecycle()
    val busy by backup.busy.collectAsStateWithLifecycle()
    val stage by backup.stage.collectAsStateWithLifecycle()
    val message by backup.message.collectAsStateWithLifecycle()
    val preview by backup.preview.collectAsStateWithLifecycle()
    val hasRecovery by backup.hasRecovery.collectAsStateWithLifecycle()
    var backupPassword by remember { mutableStateOf("") }
    var showBackupDetails by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { backup.export(it, backupPassword) }
    }
    val saveAutomatic = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { backup.exportAutomatic(it) }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { backup.prepare(it, backupPassword) }
    }
    val saveRecovery = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { backup.exportRecovery(it) }
    }
    CollapsibleMangoCard("Kopia zapasowa", "backup", Modifier.testTag("backup_settings_card")) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Backup, null)
                Text("Kopia zapasowa", style = MaterialTheme.typography.titleMedium)
            }
            val hasAutomaticBackup = backupStatus.lastAutomatic > 0
            Surface(color = if (hasAutomaticBackup) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(if (hasAutomaticBackup) "✓ Kopia lokalna została wcześniej utworzona"
                        else "Brak zapisanej kopii automatycznej",
                        style = MaterialTheme.typography.titleSmall)
                    Text(if (hasAutomaticBackup)
                        "Ostatnia: ${backup.status.date(backupStatus.lastAutomatic)}. Aby zabezpieczyć dane przed utratą telefonu, wyeksportuj kopię do innego miejsca."
                        else "Utwórz kopię teraz i zapisz jej eksport poza telefonem.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Ostatnia kopia do pliku: ${backup.status.date(backupStatus.lastExport)}")
            Text("Kopia automatyczna na telefonie: ${backup.status.date(backupStatus.lastAutomatic)}")
            Row { Switch(backupStatus.automatic, { backup.status.automatic(it) }); Text("Automatyczna kopia lokalna") }
            Text("Kopia lokalna pozostaje na telefonie. Zawiera także zapisane zdjęcia sylwetki. Do przeniesienia zdjęć poza telefon wybierz kopię szyfrowaną hasłem.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = { saveLocal.launch("FITMango-kopia-${java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))}.zip") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Zapisz kopię lokalną do pliku") }
            Text("Kopia bez hasła może zawierać prywatne zdjęcia sylwetki. Jeśli eksportujesz ją świadomie, przechowuj ją prywatnie; zalecamy kopię szyfrowaną.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { backup.saveAutomaticNow() }, enabled = !busy) { Text("Zapisz tylko kopię wewnętrzną") }
            lastLocalExport?.let { uri ->
                val info = remember(uri) {
                    runCatching {
                        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) to cursor.getLong(1) else null
                        }
                    }.getOrNull()
                }
                Text("✓ Zapisano plik: ${info?.first ?: uri.lastPathSegment.orEmpty()}")
                info?.let { Text("Rozmiar: ${android.text.format.Formatter.formatFileSize(context, it.second)}") }
                Text("Miejsce: ${uri.authority.orEmpty()} • ${uri.lastPathSegment.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                var openError by remember(uri) { mutableStateOf(false) }
                OutlinedButton(onClick = {
                    openError = runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/zip").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }.isFailure
                }) { Text("Otwórz zapisaną kopię") }
                OutlinedButton(onClick = {
                    openError = runCatching {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(android.content.Intent.createChooser(intent, "Udostępnij kopię"))
                    }.isFailure
                }) { Text("Udostępnij kopię") }
                if (openError) Text("Nie można otworzyć pliku w tej aplikacji. Sprawdź folder wybrany podczas zapisu.")
            }
            if (backupStatus.lastAutomatic > 0) {
                OutlinedButton(onClick = { saveAutomatic.launch("FITMango-automatyczna-${java.time.LocalDate.now()}.zip") },
                    enabled = !busy, modifier = Modifier.testTag("backup_export_automatic")) {
                    Text("Eksportuj kopię automatyczną")
                }
                Text("Ta kopia bez hasła może zawierać zdjęcia sylwetki. Wybierz prywatne miejsce lub zamiast tego utwórz kopię szyfrowaną.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { backup.prepareAutomatic() }, enabled = !busy) { Text("Przywróć kopię automatyczną") }
            }
            HorizontalDivider()
            Text("Kopia szyfrowana • dane, zdjęcia i klucze API", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(value = backupPassword, onValueChange = { backupPassword = it }, label = { Text("Hasło kopii (minimum 8 znaków)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Zachowaj hasło: bez niego nie odzyskasz danych z zaszyfrowanej kopii. Kopię zapisz poza aplikacją.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = { save.launch("FITMango-kopia-${java.time.LocalDate.now()}.zip") }, enabled = !busy && backupPassword.length >= 8,
                modifier = Modifier.fillMaxWidth().testTag("backup_export")) { Text("Zapisz kopię") }
            OutlinedButton(onClick = { load.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("backup_import")) { Text("Przywróć z pliku") }
            if (hasRecovery) TextButton(onClick = { saveRecovery.launch("FITMango-przed-przywroceniem.zip") }, enabled = !busy) {
                Text("Zapisz kopię sprzed przywrócenia")
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stage.ifBlank { "Przetwarzanie kopii…" })
                if (stage.startsWith("Odczyt") || stage.startsWith("Otwieranie") || stage.startsWith("Generowanie") || stage.startsWith("Odszyfrowywanie") || stage.startsWith("Rozpakowywanie") || stage.startsWith("Sprawdzanie") || stage.startsWith("Hasło")) {
                    OutlinedButton(onClick = { backup.cancelPreparation() }, modifier = Modifier.testTag("backup_cancel_preparation")) { Text("Anuluj odczyt kopii") }
                }
            }
            message?.let { Text(it, modifier = Modifier.testTag("backup_result")) }
            TextButton(onClick = { showBackupDetails = !showBackupDetails }) {
                Text(if (showBackupDetails) "▲ Ukryj szczegóły" else "▼ Szczegóły bezpieczeństwa")
            }
            if (showBackupDetails) {
                Text("Kopia szyfrowana może zawierać zapisane klucze Gemini, Pixabay i Hugging Face oraz zdjęcia lokalne. Ich obecność sprawdzisz w podsumowaniu. Automatyczna kopia lokalna nie zawiera kluczy. Health Connect wymaga ponownego połączenia.", style = MaterialTheme.typography.bodySmall)
                Text("Nie przywracaj plików 0 KB. W razie błędu zachowaj działającą kopię lokalną.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    preview?.let { prepared ->
        AlertDialog(onDismissRequest = { backup.cancelPreview() },
            title = { Text("Przywrócić kopię?") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zawartość sprawdzonej kopii", style = MaterialTheme.typography.titleSmall)
                Text(prepared.inventory.describe(), modifier = Modifier.testTag("backup_inventory"), style = MaterialTheme.typography.bodySmall)
                Text("Ta operacja zastąpi obecne dane. Najpierw zapisz własną kopię. Aplikacja zachowa też lokalną kopię sprzed przywrócenia.")
            } },
            confirmButton = { Button(onClick = { backup.restore() }, enabled = !busy, modifier = Modifier.testTag("backup_confirm_restore")) { Text("Przywróć dane") } },
            dismissButton = { TextButton(onClick = { backup.cancelPreview() }, enabled = !busy) { Text("Anuluj") } })
    }
}
