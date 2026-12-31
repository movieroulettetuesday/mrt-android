package com.movieroulettetuesday.app.episodes.playback

import com.movieroulettetuesday.app.episodes.CachedEpisodeFeed
import com.movieroulettetuesday.app.episodes.EpisodeFixtures
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.episodes.RssFeedParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EnclosureParsingTest {
    @Test
    fun parsesEnclosureUrlFromFixtures() {
        val feed = RssFeedParser.parse(EpisodeFixtures.resource("feed-sample.rss"))
        assertEquals("https://www.buzzsprout.com/2117292/episodes/19980357-piranha-ii-the-spawning.mp3", feed.episodes[0].audioURL)
        val snippet = RssFeedParser.parse(EpisodeFixtures.resource("feed-snippet.xml"))
        assertEquals("https://www.buzzsprout.com/2117292/episodes/19913482-the-outsiders.mp3", snippet.episodes[0].audioURL)
    }

    @Test
    fun missingEnclosureIsNullAndFirstEnclosureWins() {
        val rss = """
            <rss><channel><title>F</title>
            <item><title>None</title><guid>n</guid></item>
            <item><title>Two</title><guid>t</guid>
              <enclosure url="https://cdn.example.com/1.mp3" type="audio/mpeg"/>
              <enclosure url="https://cdn.example.com/2.mp3" type="audio/mpeg"/>
            </item>
            <item><title>Bad</title><guid>b</guid><enclosure url="ftp://x/y.mp3"/></item>
            </channel></rss>
        """.trimIndent()
        val eps = RssFeedParser.parse(rss).episodes.associateBy { it.guid }
        assertNull(eps["n"]!!.audioURL)
        assertEquals("https://cdn.example.com/1.mp3", eps["t"]!!.audioURL)
        assertNull(eps["b"]!!.audioURL)
    }

    @Test
    fun httpEnclosureUpgradedToHttps() {
        assertEquals("https://cdn.example.com/a.mp3", RssFeedParser.playableAudioURL("http://cdn.example.com/a.mp3"))
        assertNull(RssFeedParser.playableAudioURL(""))
    }

    @Test
    fun oldCacheWithoutAudioUrlStillDecodes() {
        val json = Json { ignoreUnknownKeys = true }
        val old = """{"fetchedAt":1,"title":"F","episodes":[{"guid":"g","title":"T"}]}"""
        val cache = json.decodeFromString<CachedEpisodeFeed>(old)
        assertNull(cache.episodes.single().audioURL)
        val round = json.decodeFromString<CachedEpisodeFeed>(
            json.encodeToString(CachedEpisodeFeed.serializer(), CachedEpisodeFeed(1, "F", listOf(PodcastEpisode("g", "T", audioURL = "https://x/y.mp3")))),
        )
        assertEquals("https://x/y.mp3", round.episodes.single().audioURL)
    }
}
