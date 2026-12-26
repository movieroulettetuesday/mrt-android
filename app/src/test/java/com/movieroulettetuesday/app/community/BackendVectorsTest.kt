package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.net.Http
import com.movieroulettetuesday.app.suggest.InAppSuggestion
import java.io.File
import java.net.URLEncoder
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Loads `shared/backend/vectors.json` and verifies EVERY contract vector against our Kotlin
 * validation, signing/hashing, serialization, and CloudflareCommunityStore implementation.
 */
class BackendVectorsTest {
    private lateinit var worker: MockCloudflareWorker
    private lateinit var vectors: JsonObject

    private fun loadBackendVectors(): JsonObject {
        val file = listOf(File("../shared/backend/vectors.json"), File("shared/backend/vectors.json")).first { it.isFile }
        return Json.parseToJsonElement(file.readText()).jsonObject
    }

    private fun freshStore(): Pair<CloudflareCommunityStore, InstallSecretStore> {
        val key = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
        val secrets = InstallSecretStore(InMemoryKeyValueStore(), AesGcmSecretCipher(keyProvider = { key }))
        val store = CloudflareCommunityStore(CommunityConfig(worker.base), secrets)
        return store to secrets
    }

    @Before
    fun setUp() {
        worker = MockCloudflareWorker()
        vectors = loadBackendVectors()
    }

    @After
    fun tearDown() {
        worker.close()
    }

