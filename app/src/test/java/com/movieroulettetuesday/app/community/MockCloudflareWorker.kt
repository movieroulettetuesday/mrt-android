package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.net.Http
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.Closeable
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Local loopback HTTP server implementing `shared/backend/openapi.yaml` for unit and vector tests.
 */
class MockCloudflareWorker : Closeable {
    private val server: HttpServer
    val base: String

    val registeredInstalls = LinkedHashSet<String>()
    // pollId -> (installHash -> option)
    val votes = HashMap<String, MutableMap<String, String>>()
    // movieId -> (installHash -> halfStars)
    val ratings = HashMap<String, MutableMap<String, Int>>()
    // inbox items: (id, kind, installHash, body)
    data class InboxItem(val id: String, val kind: String, val installHash: String, val body: JsonObject, val created: Long)
    val inbox = mutableListOf<InboxItem>()

    val requestLog = mutableListOf<Pair<String, String>>()
    var nextForcedError: Triple<Int, String, Int?>? = null // (status, errorCode, retryAfter)
    var rejectNextAuthWith401 = false
    private var seq = 0

    init {
        Http.allowLoopbackHttp = true
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> handle(ex) }
        server.start()
        base = "http://127.0.0.1:${server.address.port}"
    }

    override fun close() {
        server.stop(0)
    }

    private fun handle(ex: HttpExchange) {
        val method = ex.requestMethod
        val rawPath = ex.requestURI.rawPath
        requestLog += method to rawPath

        nextForcedError?.let { (status, code, retryAfter) ->
            nextForcedError = null
            val headers = if (retryAfter != null) mapOf("Retry-After" to retryAfter.toString()) else emptyMap()
            return sendError(ex, status, code, "Forced error: $code", retryAfter, headers)
        }

        val bodyText = ex.requestBody.readBytes().decodeToString()
        val jsonBody = if (bodyText.isNotBlank()) runCatching { Json.parseToJsonElement(bodyText).jsonObject }.getOrNull() else null

        // POST /v1/register
        if (rawPath == "/v1/register") {
            if (method != "POST") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
            val hash = (jsonBody?.get("installHash") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (CommunityValidation.validateInstallHash(hash) != null) {
                return sendError(ex, 400, "bad_request", "Invalid installHash")
            }
            registeredInstalls += hash!!
            return sendJson(ex, 201, buildJsonObject { put("registered", true) }.toString())
        }

        // GET /v1/ratings/summary
        if (rawPath == "/v1/ratings/summary") {
            if (method != "GET") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
            val payload = buildJsonObject {
                putJsonObject("movies") {
                    for (movieId in ratings.keys.sorted()) {
                        val s = summaryJson(movieId)
                        if ((s["count"] as JsonPrimitive).intOrNull!! > 0) put(movieId, s)
                    }
                }
            }.toString()
            return sendCachedJson(ex, payload, "public, max-age=600")
        }

        // DELETE /v1/me
        if (rawPath == "/v1/me") {
            if (method != "DELETE") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
            val install = authenticate(ex) ?: return
            registeredInstalls.remove(install)
            var vRemoved = 0
            votes.values.forEach { if (it.remove(install) != null) vRemoved++ }
            var rRemoved = 0
            ratings.values.forEach { if (it.remove(install) != null) rRemoved++ }
            val beforeInbox = inbox.size
            inbox.removeAll { it.installHash == install }
            val iRemoved = beforeInbox - inbox.size
            val resp = buildJsonObject {
                put("deleted", true)
                putJsonObject("removed") {
                    put("votes", vRemoved)
                    put("ratings", rRemoved)
                    put("inbox", iRemoved)
                }
            }.toString()
            return sendJson(ex, 200, resp)
        }

        // POST /v1/suggestions
        if (rawPath == "/v1/suggestions") {
            if (method != "POST") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
            val install = authenticate(ex) ?: return
            if (jsonBody == null) return sendError(ex, 400, "bad_request", "Invalid JSON")
            val title = jsonBody.str("title")
            val category = jsonBody.str("category")
            val note = jsonBody.str("note")
            val creditName = jsonBody.str("creditName")
            val appVersion = jsonBody.str("appVersion")
            val err = CommunityValidation.validateSuggestion(title, category, note, creditName, appVersion)
            if (err != null) return sendError(ex, 400, err, "Invalid suggestion")
            val id = "sug-${++seq}"
            val created = 1760000000000L + seq
            inbox += InboxItem(id, "suggestion", install, jsonBody, created)
            return sendJson(ex, 201, buildJsonObject { put("id", id); put("kind", "suggestion"); put("created", created) }.toString())
        }

        // POST /v1/mail
        if (rawPath == "/v1/mail") {
            if (method != "POST") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
            val install = authenticate(ex) ?: return
            if (jsonBody == null) return sendError(ex, 400, "bad_request", "Invalid JSON")
            val message = jsonBody.str("message")
            val subject = jsonBody.str("subject")
            val creditName = jsonBody.str("creditName")
            val appVersion = jsonBody.str("appVersion")
            val err = CommunityValidation.validateMail(message, subject, creditName, appVersion)
            if (err != null) return sendError(ex, 400, err, "Invalid mail")
            val id = "mail-${++seq}"
            val created = 1760000000000L + seq
            inbox += InboxItem(id, "mail", install, jsonBody, created)
            return sendJson(ex, 201, buildJsonObject { put("id", id); put("kind", "mail"); put("created", created) }.toString())
        }

        // /v1/polls/{pollId}/vote and /v1/polls/{pollId}
        if (rawPath.startsWith("/v1/polls/")) {
            val rest = rawPath.removePrefix("/v1/polls/")
            if (rest.endsWith("/vote")) {
                val pollId = decode(rest.removeSuffix("/vote"))
                val install = authenticate(ex) ?: return
                if (CommunityValidation.validatePollId(pollId) != null) {
                    return sendError(ex, 400, "bad_request", "Invalid pollId")
                }
                return when (method) {
                    "PUT" -> {
                        val option = jsonBody?.str("option").orEmpty()
                        val err = CommunityValidation.validatePollOption(pollId, option)
                        if (err != null) return sendError(ex, 400, err, "Invalid option")
                        votes.getOrPut(pollId) { HashMap() }[install] = option
                        val tally = tallyJson(pollId, extra = mapOf("option" to JsonPrimitive(option)))
                        sendJson(ex, 200, tally.toString())
                    }
                    "DELETE" -> {
                        val removed = votes[pollId]?.remove(install) != null
                        val tally = tallyJson(pollId, extra = mapOf("deleted" to JsonPrimitive(removed)))
                        sendJson(ex, 200, tally.toString())
                    }
                    else -> sendError(ex, 405, "method_not_allowed", "Method not allowed")
                }
            } else {
                val pollId = decode(rest)
                if (method != "GET") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
                if (CommunityValidation.validatePollId(pollId) != null) {
                    return sendError(ex, 400, "bad_request", "Invalid pollId")
                }
                return sendCachedJson(ex, tallyJson(pollId).toString(), "public, max-age=60")
            }
        }

        // /v1/movies/{movieId}/rating and /v1/movies/{movieId}/ratings
        if (rawPath.startsWith("/v1/movies/")) {
            val rest = rawPath.removePrefix("/v1/movies/")
            if (rest.endsWith("/rating")) {
                val movieId = decode(rest.removeSuffix("/rating"))
                val install = authenticate(ex) ?: return
                if (CommunityValidation.validateMovieId(movieId) != null) {
                    return sendError(ex, 400, "bad_request", "Invalid movieId")
                }
                return when (method) {
                    "PUT" -> {
                        val hsElem = jsonBody?.get("halfStars") as? JsonPrimitive
                        if (hsElem == null || hsElem.isString) {
                            return sendError(ex, 400, "invalid_stars", "halfStars must be integer 1..10")
                        }
                        val hs = hsElem.intOrNull
                        if (hs == null || hsElem.content.contains('.') || CommunityValidation.validateHalfStars(hs) != null) {
                            return sendError(ex, 400, "invalid_stars", "halfStars must be integer 1..10")
                        }
                        ratings.getOrPut(movieId) { HashMap() }[install] = hs
                        val body = movieRatingsJson(movieId, mapOf("halfStars" to JsonPrimitive(hs)))
                        sendJson(ex, 200, body.toString())
                    }
                    "DELETE" -> {
                        val removed = ratings[movieId]?.remove(install) != null
                        val body = movieRatingsJson(movieId, mapOf("deleted" to JsonPrimitive(removed)))
                        sendJson(ex, 200, body.toString())
                    }
                    else -> sendError(ex, 405, "method_not_allowed", "Method not allowed")
                }
            } else if (rest.endsWith("/ratings")) {
                val movieId = decode(rest.removeSuffix("/ratings"))
                if (method != "GET") return sendError(ex, 405, "method_not_allowed", "Method not allowed")
                if (CommunityValidation.validateMovieId(movieId) != null) {
                    return sendError(ex, 400, "bad_request", "Invalid movieId")
                }
                return sendCachedJson(ex, movieRatingsJson(movieId).toString(), "public, max-age=60")
            }
        }

        sendError(ex, 404, "not_found", "Not found")
    }

    private fun authenticate(ex: HttpExchange): String? {
        if (rejectNextAuthWith401) {
            rejectNextAuthWith401 = false
            sendError(ex, 401, "unauthorized", "Unauthorized")
            return null
        }
        val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
        if (!auth.startsWith("Bearer ")) {
            sendError(ex, 401, "unauthorized", "Missing Bearer token")
            return null
        }
        val secret = auth.removePrefix("Bearer ").trim()
        if (secret.length !in 32..128) {
            sendError(ex, 401, "unauthorized", "Invalid token")
            return null
        }
        val hash = Sha256.hex(secret)
        if (hash !in registeredInstalls) {
            sendError(ex, 401, "unauthorized", "Unregistered install")
            return null
        }
        return hash
    }

    private fun tallyJson(pollId: String, extra: Map<String, JsonPrimitive> = emptyMap()): JsonObject {
        val counts = votes[pollId].orEmpty().values.groupingBy { it }.eachCount()
        return buildJsonObject {
            put("pollId", pollId)
            putJsonObject("counts") { counts.entries.sortedBy { it.key }.forEach { (k, v) -> put(k, v) } }
            put("total", counts.values.sum())
            extra.forEach { (k, v) -> put(k, v) }
        }
    }

    private fun summaryJson(movieId: String): JsonObject {
        val vals = ratings[movieId].orEmpty().values.filter { it in 1..10 }
        val hist = MutableList(10) { 0 }
        vals.forEach { hist[it - 1]++ }
        return buildJsonObject {
            put("count", vals.size)
            if (vals.isEmpty()) put("averageHalfStars", JsonNull)
            else put("averageHalfStars", vals.sum().toDouble() / vals.size)
            put("histogram", JsonArray(hist.map(::JsonPrimitive)))
        }
    }

    private fun movieRatingsJson(movieId: String, extra: Map<String, JsonPrimitive> = emptyMap()): JsonObject {
        val s = summaryJson(movieId)
        return buildJsonObject {
            put("movieId", movieId)
            s.forEach { (k, v) -> put(k, v) }
            extra.forEach { (k, v) -> put(k, v) }
        }
    }

    private fun sendCachedJson(ex: HttpExchange, payload: String, cacheControl: String) {
        val etag = "\"${Sha256.hex(payload).take(16)}\""
        val inm = ex.requestHeaders.getFirst("If-None-Match")?.trim()
        ex.responseHeaders.add("ETag", etag)
        ex.responseHeaders.add("Cache-Control", cacheControl)
        if (inm == etag) {
            ex.sendResponseHeaders(304, -1)
            ex.close()
            return
        }
        sendJson(ex, 200, payload)
    }

    private fun sendJson(ex: HttpExchange, status: Int, body: String, extraHeaders: Map<String, String> = emptyMap()) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        extraHeaders.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun sendError(
        ex: HttpExchange,
        status: Int,
        code: String,
        message: String,
        retryAfter: Int? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val body = buildJsonObject {
            put("error", code)
            put("message", message)
            if (retryAfter != null) put("retryAfter", retryAfter)
        }.toString()
        sendJson(ex, status, body, extraHeaders)
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun decode(s: String): String = URLDecoder.decode(s, "UTF-8")
}
