package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.catalog.ShowInfo
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.suggest.InAppSuggestion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeCommunityStore(override var canWrite: Boolean = true, private val voter: String = "install-1") : CommunityStore {
    val votes = mutableMapOf<String, MutableMap<String, String>>()
    val ratings = mutableMapOf<String, MutableMap<String, Int>>()
    val suggestions = mutableListOf<InAppSuggestion>()
    val mails = mutableListOf<String>()
    var fail: Exception? = null
    var fetches = 0
    var deleteMeCalls = 0

    private fun tallyFor(pollId: String): PollTally {
        val counts = votes[pollId].orEmpty().values.groupingBy { it }.eachCount()
        return PollTally(pollId, counts, counts.values.sum())
    }

    private fun summaryFor(movieId: String): MovieRatingsSummary {
        val vals = ratings[movieId].orEmpty().values.filter { it in 1..10 }
        val hist = MutableList(10) { 0 }
        vals.forEach { hist[it - 1]++ }
        val avg = if (vals.isEmpty()) null else vals.sum().toDouble() / vals.size
        return MovieRatingsSummary(vals.size, avg, hist)
    }

    override suspend fun fetchPollTally(pollId: String): PollTally {
        fetches++
        fail?.let { throw it }
        return tallyFor(pollId)
    }

    override suspend fun submitVote(pollId: String, option: String): PollTally {
        fail?.let { throw it }
        votes.getOrPut(pollId) { mutableMapOf() }[voter] = option
        return tallyFor(pollId)
    }

    override suspend fun deleteVote(pollId: String): PollTally {
        fail?.let { throw it }
        votes[pollId]?.remove(voter)
        return tallyFor(pollId)
    }

    override suspend fun fetchMovieRatings(movieId: String): MovieRatingsSummary {
        fetches++
        fail?.let { throw it }
        return summaryFor(movieId)
    }

    override suspend fun submitRating(movieId: String, halfStars: Int): MovieRatingsSummary {
        fail?.let { throw it }
        ratings.getOrPut(movieId) { mutableMapOf() }[voter] = halfStars
        return summaryFor(movieId)
    }

    override suspend fun deleteRating(movieId: String): MovieRatingsSummary {
        fail?.let { throw it }
        ratings[movieId]?.remove(voter)
        return summaryFor(movieId)
    }

    override suspend fun fetchRatingsSummary(): Map<String, MovieRatingsSummary> {
        fetches++
        fail?.let { throw it }
        return ratings.keys.associateWith { summaryFor(it) }
    }

    override suspend fun submitSuggestion(suggestion: InAppSuggestion, appVersion: String): InboxCreatedResult {
        fail?.let { throw it }
        suggestions += suggestion
        return InboxCreatedResult("s-${suggestions.size}", "suggestion", 1760000000000L)
    }

    override suspend fun submitMail(message: String, subject: String?, creditName: String?, appVersion: String?): InboxCreatedResult {
        fail?.let { throw it }
        mails += message
        return InboxCreatedResult("m-${mails.size}", "mail", 1760000000000L)
    }

    override suspend fun deleteMe(): DeleteMeResult {
        fail?.let { throw it }
        deleteMeCalls++
        var vRemoved = 0
        votes.values.forEach { if (it.remove(voter) != null) vRemoved++ }
        var rRemoved = 0
        ratings.values.forEach { if (it.remove(voter) != null) rRemoved++ }
        val iRemoved = suggestions.size + mails.size
        suggestions.clear()
        mails.clear()
        return DeleteMeResult(true, vRemoved, rRemoved, iRemoved)
    }
}

class CommunityServiceTest {
    private val defaults = InMemoryKeyValueStore()
    private var now = 0L
    private val poll = PollFactory.defaultPoll("Buzzsprout-19877460", ShowInfo.MRT.hosts) // good/bad

