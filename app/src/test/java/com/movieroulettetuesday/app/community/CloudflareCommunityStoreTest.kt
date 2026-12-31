package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.suggest.InAppSuggestion
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CloudflareCommunityStoreTest {
    private lateinit var worker: MockCloudflareWorker

    private fun freshStore(baseUrl: String = worker.base): Pair<CloudflareCommunityStore, InstallSecretStore> {
        val key = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
        val secrets = InstallSecretStore(InMemoryKeyValueStore(), AesGcmSecretCipher(keyProvider = { key }))
        val store = CloudflareCommunityStore(CommunityConfig(baseUrl), secrets)
        return store to secrets
    }

    @Before fun setUp() { worker = MockCloudflareWorker() }
    @After fun tearDown() { worker.close() }

    @Test
    fun configValidationAndDefaults() {
        assertEquals("https://mrt-community.themrtpodcast.workers.dev", CommunityConfig.DEFAULT_BASE_URL)
        assertFalse(CommunityConfig.fromBuild("").enabled)
        assertFalse(CommunityConfig.fromBuild("http://cleartext.example").enabled)
        val ok = CommunityConfig.fromBuild(" https://mrt-community.themrtpodcast.workers.dev/ ")
        assertEquals("https://mrt-community.themrtpodcast.workers.dev", ok.baseUrl)
        assertTrue(ok.canRead && ok.canWrite)
    }

    @Test
    fun pollVoteChangeDeleteAndEtagCaching() = runBlocking {
        val (store, secrets) = freshStore()
        val pollId = "Buzzsprout-19913482.good-bad"

        // Read before any votes
        val empty = store.fetchPollTally(pollId)
        assertEquals(0, empty.total)
        // Second read uses ETag -> 304, returns cached tally
        val cached = store.fetchPollTally(pollId)
        assertEquals(0, cached.total)

        // Vote registers install once and returns updated tally
        val voted = store.submitVote(pollId, "good")
        assertTrue(secrets.isRegistered())
        assertEquals(1, voted.total)
        assertEquals(1, voted.counts["good"])

        // Change vote overwrites same install
        val changed = store.submitVote(pollId, "bad")
        assertEquals(1, changed.total)
        assertEquals(1, changed.counts["bad"])
        assertEquals(null, changed.counts["good"])

        // Only registered once across multiple writes
        assertEquals(1, worker.requestLog.count { it == ("POST" to "/v1/register") })

        // Delete vote decrements back to 0
        val deleted = store.deleteVote(pollId)
        assertEquals(0, deleted.total)
    }

    @Test
    fun movieRatingsPutDeleteSummaryAndFiveBucketConversion() = runBlocking {
        val (store, _) = freshStore()
        val movieId = "the-thing-1982"

        val put1 = store.submitRating(movieId, 7) // 3.5 stars -> roundedStars = 4
        assertEquals(1, put1.count)
        assertEquals(7.0, put1.averageHalfStars!!, 1e-9)
        assertEquals(1, put1.histogram[6])

        val agg = put1.toAggregate()
        assertEquals(1, agg.count)
        assertEquals(3.5, agg.average!!, 1e-9)
        assertEquals(listOf(0, 0, 0, 1, 0), agg.histogram)

        val summary = store.fetchRatingsSummary()
        assertEquals(1, summary[movieId]?.count)
        // Conditional GET (304) still returns summary
        assertEquals(1, store.fetchRatingsSummary()[movieId]?.count)

        val deleted = store.deleteRating(movieId)
        assertEquals(0, deleted.count)
        assertNull(deleted.averageHalfStars)
    }

    @Test
    fun reRegistersOnceOn401AndSucceeds() = runBlocking {
        val (store, _) = freshStore()
        store.ensureRegistered()
        assertEquals(1, worker.requestLog.count { it == ("POST" to "/v1/register") })

        worker.rejectNextAuthWith401 = true
        val tally = store.submitVote("Buzzsprout-19913482.recommend", "yes")
        assertEquals(1, tally.total)
        assertEquals(2, worker.requestLog.count { it == ("POST" to "/v1/register") })
    }

    @Test
    fun suggestionsMailAndDeleteMeSecretRotation() = runBlocking {
        val (store, secrets) = freshStore()

        // Calling deleteMe before ever registering does not register a new install
        val noop = store.deleteMe()
        assertTrue(noop.deleted)
        assertEquals(0, noop.totalRemoved)
        assertEquals(0, worker.requestLog.count { it == ("POST" to "/v1/register") })

        val firstSecret = secrets.getOrCreate()
        val sug = store.submitSuggestion(InAppSuggestion("Tremors", "Creature Feature", "Great pacing", "Burt"), "1.4 (1)")
        assertEquals("suggestion", sug.kind)
        val mail = store.submitMail("Love the show!", "Hello", "Alex", "1.4 (1)")
        assertEquals("mail", mail.kind)

        val deleted = store.deleteMe()
        assertTrue(deleted.deleted)
        assertEquals(2, deleted.inboxRemoved)
        assertFalse(secrets.hasSecret())
        assertFalse(secrets.isRegistered())

        // Next write generates & registers a brand-new secret
        store.submitVote("Buzzsprout-19913482.good-bad", "good")
        val secondSecret = secrets.getOrCreate()
        assertNotEquals(firstSecret, secondSecret)
        assertTrue(secrets.isRegistered())
    }

    @Test
    fun errorMappingAndOfflineHandling() = runBlocking {
        val (store, _) = freshStore()
        store.ensureRegistered()

        // 429 rate_limited with retryAfter
        worker.nextForcedError = Triple(429, "rate_limited", 45)
        try {
            store.submitVote("Buzzsprout-19913482.good-bad", "good")
            fail("Expected CommunityError.Busy")
        } catch (e: CommunityError.Busy) {
            assertEquals(45, e.retryAfter)
        }

        // 400 invalid_option
        try {
            store.submitVote("Buzzsprout-19913482.good-bad", "yes")
            fail("Expected CommunityError.InvalidOption")
        } catch (_: CommunityError.InvalidOption) {
            // expected
        }

        // 400 invalid_stars
        try {
            store.submitRating("jaws-1975", 11)
            fail("Expected CommunityError.InvalidStars")
        } catch (_: CommunityError.InvalidStars) {
            // expected
        }

        // Offline / unreachable host -> CommunityError.Offline
        val (dead, _) = freshStore("http://127.0.0.1:1")
        try {
            dead.fetchPollTally("Buzzsprout-19913482.good-bad")
            fail("Expected CommunityError.Offline")
        } catch (_: CommunityError.Offline) {
            // expected
        }
    }
}
