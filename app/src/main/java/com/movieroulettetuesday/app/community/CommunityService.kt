package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.catalog.ShowInfo
import com.movieroulettetuesday.app.data.KeyValueStore
import com.movieroulettetuesday.app.movies.HalfStars
import com.movieroulettetuesday.app.suggest.InAppSuggestion
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** Observable community state (iOS `CommunityService` @Observable properties). */
data class CommunityState(
    val pollResults: Map<String, PollResults> = emptyMap(),
    val ratingAggregates: Map<String, RatingAggregate> = emptyMap(),
    val busy: Set<String> = emptySet(),
    val errors: Map<String, String> = emptyMap(),
    val myVotes: Map<String, String> = emptyMap(),
    val myRatings: Map<String, Int> = emptyMap(),
)

/**
 * Community service backed by the Cloudflare Workers Phase A API (`CommunityStore`).
 * Local submissions remain stored under the same keys (`community.votedPolls`,
 * `community.listenerHalfStars`, `community.listenerRatingsSnapshot`) so upgrades preserve
 * the user's known votes and shared ratings, and `deleteMyServerData()` clears them cleanly.
 */
class CommunityService(
    private val store: CommunityStore,
    private val defaults: KeyValueStore,
    val pollOverrides: PollOverrides? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pollOverridesProvider: () -> PollOverrides? = { pollOverrides },
) {
    private val _state = MutableStateFlow(CommunityState())
    val state: StateFlow<CommunityState> = _state.asStateFlow()

    private val votedPolls = loadStrings(VOTED_POLLS_KEY)
    private val listenerRatings = loadInts(LISTENER_HALF_STARS_KEY)
    private val pollCache = TimedCache<String, PollTally>(60_000, clock = clock)
    private val ratingCache = TimedCache<String, MovieRatingsSummary>(60_000, clock = clock)
    private val backoff = CommunityBackoff(clock)

    /** Bulk-read averages for the rating-weighted jackpot (`community.listenerRatingsSnapshot`). */
    private var snapshot: Map<String, RatingAggregate> = loadSnapshot()
    private var lastBulkStart: Long? = null
    @Volatile private var statsGeneration = 0
    private val ratingFetchedAt = HashMap<String, Long>()

    init {
        _state.update { it.copy(myVotes = votedPolls.toMap(), myRatings = listenerRatings.toMap()) }
    }

    val canWrite: Boolean get() = store.canWrite

    // region Polls

    fun poll(episodeGuid: String, show: ShowInfo): PollDefinition = PollFactory.poll(episodeGuid, show.hosts, pollOverridesProvider() ?: pollOverrides)

    fun myVote(poll: PollDefinition): String? = votedPolls[poll.id]

    /** Results after you vote, or always when this build can't vote. */
    fun canSeeResults(poll: PollDefinition): Boolean = myVote(poll) != null || !store.canWrite

    suspend fun loadPoll(poll: PollDefinition, force: Boolean = false) {
        if (!canSeeResults(poll)) return
        fetchPollResults(poll, force)
    }

    suspend fun vote(poll: PollDefinition, option: PollOption) {
        if (option !in poll.options || poll.id in _state.value.busy) return
        backoffMessage()?.let { setError(poll.id, it); return }
        if (!store.canWrite) { setError(poll.id, CommunityError.NotConfigured().message!!); return }
        setBusy(poll.id, true)
        try {
            val tally = store.submitVote(poll.id, option.id)
            votedPolls[poll.id] = option.id
            saveStrings(VOTED_POLLS_KEY, votedPolls)
            pollCache.insert(poll.id, tally)
            _state.update {
                it.copy(
                    myVotes = votedPolls.toMap(),
                    pollResults = it.pollResults + (poll.id to PollResults.fromCounts(poll, tally.counts)),
                    errors = it.errors - poll.id,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            setError(poll.id, friendly(e))
        } finally {
            setBusy(poll.id, false)
        }
    }

    suspend fun removeVote(poll: PollDefinition) {
        if (poll.id in _state.value.busy) return
        backoffMessage()?.let { setError(poll.id, it); return }
        if (!store.canWrite) { setError(poll.id, CommunityError.NotConfigured().message!!); return }
        setBusy(poll.id, true)
        try {
            val tally = store.deleteVote(poll.id)
            votedPolls.remove(poll.id)
            saveStrings(VOTED_POLLS_KEY, votedPolls)
            pollCache.insert(poll.id, tally)
            _state.update {
                it.copy(
                    myVotes = votedPolls.toMap(),
                    pollResults = it.pollResults + (poll.id to PollResults.fromCounts(poll, tally.counts)),
                    errors = it.errors - poll.id,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            setError(poll.id, friendly(e))
        } finally {
            setBusy(poll.id, false)
        }
    }

    private suspend fun fetchPollResults(poll: PollDefinition, force: Boolean) {
        if (!force) {
            pollCache.value(poll.id)?.let { cached ->
                _state.update { it.copy(pollResults = it.pollResults + (poll.id to PollResults.fromCounts(poll, cached.counts)), errors = it.errors - poll.id) }
                return
            }
        }
        backoffMessage()?.let { msg ->
            pollCache.staleValue(poll.id)?.let { cached ->
                _state.update { it.copy(pollResults = it.pollResults + (poll.id to PollResults.fromCounts(poll, cached.counts))) }
            }
            setError(poll.id, msg)
            return
        }
        setBusy(poll.id, true)
        try {
            val tally = store.fetchPollTally(poll.id)
            pollCache.insert(poll.id, tally)
            _state.update { it.copy(pollResults = it.pollResults + (poll.id to PollResults.fromCounts(poll, tally.counts)), errors = it.errors - poll.id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            pollCache.staleValue(poll.id)?.let { cached ->
                _state.update { it.copy(pollResults = it.pollResults + (poll.id to PollResults.fromCounts(poll, cached.counts))) }
            }
            setError(poll.id, friendly(e))
        } finally {
            setBusy(poll.id, false)
        }
    }

    // endregion

    // region Listener ratings

    fun myListenerRating(movieId: String): Int? = listenerRatings[movieId]

    suspend fun loadRating(movieId: String, force: Boolean = false) {
        if (!force) {
            ratingCache.value(movieId)?.let { cached ->
                _state.update { it.copy(ratingAggregates = it.ratingAggregates + (movieId to cached.toAggregate()), errors = it.errors - movieId) }
                return
            }
        }
        backoffMessage()?.let { msg ->
            ratingCache.staleValue(movieId)?.let { cached ->
                _state.update { it.copy(ratingAggregates = it.ratingAggregates + (movieId to cached.toAggregate())) }
            }
            setError(movieId, msg)
            return
        }
        setBusy(movieId, true)
        try {
            val summary = store.fetchMovieRatings(movieId)
            ratingFetchedAt[movieId] = clock()
            ratingCache.insert(movieId, summary)
            val aggregate = summary.toAggregate()
            _state.update { it.copy(ratingAggregates = it.ratingAggregates + (movieId to aggregate), errors = it.errors - movieId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            ratingCache.staleValue(movieId)?.let { cached ->
                _state.update { it.copy(ratingAggregates = it.ratingAggregates + (movieId to cached.toAggregate())) }
            }
            setError(movieId, friendly(e))
        } finally {
            setBusy(movieId, false)
        }
    }

    suspend fun submitListenerRating(movieId: String, halfStars: Int) {
        if (halfStars !in HalfStars.range) { setError(movieId, CommunityError.InvalidStars().message!!); return }
        if (movieId in _state.value.busy) return
        backoffMessage()?.let { setError(movieId, it); return }
        if (!store.canWrite) { setError(movieId, CommunityError.NotConfigured().message!!); return }
        setBusy(movieId, true)
        try {
            val summary = store.submitRating(movieId, halfStars)
            val now = clock()
            ratingFetchedAt[movieId] = now
            listenerRatings[movieId] = halfStars
            saveInts(LISTENER_HALF_STARS_KEY, listenerRatings)
            ratingCache.insert(movieId, summary)
            val aggregate = summary.toAggregate()
            snapshot = snapshot + (movieId to aggregate)
            saveSnapshot(snapshot, now)
            _state.update {
                it.copy(
                    myRatings = listenerRatings.toMap(),
                    ratingAggregates = it.ratingAggregates + (movieId to aggregate),
                    errors = it.errors - movieId,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            setError(movieId, friendly(e))
        } finally {
            setBusy(movieId, false)
        }
    }

    suspend fun deleteListenerRating(movieId: String) {
        if (movieId in _state.value.busy) return
        backoffMessage()?.let { setError(movieId, it); return }
        if (!store.canWrite) { setError(movieId, CommunityError.NotConfigured().message!!); return }
        setBusy(movieId, true)
        try {
            val summary = store.deleteRating(movieId)
            val now = clock()
            ratingFetchedAt[movieId] = now
            listenerRatings.remove(movieId)
            saveInts(LISTENER_HALF_STARS_KEY, listenerRatings)
            ratingCache.insert(movieId, summary)
            val aggregate = summary.toAggregate()
            snapshot = if (aggregate.count > 0) snapshot + (movieId to aggregate) else snapshot - movieId
            saveSnapshot(snapshot, now)
            _state.update {
                it.copy(
                    myRatings = listenerRatings.toMap(),
                    ratingAggregates = it.ratingAggregates + (movieId to aggregate),
                    errors = it.errors - movieId,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            setError(movieId, friendly(e))
        } finally {
            setBusy(movieId, false)
        }
    }

    /**
     * Listener averages in stars for the rating-weighted jackpot: the bulk snapshot, overlaid by any
     * movie page loaded since. Missing movies count as unrated in the selector.
     */
    fun knownAverages(): Map<String, Double> {
        val out = HashMap<String, Double>()
        snapshot.forEach { (id, agg) -> agg.average?.let { out[id] = it } }
        _state.value.ratingAggregates.forEach { (id, agg) -> agg.average?.let { out[id] = it } ?: out.remove(id) }
        return out
    }

    /**
     * Bulk read via `GET /v1/ratings/summary` at launch once the catalog loads and after an episode
     * refresh; at most once every 5 minutes and never during a back-off. Failures are silent
     * (previous values kept). Per-movie data fetched after the bulk read started is not overwritten.
     */
    suspend fun refreshListenerAverages(movieIds: List<String> = emptyList(), force: Boolean = false) {
        if (backoff.secondsRemaining() != null) return
        val started = clock()
        lastBulkStart?.let { if (!force && started - it < BULK_INTERVAL_MS) return }
        lastBulkStart = started
        val fetched = try {
            store.fetchRatingsSummary()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            return
        }
        val next = HashMap<String, RatingAggregate>()
        for ((id, agg) in snapshot) {
            if ((ratingFetchedAt[id] ?: Long.MIN_VALUE) >= started) next[id] = agg
        }
        val filterIds = movieIds.takeIf { it.isNotEmpty() }?.toSet()
        for ((id, summary) in fetched) {
            if (filterIds != null && id !in filterIds) continue
            if ((ratingFetchedAt[id] ?: Long.MIN_VALUE) >= started) continue
            next[id] = summary.toAggregate()
        }
        snapshot = next
        saveSnapshot(next, started)
    }

    // endregion

    // region Suggestions & Delete My Data

    /**
     * Fresh listener ratings for the Stats tab, from GET /v1/ratings/summary.
     * Null means unavailable (offline, back-off, or error); Stats then shows a friendly fallback.
     */
    suspend fun loadStatsRatings(): Map<String, RatingAggregate>? {
        if (backoff.secondsRemaining() != null) return null
        val generation = statsGeneration
        return try {
            val fetched = store.fetchRatingsSummary()
            if (generation != statsGeneration) null else fetched.mapValues { it.value.toAggregate() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            null
        }
    }

    /** Returns null on success, or a friendly error message to show on the sheet. */
    suspend fun submitMail(mail: com.movieroulettetuesday.app.mail.ListenerMail, appVersion: String): String? {
        val problem = CommunityValidation.validateMail(
            message = mail.trimmedMessage,
            subject = mail.trimmedSubject.ifEmpty { null },
            creditName = mail.trimmedCreditName.ifEmpty { null },
            appVersion = appVersion.trim().ifEmpty { null },
        )
        if (problem != null) return "Please check your message and try again."
        backoffMessage()?.let { return it }
        if (!store.canWrite) return CommunityError.NotConfigured().message
        return try {
            store.submitMail(
                message = mail.trimmedMessage,
                subject = mail.trimmedSubject.ifEmpty { null },
                creditName = mail.trimmedCreditName.ifEmpty { null },
                appVersion = appVersion,
            )
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            friendly(e)
        }
    }

    /** Returns null on success, or a friendly error message to show on the sheet. */
    suspend fun submitSuggestion(suggestion: InAppSuggestion, appVersion: String): String? {
        if (!suggestion.isValid) return "Please check the movie title and note length."
        backoffMessage()?.let { return it }
        if (!store.canWrite) return CommunityError.NotConfigured().message
        return try {
            store.submitSuggestion(suggestion, appVersion)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            friendly(e)
        }
    }

    /**
     * Deletes all server data for this anonymous install (`DELETE /v1/me`), rotates/clears the
     * local install secret (inside [CommunityStore.deleteMe]), and clears locally cached server
     * votes, shared ratings, and aggregates. Local personal ratings and watchlist stay untouched.
     */
    suspend fun deleteMyServerData(): Result<DeleteMeResult> {
        if (!store.canWrite) return Result.failure(CommunityError.NotConfigured())
        return try {
            val result = store.deleteMe()
            votedPolls.clear()
            listenerRatings.clear()
            snapshot = emptyMap()
            statsGeneration++
            ratingFetchedAt.clear()
            lastBulkStart = null
            backoff.reset()
            defaults.putString(VOTED_POLLS_KEY, null)
            defaults.putString(LISTENER_HALF_STARS_KEY, null)
            defaults.putString(SNAPSHOT_KEY, null)
            _state.value = CommunityState()
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backoff.note(e)
            Result.failure(e)
        }
    }

    // endregion

    // region Snapshot & Local persistence

    private fun loadSnapshot(): Map<String, RatingAggregate> {
        val root = loadObject(SNAPSHOT_KEY) ?: return emptyMap()
        if ((root["version"] as? JsonPrimitive)?.intOrNull != 1) return emptyMap()
        val movies = root["movies"] as? JsonObject ?: return emptyMap()
        val out = HashMap<String, RatingAggregate>()
        for ((id, e) in movies) {
            val o = e as? JsonObject ?: continue
            val count = (o["count"] as? JsonPrimitive)?.intOrNull ?: continue
            val avg = (o["average"] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.toDoubleOrNull()
            val hist = (o["histogram"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            if (count < 0 || hist == null || hist.size != 5 || (avg != null && !avg.isFinite())) continue
            out[id] = RatingAggregate(count, avg, hist)
        }
        return out
    }

    private fun saveSnapshot(map: Map<String, RatingAggregate>, at: Long) = defaults.putString(SNAPSHOT_KEY, buildJsonObject {
        put("version", 1)
        put("updatedAt", at / 1000.0)
        put("movies", buildJsonObject {
            map.forEach { (id, a) ->
                put(id, buildJsonObject {
                    put("count", a.count)
                    put("average", a.average?.let(::JsonPrimitive) ?: JsonNull)
                    put("histogram", JsonArray(a.histogram.map(::JsonPrimitive)))
                })
            }
        })
    }.toString())

    private fun setBusy(key: String, on: Boolean) = _state.update { it.copy(busy = if (on) it.busy + key else it.busy - key) }
    private fun setError(key: String, message: String) = _state.update { it.copy(errors = it.errors + (key to message)) }
    private fun backoffMessage(): String? = backoff.secondsRemaining()?.let { CommunityError.Busy(it).message }
    private fun friendly(e: Exception): String = (e as? CommunityError)?.message ?: "Something went wrong. Try again later."

    private fun loadObject(key: String): JsonObject? =
        defaults.getString(key)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }

    private fun loadStrings(key: String): MutableMap<String, String> =
        loadObject(key).orEmpty().mapNotNull { (id, e) ->
            val v = when (e) {
                is JsonPrimitive -> e.takeIf { it.isString }?.content
                is JsonObject -> (e["value"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                else -> null
            }
            v?.let { id to it }
        }.toMap(LinkedHashMap())

    private fun loadInts(key: String): MutableMap<String, Int> =
        loadObject(key).orEmpty().mapNotNull { (id, e) ->
            val v = when (e) {
                is JsonPrimitive -> e.intOrNull
                is JsonObject -> (e["value"] as? JsonPrimitive)?.intOrNull
                else -> null
            }
            v?.let { id to it }
        }.toMap(LinkedHashMap())

    private fun saveStrings(key: String, map: Map<String, String>) = defaults.putString(key, buildJsonObject {
        map.forEach { (id, v) -> put(id, buildJsonObject { put("value", v) }) }
    }.toString())

    private fun saveInts(key: String, map: Map<String, Int>) = defaults.putString(key, buildJsonObject {
        map.forEach { (id, v) -> put(id, buildJsonObject { put("value", v) }) }
    }.toString())

    companion object {
        const val VOTED_POLLS_KEY = "community.votedPolls"
        const val LISTENER_HALF_STARS_KEY = "community.listenerHalfStars"
        const val SNAPSHOT_KEY = "community.listenerRatingsSnapshot"
        const val BULK_INTERVAL_MS = 300_000L
    }
}
