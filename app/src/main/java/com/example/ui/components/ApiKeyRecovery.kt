package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.example.viewmodel.ApiKeyTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

/** The user chooses where to store the password-encrypted file, outside the app's data. */
@Composable
internal fun ApiKeyRecovery(
    provider: String,
    extension: String,
    keySaved: Boolean,
    encrypt: (String) -> ByteArray,
    restore: (ByteArray, String) -> Unit,
    onNotice: (String) -> Unit,
    enabled: Boolean = true,
    saveLabel: String = "Zapisz plik odzyskiwania klucza",
    restoreLabel: String = "Odzyskaj klucz z pliku",
    onRestored: () -> Unit = {},
) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf<ByteArray?>(null) }
    var importing by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    fun dismiss() { mode = null; password = ""; confirmation = ""; importing = null; failure = null }
    suspend fun readFile(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val body = requireNotNull(resolver.openInputStream(uri)) { "Nie udało się odczytać pliku." }
        body.use { input ->
            val bytes = ByteArray(ApiKeyTransfer.MAX_FILE + 1)
            var length = 0
            while (length < bytes.size) {
                val count = input.read(bytes, length, bytes.size - length)
                if (count <= 0) break
                length += count
            }
            require(length <= ApiKeyTransfer.MAX_FILE) { "To nie jest plik odzyskiwania klucza $provider." }
            bytes.copyOf(length)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val encrypted = exporting
        exporting = null
        if (uri != null && encrypted != null) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(resolver.openOutputStream(uri, "wt")) { "Nie udało się otworzyć pliku." }
                            .use { it.write(encrypted) }
                    }
                    check(readFile(uri).contentEquals(encrypted)) { "Nie udało się potwierdzić zapisu pliku." }
                    onNotice("Zapisano plik odzyskiwania. Zachowaj go i zapamiętaj hasło.")
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { onNotice("Nie udało się potwierdzić zapisu. Spróbuj ponownie.") }
                finally { busy = false }
            }
        } else busy = false
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = uri
            mode = "import"
        }
    }
    Text(
        if (keySaved) "Klucz zapisany. Zostaje przy aktualizacji bez odinstalowania. Przed odinstalowaniem zapisz plik odzyskiwania poza aplikacją."
        else "Po reinstalacji możesz wczytać plik odzyskiwania albo przywrócić kopię FITMango zabezpieczoną hasłem.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (keySaved) TextButton(onClick = { mode = "export" }, enabled = enabled && !busy) { Text(saveLabel) }
    TextButton(onClick = { open.launch(arrayOf("*/*")) }, enabled = enabled && !busy) { Text(restoreLabel) }
    if (mode != null) {
        val saving = mode == "export"
        AlertDialog(
            onDismissRequest = { if (!busy) dismiss() },
            title = { Text(if (saving) "Zabezpiecz klucz hasłem" else "Odzyskaj klucz $provider") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (saving) "Hasło do pliku, co najmniej 10 znaków. Plik zawiera tylko klucz $provider."
                        else "Wczytanie zastąpi tylko klucz $provider, nie zmieni posiłków ani innych danych.")
                    OutlinedTextField(password, { password = it.take(256); failure = null }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(), label = { Text("Hasło pliku") }, enabled = !busy)
                    if (saving) OutlinedTextField(confirmation, { confirmation = it.take(256) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(), label = { Text("Powtórz hasło") }, enabled = !busy)
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && password.length >= 10 && (!saving || password == confirmation), onClick = {
                    val code = password
                    val file = importing
                    busy = true
                    scope.launch {
                        try {
                            if (saving) {
                                exporting = withContext(Dispatchers.IO) { encrypt(code) }
                                dismiss()
                                export.launch("FITMango-klucz-$provider.$extension")
                            } else {
                                val data = readFile(requireNotNull(file))
                                withContext(Dispatchers.IO) {
                                    restore(data, code)
                                }
                                dismiss()
                                onRestored()
                                onNotice("Odzyskano klucz $provider.")
                                busy = false
                            }
                        } catch (e: CancellationException) { busy = false; throw e }
                        catch (e: Exception) {
                            busy = false
                            val message = e.message?.takeIf { it.startsWith("Nieprawidłowe hasło") ||
                                it.startsWith("To nie jest") || it.startsWith("Najpierw") }
                                ?: "Nie udało się zapisać lub odzyskać klucza."
                            if (mode == null) { exporting = null; onNotice(message) } else failure = message
                        }
                    }
                }) { Text(if (saving) "Wybierz miejsce zapisu" else "Odzyskaj") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { dismiss() }) { Text("Anuluj") } },
        )
    }
}
