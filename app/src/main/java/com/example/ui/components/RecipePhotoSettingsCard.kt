package com.example.ui.components

import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.PixabayKeyTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import com.example.viewmodel.RecipePhotoSettings

@Composable
fun RecipePhotoSettingsCard(viewModel: DietaViewModel) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val settings = remember(context) { RecipePhotoSettings(context) }
    var enabled by remember { mutableStateOf(settings.enabled) }
    var savedPixabay by remember(settings) { mutableStateOf(settings.token("pixabay")) }
    var savedHf by remember(settings) { mutableStateOf(settings.token("hf")) }
    var pixabay by remember(settings) { mutableStateOf(savedPixabay) }
    var hf by remember(settings) { mutableStateOf(savedHf) }
    var notice by remember { mutableStateOf(settings.prefs.getString("status", "Zdjęcia są dobierane automatycznie po imporcie.").orEmpty()) }
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "status") notice = prefs.getString("status", "").orEmpty()
            if (key == "enabled") enabled = settings.enabled
            if (key == "token_pixabay" || key == "iv_pixabay") {
                val restored = settings.token("pixabay")
                if (pixabay == savedPixabay) pixabay = restored
                savedPixabay = restored
            }
            if (key == "token_hf" || key == "iv_hf") {
                val restored = settings.token("hf")
                if (hf == savedHf) hf = restored
                savedHf = restored
            }
        }
        settings.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    CollapsibleMangoCard("Automatyczne zdjęcia potraw", "photos") {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Dobieraj po imporcie", Modifier.weight(1f))
                Switch(enabled, onCheckedChange = {
                    enabled = it; settings.enabled = it
                    if (it) viewModel.fillMissingRecipePhotos(context) else viewModel.cancelRecipePhotoFill()
                })
            }
            Text("Najpierw szukamy według nazwy potrawy. Składnik dodajemy do wyszukiwania tylko wtedy, gdy nazwa nie wystarcza. Już pobrane zdjęcia pozostają zapisane.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(pixabay, onValueChange = { pixabay = it }, label = { Text("Darmowy klucz Pixabay") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            PixabayKeyRecovery(settings, savedPixabay.isNotBlank(), onNotice = { notice = it })
            TextButton(onClick = { links.openUri("https://pixabay.com/api/docs/") }) { Text("Uzyskaj darmowy klucz Pixabay") }
            OutlinedTextField(hf, onValueChange = { hf = it }, label = { Text("Token Hugging Face — opcjonalnie") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("AI działa również bez tokenu, ale darmowy limit może być czasowo niedostępny.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { links.openUri("https://huggingface.co/settings/tokens") }) { Text("Ustawienia tokenu Hugging Face") }
            Button(onClick = {
                try {
                    // Saving unchanged credentials must not reset the provider's rate limit.
                    if (settings.token("pixabay") != pixabay.trim()) settings.saveToken("pixabay", pixabay)
                    if (settings.token("hf") != hf.trim()) settings.saveToken("hf", hf)
                    savedPixabay = settings.token("pixabay")
                    savedHf = settings.token("hf")
                    pixabay = savedPixabay
                    hf = savedHf
                    settings.enabled = enabled
                    if (enabled) viewModel.fillMissingRecipePhotos(context)
                    settings.status("Zapisano ustawienia. Klucz Pixabay trafia tylko do kopii zabezpieczonej hasłem.")
                } catch (_: Exception) { notice = "Nie udało się bezpiecznie zapisać klucza. Spróbuj ponownie." }
            }) { Text("Zapisz i uzupełnij zdjęcia") }
            Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { links.openUri("https://pixabay.com") }) { Text("Zdjęcia: Pixabay i autorzy") }
        }
    }
}


/** SAF places the encrypted file outside app data so a real uninstall need not delete it. */
@Composable
private fun PixabayKeyRecovery(settings: RecipePhotoSettings, keySaved: Boolean, onNotice: (String) -> Unit) {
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
            val bytes = ByteArray(PixabayKeyTransfer.MAX_FILE + 1)
            var length = 0
            while (length < bytes.size) {
                val count = input.read(bytes, length, bytes.size - length)
                if (count <= 0) break
                length += count
            }
            require(length <= PixabayKeyTransfer.MAX_FILE) { "To nie jest plik odzyskiwania klucza Pixabay." }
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
        else "Nie ma zapisanego klucza. Po reinstalacji możesz wczytać plik odzyskiwania albo przywrócić kopię FITMango zabezpieczoną hasłem.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (keySaved) TextButton(onClick = { mode = "export" }, enabled = !busy) { Text("Zapisz plik odzyskiwania klucza") }
    TextButton(onClick = { open.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Odzyskaj klucz z pliku") }
    if (mode != null) {
        val saving = mode == "export"
        AlertDialog(
            onDismissRequest = { if (!busy) dismiss() },
            title = { Text(if (saving) "Zabezpiecz klucz hasłem" else "Odzyskaj klucz Pixabay") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (saving) "Hasło do pliku, co najmniej 10 znaków. Plik zawiera tylko klucz Pixabay."
                        else "Wczytanie zastąpi tylko klucz Pixabay, nie zmieni posiłków ani innych danych.")
                    OutlinedTextField(password, { password = it.take(256); failure = null }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), label = { Text("Hasło pliku") }, enabled = !busy)
                    if (saving) OutlinedTextField(confirmation, { confirmation = it.take(256) }, singleLine = true,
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
                                exporting = withContext(Dispatchers.IO) { PixabayKeyTransfer.encrypt(settings.token("pixabay"), code) }
                                dismiss()
                                export.launch("FITMango-klucz-Pixabay.fmpx")
                            } else {
                                val data = readFile(requireNotNull(file))
                                withContext(Dispatchers.IO) {
                                    val restored = PixabayKeyTransfer.decrypt(data, code)
                                    settings.saveToken("pixabay", restored)
                                }
                                dismiss()
                                onNotice("Odzyskano klucz Pixabay.")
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