    @Test
    fun resultsHiddenUntilYouVoteThenTallyAndPersist() = runBlocking {
        val store = FakeCommunityStore().apply { votes[poll.id] = mutableMapOf("vote-x" to "bad", "vote-y" to "bad") }
        val s = CommunityService(store, defaults, clock = { now })
        assertFalse(s.canSeeResults(poll))
        s.loadPoll(poll)
        assertEquals(0, store.fetches) // no peeking before voting
        s.vote(poll, poll.options[0])
        val r = s.state.value.pollResults[poll.id]!!
        assertEquals(3, r.total)
        assertEquals(listOf(1, 2), r.rows.map { it.count })
        assertEquals("good", s.myVote(poll))
        assertTrue(defaults.getString(CommunityService.VOTED_POLLS_KEY)!!.contains("\"value\":\"good\""))
        // Same keys / shape after a restart.
        val again = CommunityService(store, defaults)
        assertEquals("good", again.myVote(poll))
        assertTrue(again.canSeeResults(poll))
    }

    @Test
    fun voteAndRatingDeleteDecrementTotals() = runBlocking {
        val store = FakeCommunityStore().apply {
            votes[poll.id] = mutableMapOf("vote-x" to "bad")
            ratings["m"] = mutableMapOf("r1" to 4)
        }
        val s = CommunityService(store, defaults, clock = { now })
        s.vote(poll, poll.options[0])
        assertEquals(2, s.state.value.pollResults[poll.id]!!.total)
        s.removeVote(poll)
        assertNull(s.myVote(poll))
        assertEquals(1, s.state.value.pollResults[poll.id]!!.total)

        s.submitListenerRating("m", 8)
        assertEquals(2, s.state.value.ratingAggregates["m"]!!.count)
        assertEquals(8, s.myListenerRating("m"))
        s.deleteListenerRating("m")
        assertNull(s.myListenerRating("m"))
        assertEquals(1, s.state.value.ratingAggregates["m"]!!.count)
    }

    @Test
    fun readOnlyBuildShowsResultsAndRefusesWrites() = runBlocking {
        val store = FakeCommunityStore(canWrite = false).apply { votes[poll.id] = mutableMapOf("vote-x" to "good") }
        val s = CommunityService(store, defaults)
        assertTrue(s.canSeeResults(poll))
        s.loadPoll(poll)
        assertEquals(1, s.state.value.pollResults[poll.id]!!.total)
        s.vote(poll, poll.options[1])
        assertEquals(CommunityError.NotConfigured().message, s.state.value.errors[poll.id])
        assertNull(s.myVote(poll))
        assertEquals(CommunityError.NotConfigured().message, s.submitSuggestion(InAppSuggestion("Tremors"), "1"))
    }

    @Test
    fun busyBacksOffAndServesStaleCache() = runBlocking {
        val store = FakeCommunityStore().apply { ratings["m"] = mutableMapOf("r1" to 6) }
        val s = CommunityService(store, defaults, clock = { now })
        s.loadRating("m")
        assertEquals(1, store.fetches)
        s.loadRating("m") // fresh cache: no request
        assertEquals(1, store.fetches)
        now = 61_000
        store.fail = CommunityError.Busy(20)
        s.loadRating("m")
        assertEquals("The listener service is busy right now. Try again in 20 seconds.", s.state.value.errors["m"])
        assertEquals(1, s.state.value.ratingAggregates["m"]!!.count) // stale value kept
        store.fail = null
        s.loadRating("m", force = true)
        assertEquals(2, store.fetches) // still backing off: no request
        assertTrue(s.state.value.errors["m"]!!.startsWith("The listener service is busy"))
        now += 20_000
        s.loadRating("m", force = true)
        assertEquals(3, store.fetches)
        assertNull(s.state.value.errors["m"])
    }

