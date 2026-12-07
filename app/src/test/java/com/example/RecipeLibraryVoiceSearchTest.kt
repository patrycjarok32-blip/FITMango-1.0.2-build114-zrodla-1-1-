package com.example

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import com.example.data.RecipeEntity
import com.example.ui.components.RecipeLibrarySearchField
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.RecipeFilterSupport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class RecipeLibraryVoiceSearchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun spokenPolishQueryFiltersAndCanStillBeEdited() {
        val registry = SpeechRegistry(Activity.RESULT_OK, "  Zupa   dyniowa  ")
        showLibrary(registry)
        compose.onNodeWithContentDescription("Wyszukaj przepis głosowo").performClick()

        compose.runOnIdle {
            assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, registry.intent?.action)
            assertEquals("pl-PL", registry.intent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertEquals("Powiedz, jakiego przepisu szukasz", registry.intent?.getStringExtra(RecognizerIntent.EXTRA_PROMPT))
        }
        compose.onNodeWithText("Wynik: Zupa dyniowa").assertExists()
        compose.onNodeWithText("Wynik: Owsianka").assertDoesNotExist()
        compose.onNodeWithTag("recipes_search_input").performTextReplacement("Owsianka")
        compose.onNodeWithText("Wynik: Owsianka").assertExists()
        compose.onNodeWithText("Wynik: Zupa dyniowa").assertDoesNotExist()
    }

    @Test fun cancellationPreservesPreviouslyTypedQuery() {
        showLibrary(SpeechRegistry(Activity.RESULT_CANCELED, "Zupa dyniowa"), initialQuery = "Owsianka")
        compose.onNodeWithTag("recipes_voice_search").performClick()
        compose.onNodeWithText("Wynik: Owsianka").assertExists()
        compose.onNodeWithText("Wynik: Zupa dyniowa").assertDoesNotExist()
    }

    @Test fun missingSystemRecognizerLeavesManualSearchAvailable() {
        showLibrary(SpeechRegistry(Activity.RESULT_OK, "", unavailable = true), initialQuery = "Owsianka")
        compose.onNodeWithTag("recipes_voice_search").performClick()
        compose.onNodeWithText("Wynik: Owsianka").assertExists()
        compose.onNodeWithTag("recipes_search_input").performTextReplacement("Zupa")
        compose.onNodeWithText("Wynik: Zupa dyniowa").assertExists()
    }

    private fun showLibrary(registry: SpeechRegistry, initialQuery: String = "") {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        val recipes = listOf(
            RecipeEntity(1, "Zupa dyniowa", "", "dynia", "", 210, 10, 25, 8, "Lunch"),
            RecipeEntity(2, "Owsianka", "", "płatki owsiane", "", 300, 12, 46, 10, "Breakfast"),
        )
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                MojaDietaAiTheme {
                    var query by remember { mutableStateOf(initialQuery) }
                    Column {
                        RecipeLibrarySearchField(query) { query = it }
                        recipes.filter {
                            RecipeFilterSupport.matches(it, query, "Wszystkie", "Wszystkie czasy",
                                RecipeFilterSupport.providedMinutes(it), false, false)
                        }.forEach { Text("Wynik: ${it.title}") }
                    }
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
