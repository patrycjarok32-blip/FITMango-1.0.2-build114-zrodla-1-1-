package com.example

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import com.example.ui.components.ProductVoiceResult
import com.example.ui.components.ProductVoiceSearchContract
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProductVoiceSearchTest {
    private val contract = ProductVoiceSearchContract()

    @Test fun opensSystemSpeechPromptInPolish() {
        val request = contract.createIntent(RuntimeEnvironment.getApplication(), Unit)
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, request.action)
        assertEquals("pl-PL", request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
    }

    @Test fun returnsFirstUsablePhraseKeepingPolishCharacters() {
        val reply = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,
            arrayListOf("", "  płatki\t owsiane  ", "płatki orkiszowe"))
        assertEquals(ProductVoiceResult.Query("płatki owsiane"), contract.parseResult(Activity.RESULT_OK, reply))
    }

    @Test fun cancellationNeverUsesEvenAPopulatedResult() {
        val reply = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("owsianka"))
        assertEquals(ProductVoiceResult.Cancelled, contract.parseResult(Activity.RESULT_CANCELED, reply))
    }

    @Test fun blankMissingOrOverlongResultsDoNotReplaceSearchText() {
        assertEquals(ProductVoiceResult.Unrecognized, contract.parseResult(Activity.RESULT_OK, null))
        val reply = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(" ", "a".repeat(161)))
        assertEquals(ProductVoiceResult.Unrecognized, contract.parseResult(Activity.RESULT_OK, reply))
    }
}