    @Test
    fun invalidInputsAreIgnored() = runBlocking {
        val store = FakeCommunityStore()
        val s = CommunityService(store, defaults)
        s.vote(poll, PollOption("nope", "Nope"))
        s.submitListenerRating("m", 0)
        s.submitListenerRating("m", 11)
        assertTrue(store.votes.isEmpty() && store.ratings.isEmpty())
        assertEquals("Please check the movie title and note length.", s.submitSuggestion(InAppSuggestion(" "), "1"))
        assertNull(s.submitSuggestion(InAppSuggestion("Tremors"), "1"))
        assertEquals(1, store.suggestions.size)
    }

    @Test
    fun deleteMyServerDataClearsLocalStateAndReturnsCounts() = runBlocking {
        val store = FakeCommunityStore()
        val s = CommunityService(store, defaults, clock = { now })
        s.vote(poll, poll.options[0])
        s.submitListenerRating("m", 9)
        assertNull(s.submitSuggestion(InAppSuggestion("Repo Man"), "1.4 (1)"))
        assertEquals("good", s.myVote(poll))
        assertEquals(9, s.myListenerRating("m"))

        val result = s.deleteMyServerData().getOrThrow()
        assertTrue(result.deleted)
        assertEquals(1, result.votesRemoved)
        assertEquals(1, result.ratingsRemoved)
        assertEquals(1, result.inboxRemoved)
        assertNull(s.myVote(poll))
        assertNull(s.myListenerRating("m"))
        assertTrue(s.knownAverages().isEmpty())
        assertNull(defaults.getString(CommunityService.VOTED_POLLS_KEY))
        assertNull(defaults.getString(CommunityService.LISTENER_HALF_STARS_KEY))
        assertNull(defaults.getString(CommunityService.SNAPSHOT_KEY))
    }

    @Test
    fun overridesWork() {
        val s = CommunityService(FakeCommunityStore(), defaults, PollOverrides.decode("""{"polls":[{"episodeGuid":"g","question":"Best snack?","options":["A","B"],"id":"g.snack"}]}"""))
        assertEquals("g.snack", s.poll("g", ShowInfo.MRT).id)
        assertEquals(poll.id, s.poll("Buzzsprout-19877460", ShowInfo.MRT).id)
    }

    @Test
    fun bulkAveragesThrottleSnapshotAndNeverOverwriteFresherData() = runBlocking {
        val store = FakeCommunityStore().apply {
            ratings["a"] = mutableMapOf("r1" to 2)          // 1 star
            ratings["b"] = mutableMapOf("r2" to 10, "r3" to 8) // 4.5
        }
        val s = CommunityService(store, defaults, clock = { now })
        s.refreshListenerAverages(listOf("a", "b", "c"))
        assertEquals(mapOf("a" to 1.0, "b" to 4.5), s.knownAverages())
        val calls = store.fetches
        now += 60_000
        s.refreshListenerAverages(listOf("a", "b", "c")) // < 5 min: skipped
        assertEquals(calls, store.fetches)
        // Snapshot survives a restart (first spin already weighted).
        val restarted = CommunityService(store, defaults, clock = { now })
        assertEquals(mapOf("a" to 1.0, "b" to 4.5), restarted.knownAverages())
        assertTrue(defaults.getString(CommunityService.SNAPSHOT_KEY)!!.contains("\"version\":1"))
        // A movie page loaded later wins over the snapshot.
        store.ratings["a"] = mutableMapOf("r1" to 2, "r9" to 10)
        restarted.loadRating("a")
        assertEquals(3.0, restarted.knownAverages()["a"]!!, 1e-9)
        // Failure is silent and keeps previous values; it also starts a back-off.
        now += 10 * 60_000
        store.fail = CommunityError.Busy(30)
        restarted.refreshListenerAverages(listOf("a", "b"))
        assertEquals(4.5, restarted.knownAverages()["b"]!!, 1e-9)
        assertTrue(restarted.state.value.errors.isEmpty())
        // Corrupt / unknown-version cache counts as none.
        defaults.putString(CommunityService.SNAPSHOT_KEY, "{\"version\":2,\"movies\":{}}")
        assertTrue(CommunityService(store, defaults).knownAverages().isEmpty())
    }
}
