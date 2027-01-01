package com.movieroulettetuesday.app.community

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.ShowInfo
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PollOverridesRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun bundledPollsAssetHasRealEpisodeOverrides() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(RemotePolls.BUNDLED_ASSET).use { it.readBytes() }
        val decoded = PollOverrides.decode(bytes.decodeToString())
        assertNotNull(decoded)
        assertTrue("Expected bundled polls.json to contain real episode overrides", decoded!!.polls.size > 10)
    }

    @Test
    fun liveRefreshUpdatesOverridesAndCommunityServicePoll() = runTest {
        val bundledJson = """{"polls":[{"episodeGuid":"ep-1","question":"Bundled Q?","options":["A","B"],"id":"ep-1.bundled"}]}"""
        val liveJson = """{"polls":[{"episodeGuid":"ep-1","question":"Live Q?","options":["X","Y","Z"],"id":"ep-1.live"}]}"""
        val cache = PollOverridesCache(File(tmp.root, "polls-cache.json"), build = "9")
        val repo = PollOverridesRepository(
            cache = cache,
            bundled = { bundledJson.toByteArray() },
            refresher = PollOverridesRefresher(RemotePollsSource(fetch = { liveJson.toByteArray() }), cache),
        )
        val service = CommunityService(
            store = FakeCommunityStore(),
            defaults = InMemoryKeyValueStore(),
            pollOverrides = repo.loadSync(),
            pollOverridesProvider = { repo.overrides.value },
        )

        assertEquals("Bundled Q?", service.poll("ep-1", ShowInfo.MRT).question)
        assertTrue(repo.refresh())
        assertEquals("Live Q?", service.poll("ep-1", ShowInfo.MRT).question)
        assertEquals(3, service.poll("ep-1", ShowInfo.MRT).options.size)
        // Cached copy persists for offline cold start
        assertEquals("Live Q?", cache.loadOverrides()?.entry("ep-1")?.question)
    }

    @Test
    fun failedRefreshKeepsBundledFallback() = runTest {
        val bundledJson = """{"polls":[{"episodeGuid":"ep-1","question":"Bundled Q?","options":["A","B"],"id":"ep-1.bundled"}]}"""
        val repo = PollOverridesRepository(
            cache = null,
            bundled = { bundledJson.toByteArray() },
            refresher = PollOverridesRefresher(RemotePollsSource(fetch = { error("offline") }), null),
        )
        repo.load()
        assertFalse(repo.refresh())
        assertEquals("Bundled Q?", repo.overrides.value?.entry("ep-1")?.question)
    }
}
