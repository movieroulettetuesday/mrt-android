package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.roulette.SpinResult
import com.movieroulettetuesday.app.shared.SharedVectors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteAdapterTest {
    private fun movie(id: String, vararg eps: String, stream: List<StreamingInfo.Provider> = emptyList(), free: List<StreamingInfo.Provider> = emptyList()) =
        Movie(id, id, 2000, "Drama", episodeIds = eps.toList(), streaming = StreamingInfo(stream = stream, free = free))

    @Test fun episodeOrderIsSeasonThenEpisodeNewestFirstThenUnknownsByBuzzsproutId() {
        val catalog = MovieCatalog(categories = emptyList(), movies = listOf(
            movie("a", "Buzzsprout-100"), movie("b", "Buzzsprout-300"), movie("c", "Buzzsprout-200", "Buzzsprout-900"), movie("d", "Buzzsprout-50"),
        ))
        val eps = listOf(
            PodcastEpisode("Buzzsprout-100", "x", season = 4, episode = 42),
            PodcastEpisode("Buzzsprout-300", "x", season = 4, episode = 3),
            PodcastEpisode("Buzzsprout-200", "x", season = 3, episode = 50),
        )
        assertEquals(listOf("Buzzsprout-100", "Buzzsprout-300", "Buzzsprout-200", "Buzzsprout-900", "Buzzsprout-50"), TasteAdapter.episodeOrder(catalog, eps))
    }

    @Test fun serviceNamesComeFromTheCatalogProviders() {
        val nf = StreamingInfo.Provider(8, "Netflix")
        val nfAds = StreamingInfo.Provider(1796, "Netflix Standard with Ads")
        val tubi = StreamingInfo.Provider(73, "Tubi TV")
        val catalog = MovieCatalog(categories = emptyList(), movies = listOf(movie("a", stream = listOf(nf, nfAds)), movie("b", free = listOf(tubi))))
        assertEquals(listOf("Netflix", "Tubi TV"), TasteAdapter.serviceNames(catalog, MyServices(setOf(8, 73))))
        assertEquals(emptyList<String>(), TasteAdapter.serviceNames(catalog, MyServices()))
    }

    @Test fun stateMergesRatingsNotForMeLovedAndSpins() {
        var r = PersonalRatings()
        r = r.withHalfStars(9, "rated", 1)
        r = r.withStatus(WatchStatus.WantToWatch, "listed", 2)
        val p = Personalization(personalize = false, lovedMovies = listOf("loved"), notForMe = listOf("listed", "nope"),
            keptSpins = listOf(Personalization.Kept("k", 7)), onboarded = true, existingUser = true)
        val s = TasteAdapter.state(r, p, listOf("Netflix"), listOf(SpinResult(movieId = "s1", categoryId = "c"), SpinResult(movieId = "s2", categoryId = "c")))
        assertEquals(listOf("rated", "listed", "nope"), s.personal.keys.toList())
        assertEquals(TasteEntry(9, "watched", false), s.personal["rated"])
        assertEquals(TasteEntry(null, "wantToWatch", true), s.personal["listed"])
        assertEquals(TasteEntry(notInterested = true), s.personal["nope"])
        assertEquals(listOf("s1", "s2"), s.recentSpins)
        assertEquals(listOf(KeptSpin("k", 7)), s.keptSpins)
        assertFalse(s.personalize)
        assertTrue(s.onboarded && s.existingUser)
    }

    @Test fun existingUserRule() {
        assertFalse(TasteAdapter.hasExistingData(PersonalRatings(), 0, MyServices()))
        assertTrue(TasteAdapter.hasExistingData(PersonalRatings().withStatus(WatchStatus.Watched, "a", 1), 0, MyServices()))
        assertTrue(TasteAdapter.hasExistingData(PersonalRatings(), 1, MyServices()))
        assertTrue(TasteAdapter.hasExistingData(PersonalRatings(), 0, MyServices(setOf(8))))
    }

    /** The real bundled catalog runs through the model: For You and films like X fill without posters or related lists. */
    @Test fun bundledCatalogRanksAndRelates() {
        val catalog = CatalogJson.decode(SharedVectors.bundledBytes)
        val tc = TasteAdapter.catalog(catalog, emptyList())
        assertEquals(catalog.movies.size, tc.movies.size)
        val loved = catalog.movies.filter { "cat-horror" in it.categories }.take(3).map { it.id }
        val state = TasteAdapter.state(PersonalRatings(), Personalization(lovedMovies = loved), emptyList(), emptyList())
        val forYou = TasteModel.rank(tc, state, 20_000)
        assertEquals(10, forYou.size)
        assertTrue(forYou.none { it.movieId in loved })
        assertTrue(forYou.any { r -> r.reasons.any { it is Reason.BecauseYouLiked } })
        val related = TasteModel.related(tc, state, catalog.movies.first().id, 20_000)
        assertTrue(related.showRow)
        val rows = TasteModel.rows(tc, state.copy(onboarded = true), 20_000)
        assertTrue(rows.any { it is MoviesRow.BecauseYouLiked })
    }
}
