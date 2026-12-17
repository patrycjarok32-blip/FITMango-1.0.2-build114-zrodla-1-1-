package com.example.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag

internal sealed interface ProductVoiceResult {
    data class Query(val text: String) : ProductVoiceResult
    data object Cancelled : ProductVoiceResult
    data object Unrecognized : ProductVoiceResult
}

internal enum class VoiceSearchTarget(
    val prompt: String,
    val description: String,
    val notRecognized: String,
    val unavailable: String,
    val maxResultLength: Int = 160,
) {
    PRODUCT(
        "Powiedz nazwę produktu",
        "Wyszukaj produkt głosowo",
        "Nie rozpoznano nazwy produktu. Spróbuj ponownie lub wpisz ją ręcznie.",
        "Wyszukiwanie głosowe jest niedostępne. Wpisz nazwę produktu.",
    ),
    AI_CHAT(
        "Powiedz, o co chcesz zapytać Mango AI",
        "Podyktuj wiadomość do Mango AI",
        "Nie rozpoznano wiadomości. Spróbuj ponownie lub wpisz ją ręcznie.",
        "Dyktowanie jest niedostępne. Wpisz wiadomość ręcznie.",
        maxResultLength = 2_000,
    ),
    RECIPE(
        "Powiedz, jakiego przepisu szukasz",
        "Wyszukaj przepis głosowo",
        "Nie rozpoznano zapytania. Spróbuj ponownie lub wpisz je ręcznie.",
        "Wyszukiwanie głosowe jest niedostępne. Wpisz zapytanie ręcznie.",
    ),
}

internal class ProductVoiceSearchContract(
    private val target: VoiceSearchTarget = VoiceSearchTarget.PRODUCT,
) : ActivityResultContract<Unit, ProductVoiceResult>() {
    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, target.prompt)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)

    override fun parseResult(resultCode: Int, intent: Intent?): ProductVoiceResult {
        if (resultCode == Activity.RESULT_CANCELED) return ProductVoiceResult.Cancelled
        if (resultCode != Activity.RESULT_OK) return ProductVoiceResult.Unrecognized
        val query = intent?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
            .asSequence()
            .map { it.replace(whitespace, " ").trim() }
            .firstOrNull { it.isNotEmpty() && it.length <= target.maxResultLength }
            ?: return ProductVoiceResult.Unrecognized
        return ProductVoiceResult.Query(query)
    }

    private companion object {
        val whitespace = Regex("""[\s\p{Z}]+""")
    }
}

@Composable
internal fun ProductVoiceSearchButton(
    enabled: Boolean,
    tag: String,
    onQuery: (String) -> Unit
) {
    VoiceSearchButton(VoiceSearchTarget.PRODUCT, enabled, tag, onQuery)
}

@Composable
internal fun RecipeVoiceSearchButton(onQuery: (String) -> Unit) {
    VoiceSearchButton(VoiceSearchTarget.RECIPE, enabled = true, tag = "recipes_voice_search", onQuery = onQuery)
}

@Composable
internal fun AiChatVoiceButton(onText: (String) -> Unit) {
    VoiceSearchButton(VoiceSearchTarget.AI_CHAT, enabled = true, tag = "chat_message_voice", onQuery = onText)
}

@Composable
private fun VoiceSearchButton(
    target: VoiceSearchTarget,
    enabled: Boolean,
    tag: String,
    onQuery: (String) -> Unit,
) {
    val context = LocalContext.current
    var listening by rememberSaveable { mutableStateOf(false) }
    val contract = remember(target) { ProductVoiceSearchContract(target) }
    val launcher = rememberLauncherForActivityResult(contract) { result ->
        listening = false
        if (enabled) when (result) {
            is ProductVoiceResult.Query -> onQuery(result.text)
            ProductVoiceResult.Cancelled -> Unit
            ProductVoiceResult.Unrecognized -> Toast.makeText(context,
                target.notRecognized, Toast.LENGTH_SHORT).show()
        }
    }
    IconButton(
        enabled = enabled && !listening,
        modifier = Modifier.testTag(tag),
        onClick = {
            listening = true
            val launched = try {
                launcher.launch(Unit)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
            if (!launched) {
                listening = false
                Toast.makeText(context, target.unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    ) {
        Icon(Icons.Default.Mic, contentDescription = target.description)
    }
}
