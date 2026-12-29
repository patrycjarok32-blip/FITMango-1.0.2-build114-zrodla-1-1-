package com.example.viewmodel

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.AiCoachScreenContent
import com.example.ui.theme.MojaDietaAiTheme
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w480dp-h2400dp")
class MangoChatResponsivenessTest {
    @get:Rule val compose = createComposeRule()

    private fun awaitState(message: String, ready: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!ready() && System.nanoTime() < end) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(message, ready())
    }

    @Test fun realChatScreenCanCancelPendingRecipeRequestAndRetryOriginalWithoutStaleAnswer() {
        val calls = AtomicInteger()
        val stopped = AtomicBoolean()
        val received = AtomicReference<String>()
        val original = "Odchudź sałatkę: 100 g tuńczyka, 50 g jajka, bez oliwek. Porcja: 0.5."
        val vm = DietaViewModel(ApplicationProvider.getApplicationContext<Application>(), 7_000L, 2_000L,
            chatGeminiCaller = { prompt, system ->
                received.set(prompt)
                assertTrue(system.contains("Składniki z ilościami"))
                if (calls.incrementAndGet() == 1) {
                    try { awaitCancellation() } finally { stopped.set(true) }
                } else Result.success("Propozycja: zachowaj 100 g tuńczyka i 50 g jajka.")
            })
        try {
            compose.setContent { MojaDietaAiTheme { AiCoachScreenContent(vm, mangoOnline = true) } }
            // The exact UI request path, using a fake service and no live API key.
            compose.onNodeWithTag("chat_message_input").performTextReplacement(original)
            compose.onNodeWithContentDescription("Wyślij").performClick()
            awaitState("Request did not reach the fake Gemini caller") { calls.get() == 1 }
            assertTrue(vm.isChatLoading.value)
            assertFalse("Chat must not set the recipe/PDF import busy flag", vm.isLoadingAi.value)
            assertTrue(received.get().endsWith(original))
            compose.onNodeWithTag("chat_cancel").assertIsDisplayed().performClick()
            awaitState("Chat remained busy after cancellation") { stopped.get() && !vm.isChatLoading.value }
            assertEquals(original, vm.chatRetryPrompt.value)
            assertTrue(vm.chatMessages.value.last().content.contains("Przerwano"))
            compose.onNodeWithTag("chat_list").performScrollToNode(hasTestTag("chat_retry"))
            compose.onNodeWithTag("chat_retry").assertIsDisplayed().performClick()
            awaitState("Retry did not return") { calls.get() == 2 && !vm.isChatLoading.value }
            assertEquals(null, vm.chatRetryPrompt.value)
            assertTrue(received.get().endsWith(original))
            assertEquals("Propozycja: zachowaj 100 g tuńczyka i 50 g jajka.", vm.chatMessages.value.last().content)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test fun wholeChatDeadlineReleasesLoadingAndPreservesPromptForManualRetry() {
        val entered = AtomicBoolean()
        val stopped = AtomicBoolean()
        val prompt = "Jak poprawić obiad?"
        val vm = DietaViewModel(ApplicationProvider.getApplicationContext<Application>(), 7_000L, 2_000L,
            chatGeminiCaller = { _, _ ->
                entered.set(true)
                try { awaitCancellation() } finally { stopped.set(true) }
            },
            chatRequestMillis = 4_000L)
        try {
            vm.sendChatMessage(prompt)
            awaitState("Fake Gemini did not start") { entered.get() }
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(4_100L, java.util.concurrent.TimeUnit.MILLISECONDS)
            awaitState("Total deadline did not release the chat") { stopped.get() && !vm.isChatLoading.value }
            assertEquals(prompt, vm.chatRetryPrompt.value)
            assertTrue(vm.chatMessages.value.last().content.contains("nie odpowiedziało w przewidzianym czasie"))
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}
