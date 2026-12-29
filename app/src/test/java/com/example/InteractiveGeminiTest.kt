package com.example

import com.example.ai.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class InteractiveGeminiTest {
    private val models = listOf("gemini-3.5-flash", "gemini-3.5-flash-lite")

    private class FakeService(
        private val answer: suspend (String) -> GenerateContentResponse
    ) : GeminiApiService {
        val requested = mutableListOf<String>()
        override suspend fun listModels(apiKey: String, pageSize: Int, pageToken: String?) =
            error("Chat does not need model discovery")
        override suspend fun generateContent(model: String, apiKey: String, request: GenerateContentRequest): GenerateContentResponse {
            requested += model
            return answer(model)
        }
    }

    private fun reply(text: String) = GenerateContentResponse(listOf(Candidate(Content(listOf(Part(text))))))
    private fun http(code: Int) = HttpException(
        Response.error<GenerateContentResponse>(code, """{"error":{"message":"Unavailable"}}""".toResponseBody("application/json".toMediaType()))
    )
    private suspend fun chat(service: FakeService, interactive: Boolean = true) =
        callGeminiWithService("Przepis", "Odpowiedz po polsku", false, "fixture", service, models, interactive = interactive)

    @Test fun fastPrimaryReplyNeedsNoFallbackOrRetry() = runTest {
        val service = FakeService { delay(25); reply("Gotowy przepis") }
        assertEquals("Gotowy przepis", chat(service).getOrThrow())
        assertEquals(listOf(models.first()), service.requested)
        assertEquals(25L, testScheduler.currentTime)
    }

    @Test fun stalledPrimaryIsCancelledAfter20SecondsAndUsesExistingFallbackOnce() = runTest {
        var primaryCancelled = false
        val service = FakeService { model ->
            if (model == models.first()) {
                try { awaitCancellation() } finally { primaryCancelled = true }
            } else reply("Odpowiedź z modelu zapasowego")
        }
        assertEquals("Odpowiedź z modelu zapasowego", chat(service).getOrThrow())
        assertEquals(models, service.requested)
        assertTrue(primaryCancelled)
        assertEquals(20_000L, testScheduler.currentTime)
    }

    @Test fun bothStalledModelsEndAt40SecondsWithRealFailureNotFabricatedAnswer() = runTest {
        var stopped = 0
        val service = FakeService { try { awaitCancellation() } finally { stopped++ } }
        val result = chat(service)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("zbyt długo"))
        assertEquals(models, service.requested)
        assertEquals(2, stopped)
        assertEquals(40_000L, testScheduler.currentTime)
    }

    @Test fun unavailableAndBlankResponsesNeverRetrySameModelInChat() = runTest {
        val service = FakeService { model ->
            if (model == models.first()) throw http(503)
            reply(" ")
        }
        assertTrue(chat(service).isFailure)
        assertEquals(models, service.requested)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun cancellingChatCancelsActiveCallWithoutTryingFallback() = runTest {
        var stopped = false
        val service = FakeService { try { awaitCancellation() } finally { stopped = true } }
        val job = launch { chat(service); fail("A cancelled call must not return a result") }
        runCurrent()
        job.cancelAndJoin()
        assertTrue(stopped)
        assertEquals(listOf(models.first()), service.requested)
    }

    @Test fun nonInteractiveImportsKeepTheirExistingLongerBudget() = runTest {
        val service = FakeService { delay(30_000); reply("Wynik importu") }
        assertEquals("Wynik importu", chat(service, interactive = false).getOrThrow())
        assertEquals(30_000L, testScheduler.currentTime)
        assertEquals(listOf(models.first()), service.requested)
    }
}
