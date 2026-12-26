package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.net.Http
import com.movieroulettetuesday.app.suggest.InAppSuggestion
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Community backend configuration (Cloudflare Workers Phase A API).
 * Defaults to [DEFAULT_BASE_URL]; an empty URL disables community features.
 */
data class CommunityConfig(
    val baseUrl: String,
) {
    val enabled: Boolean get() = baseUrl.isNotEmpty()
    val canRead: Boolean get() = enabled
    val canWrite: Boolean get() = enabled

    companion object {
        const val DEFAULT_BASE_URL = "https://mrt-community.themrtpodcast.workers.dev"
        val disabled = CommunityConfig("")

        fun fromBuild(url: String): CommunityConfig {
            val clean = url.trim().trimEnd('/')
            return CommunityConfig(if (clean.startsWith("https://")) clean else "")
        }
    }
}

/** Aggregated poll vote counts returned by `GET /v1/polls/{pollId}`, `PUT .../vote`, and `DELETE .../vote`. */
data class PollTally(
    val pollId: String,
    val counts: Map<String, Int>,
    val total: Int,
)

/** Aggregated movie rating summary returned by `GET /v1/movies/{movieId}/ratings` and `GET /v1/ratings/summary`. */
data class MovieRatingsSummary(
    val count: Int,
    val averageHalfStars: Double?,
    val histogram: List<Int>,
) {
    fun toAggregate(): RatingAggregate = RatingAggregate.fromSummary(count, averageHalfStars, histogram)

    companion object {
        val empty = MovieRatingsSummary(0, null, List(10) { 0 })
    }
}

/** Response from `POST /v1/suggestions` and `POST /v1/mail`. */
data class InboxCreatedResult(
    val id: String,
    val kind: String,
    val created: Long,
)

/** Response from `DELETE /v1/me`. */
data class DeleteMeResult(
    val deleted: Boolean,
    val votesRemoved: Int,
    val ratingsRemoved: Int,
    val inboxRemoved: Int,
) {
    val totalRemoved: Int get() = votesRemoved + ratingsRemoved + inboxRemoved
}

/** The community backend contract (all calls are suspending and run off the main thread). */
interface CommunityStore {
    val canWrite: Boolean

    suspend fun fetchPollTally(pollId: String): PollTally
    suspend fun submitVote(pollId: String, option: String): PollTally
    suspend fun deleteVote(pollId: String): PollTally

    suspend fun fetchMovieRatings(movieId: String): MovieRatingsSummary
    suspend fun submitRating(movieId: String, halfStars: Int): MovieRatingsSummary
    suspend fun deleteRating(movieId: String): MovieRatingsSummary
    suspend fun fetchRatingsSummary(): Map<String, MovieRatingsSummary>

    suspend fun submitSuggestion(suggestion: InAppSuggestion, appVersion: String): InboxCreatedResult
    suspend fun submitMail(
        message: String,
        subject: String? = null,
        creditName: String? = null,
        appVersion: String? = null,
    ): InboxCreatedResult

    suspend fun deleteMe(): DeleteMeResult
}

/**
 * Cloudflare Workers Phase A client implementing `shared/backend/openapi.yaml`.
 * Uses anonymous 32-byte per-install bearer tokens registered via `POST /v1/register`
 * and supports ETag / `If-None-Match` conditional GETs.
 */