    @Test
    fun registerVectors() {
        val cases = vectors["register"]!!.jsonArray
        assertEquals(4, cases.size)
        for (elem in cases) {
            val c = elem.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val bodyObj = c["body"]!!.jsonObject
            val expectedStatus = c["expectedStatus"]!!.jsonPrimitive.int
            val expectedError = c["expectedError"]?.jsonPrimitive?.content

            val hash = (bodyObj["installHash"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            assertEquals(name, expectedError, CommunityValidation.validateInstallHash(hash))

            val resp = Http.request("POST", "${worker.base}/v1/register", bodyObj.toString().toByteArray(), "application/json", 5_000)
            assertEquals(name, expectedStatus, resp.code)
            val parsed = Json.parseToJsonElement(resp.body.decodeToString()).jsonObject
            if (expectedStatus == 201) {
                assertTrue(name, parsed["registered"]!!.jsonPrimitive.boolean)
            } else {
                assertEquals(name, expectedError, parsed["error"]!!.jsonPrimitive.content)
            }
        }
    }

    @Test
    fun authVectors() {
        val cases = vectors["auth"]!!.jsonArray
        assertEquals(3, cases.size)
        for (elem in cases) {
            val c = elem.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val method = c["method"]!!.jsonPrimitive.content
            val path = c["path"]!!.jsonPrimitive.content
            val expectedStatus = c["expectedStatus"]!!.jsonPrimitive.int
            val expectedError = c["expectedError"]!!.jsonPrimitive.content

            val headers = LinkedHashMap<String, String>()
            c["headers"]?.jsonObject?.forEach { (k, v) -> headers[k] = v.jsonPrimitive.content }
            c["bearerSecret"]?.jsonPrimitive?.content?.let { headers["Authorization"] = "Bearer $it" }
            val bodyBytes = c["body"]?.toString()?.toByteArray()

            val resp = Http.request(method, worker.base + path, bodyBytes, if (bodyBytes != null) "application/json" else null, 5_000, headers = headers)
            assertEquals(name, expectedStatus, resp.code)
            val parsed = Json.parseToJsonElement(resp.body.decodeToString()).jsonObject
            assertEquals(name, expectedError, parsed["error"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun pollOptionVectors() = runBlocking {
        val (store, secrets) = freshStore()
        store.ensureRegistered()
        val secret = secrets.getOrCreate()
        val cases = vectors["pollOptions"]!!.jsonArray
        assertEquals(16, cases.size)
        for (elem in cases) {
            val c = elem.jsonObject
            val pollId = c["pollId"]!!.jsonPrimitive.content
            val option = c["option"]!!.jsonPrimitive.content
            val expectedStatus = c["expectedStatus"]!!.jsonPrimitive.int
            val expectedError = c["expectedError"]?.jsonPrimitive?.content

            assertEquals("$pollId / $option", expectedError, CommunityValidation.validatePollOption(pollId, option))

            val encodedPoll = URLEncoder.encode(pollId, "UTF-8").replace("+", "%20")
            val resp = Http.request(
                "PUT",
                "${worker.base}/v1/polls/$encodedPoll/vote",
                """{"option":"$option"}""".toByteArray(),
                "application/json",
                5_000,
                headers = mapOf("Authorization" to "Bearer $secret"),
            )
            assertEquals("$pollId / $option", expectedStatus, resp.code)
            val parsed = Json.parseToJsonElement(resp.body.decodeToString()).jsonObject
            if (expectedStatus == 200) {
                assertEquals(option, parsed["option"]!!.jsonPrimitive.content)
            } else {
                assertEquals(expectedError, parsed["error"]!!.jsonPrimitive.content)
            }
        }
    }

    @Test
    fun ratingVectors() = runBlocking {
        val (store, secrets) = freshStore()
        store.ensureRegistered()
        val secret = secrets.getOrCreate()
        val cases = vectors["ratings"]!!.jsonArray
        assertEquals(8, cases.size)
        for (elem in cases) {
            val c = elem.jsonObject
            val movieId = c["movieId"]!!.jsonPrimitive.content
            val halfStarsElem = c["halfStars"]!!.jsonPrimitive
            val expectedStatus = c["expectedStatus"]!!.jsonPrimitive.int
            val expectedError = c["expectedError"]?.jsonPrimitive?.content

            if (!halfStarsElem.isString && !halfStarsElem.content.contains('.') && halfStarsElem.intOrNull != null) {
                assertEquals("halfStars=${halfStarsElem.content}", expectedError, CommunityValidation.validateHalfStars(halfStarsElem.int))
            }

            val resp = Http.request(
                "PUT",
                "${worker.base}/v1/movies/$movieId/rating",
                """{"halfStars":$halfStarsElem}""".toByteArray(),
                "application/json",
                5_000,
                headers = mapOf("Authorization" to "Bearer $secret"),
            )
            assertEquals("halfStars=${halfStarsElem.content}", expectedStatus, resp.code)
            val parsed = Json.parseToJsonElement(resp.body.decodeToString()).jsonObject
            if (expectedStatus == 200) {
                assertEquals(halfStarsElem.int, parsed["halfStars"]!!.jsonPrimitive.int)
            } else {
                assertEquals(expectedError, parsed["error"]!!.jsonPrimitive.content)
            }
        }
    }

    @Test
    fun suggestionVectors() = runBlocking {
        val (store, secrets) = freshStore()
        store.ensureRegistered()
        val secret = secrets.getOrCreate()
        val cases = vectors["suggestions"]!!.jsonArray
        assertEquals(7, cases.size)
        for (elem in cases) {
            val c = elem.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val bodyObj = c["body"]!!.jsonObject
            val expectedStatus = c["expectedStatus"]!!.jsonPrimitive.int
            val expectedError = c["expectedError"]?.jsonPrimitive?.content

            val err = CommunityValidation.validateSuggestion(
                title = bodyObj["title"]?.jsonPrimitive?.content,
                category = bodyObj["category"]?.jsonPrimitive?.content,
                note = bodyObj["note"]?.jsonPrimitive?.content,
                creditName = bodyObj["creditName"]?.jsonPrimitive?.content,
                appVersion = bodyObj["appVersion"]?.jsonPrimitive?.content,
            )
            assertEquals(name, expectedError, err)

            val resp = Http.request(
                "POST",
                "${worker.base}/v1/suggestions",
                bodyObj.toString().toByteArray(),
                "application/json",
                5_000,
                headers = mapOf("Authorization" to "Bearer $secret"),
            )
            assertEquals(name, expectedStatus, resp.code)
            val parsed = Json.parseToJsonElement(resp.body.decodeToString()).jsonObject
            if (expectedStatus == 201) {
                assertEquals("suggestion", parsed["kind"]!!.jsonPrimitive.content)
            } else {
                assertEquals(expectedError, parsed["error"]!!.jsonPrimitive.content)
            }
        }
    }

    @Test
    fun mailVectors() = runBlocking {
        val (store, secrets) = freshStore()
        store.ensureRegistered()
        val secret = secrets.getOrCreate()
        val cases = vectors["mail"]!!.jsonArray
        assertEquals(5, cases.size)
        for (elem in cases) {
            val c = elem.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val bodyObj = c["body"]!!.jsonObject
            val expectedStatus = c["expectedStatus"]!!.jsonPrimitive.int
            val expectedError = c["expectedError"]?.jsonPrimitive?.content

            val err = CommunityValidation.validateMail(
                message = bodyObj["message"]?.jsonPrimitive?.content,
                subject = bodyObj["subject"]?.jsonPrimitive?.content,
                creditName = bodyObj["creditName"]?.jsonPrimitive?.content,
                appVersion = bodyObj["appVersion"]?.jsonPrimitive?.content,
            )
            assertEquals(name, expectedError, err)

            val resp = Http.request(
                "POST",
                "${worker.base}/v1/mail",
                bodyObj.toString().toByteArray(),
                "application/json",
                5_000,
                headers = mapOf("Authorization" to "Bearer $secret"),
            )
            assertEquals(name, expectedStatus, resp.code)
            val parsed = Json.parseToJsonElement(resp.body.decodeToString()).jsonObject
            if (expectedStatus == 201) {
                assertEquals("mail", parsed["kind"]!!.jsonPrimitive.content)
            } else {
                assertEquals(expectedError, parsed["error"]!!.jsonPrimitive.content)
            }
        }
    }

    @Test
    fun deleteMeVectorEndToEnd() = runBlocking {
        val dm = vectors["deleteMe"]!!.jsonObject
        val setup = dm["setup"]!!.jsonObject
        val expectedRemoved = dm["expectedRemoved"]!!.jsonObject
        val postDeleteStatus = dm["postDeleteAuthStatus"]!!.jsonPrimitive.int

        val (store, secrets) = freshStore()
        val oldSecret = secrets.getOrCreate()

        for (v in setup["votes"]!!.jsonArray) {
            val vo = v.jsonObject
            store.submitVote(vo["pollId"]!!.jsonPrimitive.content, vo["option"]!!.jsonPrimitive.content)
        }
        for (r in setup["ratings"]!!.jsonArray) {
            val ro = r.jsonObject
            store.submitRating(ro["movieId"]!!.jsonPrimitive.content, ro["halfStars"]!!.jsonPrimitive.int)
        }
        val sug = setup["suggestion"]!!.jsonObject
        store.submitSuggestion(
            InAppSuggestion(
                title = sug["title"]!!.jsonPrimitive.content,
                note = sug["note"]?.jsonPrimitive?.content.orEmpty(),
            ),
            "1.4 (1)",
        )

        val result = store.deleteMe()
        assertTrue(result.deleted)
        assertEquals(expectedRemoved["votes"]!!.jsonPrimitive.int, result.votesRemoved)
        assertEquals(expectedRemoved["ratings"]!!.jsonPrimitive.int, result.ratingsRemoved)
        assertEquals(expectedRemoved["inbox"]!!.jsonPrimitive.int, result.inboxRemoved)

        // Verify counters decremented atomically
        for (v in setup["votes"]!!.jsonArray) {
            val pollId = v.jsonObject["pollId"]!!.jsonPrimitive.content
            assertEquals(0, store.fetchPollTally(pollId).total)
        }
        for (r in setup["ratings"]!!.jsonArray) {
            val movieId = r.jsonObject["movieId"]!!.jsonPrimitive.content
            val summary = store.fetchMovieRatings(movieId)
            assertEquals(0, summary.count)
            assertNull(summary.averageHalfStars)
        }

        // Verify old bearer token now gets 401
        val postResp = Http.request(
            "DELETE",
            "${worker.base}/v1/me",
            null,
            null,
            5_000,
            headers = mapOf("Authorization" to "Bearer $oldSecret"),
        )
        assertEquals(postDeleteStatus, postResp.code)
    }
}
