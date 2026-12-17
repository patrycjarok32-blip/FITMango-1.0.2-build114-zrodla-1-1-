package com.example

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import com.example.ui.screens.ChatComposer
import com.example.ui.theme.MojaDietaAiTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MangoAiDictationTest {
    @get:Rule val compose = createComposeRule()
    private val sent = mutableListOf<String>()

    @Test fun polishDictationAppendsToEditableDraftAndNeverSendsAutomatically() {
        val registry = SpeechRegistry(Activity.RESULT_OK, "  Czy   mogę użyć jogurtu?  ")
        showComposer(registry)
        compose.onNodeWithTag("chat_message_input").performTextReplacement("Pytanie:")
        compose.onNodeWithContentDescription("Podyktuj wiadomość do Mango AI").performClick()
        compose.onNodeWithTag("chat_message_input").assertTextContains("Pytanie: Czy mogę użyć jogurtu?")
        compose.runOnIdle {
            assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, registry.intent?.action)
            assertEquals("pl-PL", registry.intent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertTrue(sent.isEmpty())
        }
        compose.onNodeWithTag("chat_message_input").performTextReplacement("Czy mogę użyć kefiru?")
        compose.onNodeWithContentDescription("Wyślij").performClick()
        compose.runOnIdle { assertEquals(listOf("Czy mogę użyć kefiru?"), sent) }
    }

    @Test fun cancellationPreservesRecipeDraftAfterTheNavigationPayloadIsConsumed() {
        showComposer(SpeechRegistry(Activity.RESULT_CANCELED, "Tego nie używaj"), "Odchudź owsiankę: 70 g płatków.")
        compose.onNodeWithTag("chat_message_voice").performClick()
        compose.onNodeWithTag("chat_message_input").assertTextContains("Odchudź owsiankę: 70 g płatków.")
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test fun unavailableRecognizerLeavesTypedDraftEditableEvenWhenSendingIsDisabled() {
        showComposer(SpeechRegistry(Activity.RESULT_OK, "", unavailable = true), "Własna wiadomość", sendingDisabled = true)
        compose.onNodeWithTag("chat_message_voice").performClick()
        compose.onNodeWithTag("chat_message_input").assertTextContains("Własna wiadomość")
        compose.onNodeWithTag("chat_message_input").performTextReplacement("Nowa wiadomość")
        compose.onNodeWithTag("chat_message_input").assertTextContains("Nowa wiadomość")
        compose.onNodeWithContentDescription("Wyślij").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    private fun showComposer(registry: SpeechRegistry, initialDraft: String = "", sendingDisabled: Boolean = false) {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                MojaDietaAiTheme {
                    var payload by remember { mutableStateOf(initialDraft) }
                    ChatComposer(sendingDisabled, payload, onInitialDraftConsumed = { payload = "" }) { sent.add(it) }
                }
            }
        }
    }

    private class SpeechRegistry(
        private val resultCode: Int,
        private val phrase: String,
        private val unavailable: Boolean = false,
    ) : ActivityResultRegistry() {
        var intent: Intent? = null

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            if (unavailable) throw ActivityNotFoundException()
            intent = contract.createIntent(RuntimeEnvironment.getApplication(), input)
            val reply = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(phrase))
            dispatchResult(requestCode, resultCode, reply)
        }
    }
}