class CloudflareCommunityStore(
    private val config: CommunityConfig,
    private val secretStore: InstallSecretStore,
    private val timeoutMs: Int = 20_000,
) : CommunityStore {
    override val canWrite: Boolean get() = config.canWrite

    private val etags = HashMap<String, String>()
    private val pollEtagCache = HashMap<String, PollTally>()
    private val movieEtagCache = HashMap<String, MovieRatingsSummary>()
    private var summaryEtagCache: Map<String, MovieRatingsSummary>? = null

    override suspend fun fetchPollTally(pollId: String): PollTally {
        if (!config.canRead) throw CommunityError.NotConfigured()
        val path = "/v1/polls/${encodeSegment(pollId)}"
        val cached = synchronized(this) { pollEtagCache[pollId] }
        val resp = getWithEtag(path, cached != null)
        if (resp.code == 304 && cached != null) return cached
        val obj = requireJsonObject(resp)
        val tally = parsePollTally(obj, pollId)
        synchronized(this) {
            extractEtag(resp.headers)?.let { etags[path] = it }
            pollEtagCache[pollId] = tally
        }
        return tally
    }

    override suspend fun submitVote(pollId: String, option: String): PollTally {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        val path = "/v1/polls/${encodeSegment(pollId)}/vote"
        val body = buildJsonObject { put("option", option) }.toString()
        val obj = authenticatedJson("PUT", path, body)
        val tally = parsePollTally(obj, pollId)
        synchronized(this) {
            etags.remove("/v1/polls/${encodeSegment(pollId)}")
            pollEtagCache[pollId] = tally
        }
        return tally
    }

    override suspend fun deleteVote(pollId: String): PollTally {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        val path = "/v1/polls/${encodeSegment(pollId)}/vote"
        val obj = authenticatedJson("DELETE", path, null)
        val tally = parsePollTally(obj, pollId)
        synchronized(this) {
            etags.remove("/v1/polls/${encodeSegment(pollId)}")
            pollEtagCache[pollId] = tally
        }
        return tally
    }

    override suspend fun fetchMovieRatings(movieId: String): MovieRatingsSummary {
        if (!config.canRead) throw CommunityError.NotConfigured()
        val path = "/v1/movies/${encodeSegment(movieId)}/ratings"
        val cached = synchronized(this) { movieEtagCache[movieId] }
        val resp = getWithEtag(path, cached != null)
        if (resp.code == 304 && cached != null) return cached
        val obj = requireJsonObject(resp)
        val summary = parseMovieRatingsSummary(obj)
        synchronized(this) {
            extractEtag(resp.headers)?.let { etags[path] = it }
            movieEtagCache[movieId] = summary
        }
        return summary
    }

    override suspend fun submitRating(movieId: String, halfStars: Int): MovieRatingsSummary {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        val path = "/v1/movies/${encodeSegment(movieId)}/rating"
        val body = buildJsonObject { put("halfStars", halfStars) }.toString()
        val obj = authenticatedJson("PUT", path, body)
        val summary = parseMovieRatingsSummary(obj)
        synchronized(this) {
            etags.remove("/v1/movies/${encodeSegment(movieId)}/ratings")
            etags.remove("/v1/ratings/summary")
            movieEtagCache[movieId] = summary
        }
        return summary
    }

    override suspend fun deleteRating(movieId: String): MovieRatingsSummary {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        val path = "/v1/movies/${encodeSegment(movieId)}/rating"
        val obj = authenticatedJson("DELETE", path, null)
        val summary = parseMovieRatingsSummary(obj)
        synchronized(this) {
            etags.remove("/v1/movies/${encodeSegment(movieId)}/ratings")
            etags.remove("/v1/ratings/summary")
            movieEtagCache[movieId] = summary
        }
        return summary
    }

    override suspend fun fetchRatingsSummary(): Map<String, MovieRatingsSummary> {
        if (!config.canRead) throw CommunityError.NotConfigured()
        val path = "/v1/ratings/summary"
        val cached = synchronized(this) { summaryEtagCache }
        val resp = getWithEtag(path, cached != null)
        if (resp.code == 304 && cached != null) return cached
        val obj = requireJsonObject(resp)
        val moviesObj = obj["movies"] as? JsonObject ?: throw CommunityError.Service("Unexpected server response.")
        val result = HashMap<String, MovieRatingsSummary>(moviesObj.size)
        for ((movieId, elem) in moviesObj) {
            val m = elem as? JsonObject ?: continue
            result[movieId] = parseMovieRatingsSummary(m)
        }
        synchronized(this) {
            extractEtag(resp.headers)?.let { etags[path] = it }
            summaryEtagCache = result
        }
        return result
    }

    override suspend fun submitSuggestion(suggestion: InAppSuggestion, appVersion: String): InboxCreatedResult {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        val body = buildJsonObject {
            put("title", suggestion.trimmedTitle)
            suggestion.trimmedCategory?.let { put("category", it) }
            suggestion.trimmedNote.takeIf { it.isNotEmpty() }?.let { put("note", it) }
            suggestion.trimmedCreditName.takeIf { it.isNotEmpty() }?.let { put("creditName", it) }
            appVersion.trim().takeIf { it.isNotEmpty() }?.let { put("appVersion", it.take(CommunityValidation.MAX_APP_VERSION)) }
        }.toString()
        val obj = authenticatedJson("POST", "/v1/suggestions", body)
        return parseInboxCreated(obj)
    }

    override suspend fun submitMail(
        message: String,
        subject: String?,
        creditName: String?,
        appVersion: String?,
    ): InboxCreatedResult {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        val body = buildJsonObject {
            put("message", message.trim())
            subject?.trim()?.takeIf { it.isNotEmpty() }?.let { put("subject", it) }
            creditName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("creditName", it) }
            appVersion?.trim()?.takeIf { it.isNotEmpty() }?.let { put("appVersion", it.take(CommunityValidation.MAX_APP_VERSION)) }
        }.toString()
        val obj = authenticatedJson("POST", "/v1/mail", body)
        return parseInboxCreated(obj)
    }

    override suspend fun deleteMe(): DeleteMeResult {
        if (!config.canWrite) throw CommunityError.NotConfigured()
        if (!secretStore.hasSecret() || !secretStore.isRegistered()) {
            secretStore.clear()
            clearEtagCaches()
            return DeleteMeResult(deleted = true, votesRemoved = 0, ratingsRemoved = 0, inboxRemoved = 0)
        }
        val secret = secretStore.getOrCreate()
        val resp = rawRequest("DELETE", "/v1/me", null, mapOf("Authorization" to "Bearer $secret"))
        if (resp.code == 401) {
            // Already deleted or never registered on server; clear local install secret cleanly.
            secretStore.clear()
            clearEtagCaches()
            return DeleteMeResult(deleted = true, votesRemoved = 0, ratingsRemoved = 0, inboxRemoved = 0)
        }
        val obj = requireJsonObject(resp)
        val removed = obj["removed"] as? JsonObject
        val result = DeleteMeResult(
            deleted = (obj["deleted"] as? JsonPrimitive)?.booleanOrNull ?: true,
            votesRemoved = (removed?.get("votes") as? JsonPrimitive)?.intOrNull ?: 0,
            ratingsRemoved = (removed?.get("ratings") as? JsonPrimitive)?.intOrNull ?: 0,
            inboxRemoved = (removed?.get("inbox") as? JsonPrimitive)?.intOrNull ?: 0,
        )
        secretStore.clear()
        clearEtagCaches()
        return result
    }

    private fun clearEtagCaches() = synchronized(this) {
        etags.clear()
        pollEtagCache.clear()
        movieEtagCache.clear()
        summaryEtagCache = null
    }

    /** Registers the current install secret's SHA-256 hash if not yet registered. */
    internal suspend fun ensureRegistered() {
        if (secretStore.isRegistered()) return
        val hash = secretStore.installHash()
        val body = buildJsonObject { put("installHash", hash) }.toString()
        val resp = rawRequest("POST", "/v1/register", body, emptyMap())
        val obj = requireJsonObject(resp)
        if ((obj["registered"] as? JsonPrimitive)?.booleanOrNull != true) {
            throw CommunityError.Service("Could not register this device with the show’s server.")
        }
        secretStore.markRegistered()
    }

    private suspend fun authenticatedJson(method: String, path: String, body: String?): JsonObject {
        ensureRegistered()
        val secret = secretStore.getOrCreate()
        val first = rawRequest(method, path, body, mapOf("Authorization" to "Bearer $secret"))
        if (first.code == 401) {
            // Re-register once in case server-side registration was cleared, then retry once.
            secretStore.clearRegistered()
            ensureRegistered()
            val retrySecret = secretStore.getOrCreate()
            val second = rawRequest(method, path, body, mapOf("Authorization" to "Bearer $retrySecret"))
            return requireJsonObject(second)
        }
        return requireJsonObject(first)
    }

    private suspend fun getWithEtag(path: String, hasCache: Boolean): Http.Response {
        val headers = synchronized(this) {
            if (hasCache) etags[path]?.let { mapOf("If-None-Match" to it) } ?: emptyMap() else emptyMap()
        }
        return rawRequest("GET", path, null, headers)
    }

    private suspend fun rawRequest(
        method: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
    ): Http.Response = withContext(Dispatchers.IO) {
        val url = config.baseUrl + path
        val bytes = body?.toByteArray(Charsets.UTF_8)
        val contentType = if (bytes != null) "application/json; charset=utf-8" else null
        try {
            Http.request(
                method = method,
                url = url,
                body = bytes,
                contentType = contentType,
                timeoutMs = timeoutMs,
                accept = "application/json",
                headers = headers,
            )
        } catch (_: IOException) {
            throw CommunityError.Offline()
        }
    }

    private fun requireJsonObject(resp: Http.Response): JsonObject {
        val json = runCatching { Json.parseToJsonElement(resp.body.decodeToString()).jsonObject }.getOrNull()
        if (resp.code !in 200..299) {
            val code = json?.get("error")?.str()
            val retryHeader = headerIgnoreCase(resp.headers, "Retry-After")?.trim()?.toIntOrNull()
            throw mapServerError(code, json, retryHeader, resp.code)
        }
        return json ?: throw CommunityError.Service("Unexpected server response.")
    }

    companion object {
        private fun encodeSegment(segment: String): String =
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

        private fun headerIgnoreCase(headers: Map<String, List<String>>, name: String): String? =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

        private fun extractEtag(headers: Map<String, List<String>>): String? =
            headerIgnoreCase(headers, "ETag")?.trim()?.takeIf { it.isNotEmpty() }

        private fun JsonElement.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

        fun parsePollTally(obj: JsonObject, fallbackPollId: String): PollTally {
            val pollId = obj["pollId"]?.str() ?: fallbackPollId
            val countsObj = obj["counts"] as? JsonObject ?: JsonObject(emptyMap())
            val counts = LinkedHashMap<String, Int>(countsObj.size)
            for ((k, v) in countsObj) {
                val n = (v as? JsonPrimitive)?.intOrNull ?: 0
                counts[k] = n.coerceAtLeast(0)
            }
            val total = (obj["total"] as? JsonPrimitive)?.intOrNull ?: counts.values.sum()
            return PollTally(pollId, counts, total.coerceAtLeast(0))
        }

        fun parseMovieRatingsSummary(obj: JsonObject): MovieRatingsSummary {
            val count = ((obj["count"] as? JsonPrimitive)?.intOrNull ?: 0).coerceAtLeast(0)
            val avgElem = obj["averageHalfStars"]
            val avg = if (avgElem == null || avgElem is JsonNull) null else (avgElem as? JsonPrimitive)?.doubleOrNull
            val histArr = obj["histogram"] as? JsonArray
            val histogram = List(10) { i ->
                ((histArr?.getOrNull(i) as? JsonPrimitive)?.intOrNull ?: 0).coerceAtLeast(0)
            }
            return MovieRatingsSummary(count, avg, histogram)
        }

        fun parseInboxCreated(obj: JsonObject): InboxCreatedResult = InboxCreatedResult(
            id = obj["id"]?.str().orEmpty(),
            kind = obj["kind"]?.str().orEmpty(),
            created = (obj["created"] as? JsonPrimitive)?.longOrNull ?: 0L,
        )

        fun mapServerError(code: String?, json: JsonObject?, retryHeader: Int?, http: Int = 0): CommunityError {
            val retry = (json?.get("retryAfter") as? JsonPrimitive)?.intOrNull ?: retryHeader
            val msg = json?.get("message")?.str()?.takeIf { it.isNotBlank() }
            return when (code) {
                "rate_limited" -> CommunityError.Busy(retry)
                "invalid_option" -> CommunityError.InvalidOption()
                "invalid_stars" -> CommunityError.InvalidStars()
                "unauthorized" -> CommunityError.Service(msg ?: "Could not authenticate with the show’s server. Try again.")
                "bad_request" -> CommunityError.Service(msg ?: "That request wasn’t valid. Please check your input and try again.")
                "forbidden", "not_found", "method_not_allowed", "internal_error" ->
                    CommunityError.Service(msg ?: "Something went wrong. Try again later.")
                else -> when (http) {
                    429, 503 -> CommunityError.Busy(retry)
                    401 -> CommunityError.Service(msg ?: "Could not authenticate with the show’s server. Try again.")
                    else -> CommunityError.Service(msg ?: "Something went wrong. Try again later.")
                }
            }
        }
    }
}
