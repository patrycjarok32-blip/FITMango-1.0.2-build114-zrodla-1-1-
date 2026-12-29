package com.example

import com.example.data.RecipeEntity
import com.example.viewmodel.RecipePhotoService
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PixabayPolishSearchTest {
    private fun service(server: MockWebServer, cache: java.io.File? = null) = RecipePhotoService(
        client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build(),
        pixabayBase = server.url("/api/").toString(), cacheDirectory = cache)
    private fun recipe(title: String, ingredients: String) = RecipeEntity(title = title, description = "", ingredients = ingredients,
        instructions = "Ugotuj", calories = 300, protein = 20, carbs = 30, fat = 12, category = "Obiad")
    private fun response(vararg tags: String): MockResponse {
        val hits = JSONArray()
        tags.forEachIndexed { i, tag -> hits.put(JSONObject().put("tags", tag)
            .put("webformatURL", "https://cdn.pixabay.com/photo/item-$i.jpg")
            .put("pageURL", "https://pixabay.com/photos/item-$i/").put("user", "cook")) }
        return MockResponse().setBody(JSONObject().put("hits", hits).toString())
    }
    private fun MockWebServer.assertQuery(query: String, lang: String) {
        val request = requireNotNull(takeRequest(5, TimeUnit.SECONDS))
        assertEquals(query, request.requestUrl!!.queryParameter("q"))
        assertEquals(lang, request.requestUrl!!.queryParameter("lang"))
    }

    @Test fun automaticPolishTitleUsesUtf8AndStopsBeforeTranslation() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(response("surowy szpinak, omlet", "omlet, szpinak, talerz"))
            val photo = service(server).pixabay(recipe("Omlet ze szpinakiem (2 porcje)", "jajka, szpinak"), "key",
                translate = { error("No translation on a valid Polish hit") })
            assertNotNull(photo)
            assertTrue(photo!!.url.endsWith("item-1.jpg"))
            server.assertQuery("Omlet ze szpinakiem", "pl")
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun pickerTranslatesUnknownTitleOnlyAfterPolishResultsAreUnconfirmed() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(response("kaszotto, opakowanie", "uncooked barley"))
            server.enqueue(response("barley risotto leek plate"))
            var translations = 0
            val result = service(server).findPixabayPhotos("Kaszotto z porem", "kasza, por", "key", translate = { title ->
                assertEquals("Kaszotto z porem", title)
                assertEquals(1, server.requestCount)
                translations++
                "barley risotto leek"
            })
            assertEquals(1, translations)
            assertEquals("barley risotto leek plate", result.close.single().title)
            assertTrue(result.other.isEmpty())
            server.assertQuery("Kaszotto z porem", "pl")
            server.assertQuery("barley risotto leek", "en")
        }
    }

    @Test fun ingredientExpansionIsLastAndNeverAcceptsRawIngredientAlone() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(response("dynia, surowa"))
            server.enqueue(response("uncooked pumpkin"))
            server.enqueue(response("pumpkin soup bowl", "raw pumpkin"))
            val photo = service(server).pixabay(recipe("Zupa krem", "450 g dyni, 80 g marchwi"), "key",
                translate = { error("Known dish has offline translation") })
            assertNotNull(photo)
            assertTrue(photo!!.url.endsWith("item-0.jpg"))
            server.assertQuery("Zupa krem", "pl")
            server.assertQuery("soup", "en")
            server.assertQuery("soup pumpkin", "en")
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun insufficientMetadataStaysUnconfirmedWhenTranslationUnavailable() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(response("food, plate", "opakowanie produktu"))
            val result = service(server).findPixabayPhotos("Nieznana potrawa", "mąka", "key", translate = { null })
            assertTrue(result.close.isEmpty())
            assertEquals("food, plate", result.other.single().title)
            server.assertQuery("Nieznana potrawa", "pl")
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun searchCacheKeepsPolishAndEnglishSeparateIncludingEmptyResults() {
        val cache = java.nio.file.Files.createTempDirectory("pixabay-lang").toFile()
        try {
            MockWebServer().use { server ->
                server.enqueue(response())
                server.enqueue(response("pizza plate"))
                val service = service(server, cache)
                assertTrue(service.searchPixabay("pizza", "key", "pl").isEmpty())
                assertEquals(1, service.searchPixabay("pizza", "key", "en").size)
                assertTrue(service.searchPixabay("pizza", "key", "pl").isEmpty())
                assertEquals(1, service.searchPixabay("pizza", "key", "en").size)
                server.assertQuery("pizza", "pl")
                server.assertQuery("pizza", "en")
                assertEquals(2, server.requestCount)
            }
        } finally { cache.deleteRecursively() }
    }
}
