package com.example.ui.components

import android.content.SharedPreferences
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
import com.example.viewmodel.HuggingFaceKeyTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
            ApiKeyRecovery(
                provider = "Pixabay", extension = "fmpx", keySaved = savedPixabay.isNotBlank(),
                encrypt = { password -> PixabayKeyTransfer.encrypt(settings.token("pixabay"), password) },
                restore = { data, password -> settings.saveToken("pixabay", PixabayKeyTransfer.decrypt(data, password)) },
                onNotice = { notice = it },
            )
            TextButton(onClick = { links.openUri("https://pixabay.com/api/docs/") }) { Text("Uzyskaj darmowy klucz Pixabay") }
            OutlinedTextField(hf, onValueChange = { hf = it }, label = { Text("Token Hugging Face — opcjonalnie") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            ApiKeyRecovery(
                provider = "Hugging Face", extension = "fmhf", keySaved = savedHf.isNotBlank(),
                encrypt = { password -> HuggingFaceKeyTransfer.encrypt(settings.token("hf"), password) },
                restore = { data, password -> settings.saveToken("hf", HuggingFaceKeyTransfer.decrypt(data, password)) },
                onNotice = { notice = it },
                saveLabel = "Zapisz plik odzyskiwania Hugging Face",
                restoreLabel = "Odzyskaj token Hugging Face z pliku",
                onRestored = { savedHf = settings.token("hf"); hf = savedHf },
            )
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
                    settings.status("Zapisano ustawienia. Pliki odzyskiwania kluczy są zabezpieczone hasłem.")
                } catch (_: Exception) { notice = "Nie udało się bezpiecznie zapisać klucza. Spróbuj ponownie." }
            }) { Text("Zapisz i uzupełnij zdjęcia") }
            Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { links.openUri("https://pixabay.com") }) { Text("Zdjęcia: Pixabay i autorzy") }
        }
    }
}
