package com.movieroulettetuesday.app.stats

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.community.CommunityError
import com.movieroulettetuesday.app.community.CommunityService
import com.movieroulettetuesday.app.community.FakeCommunityStore
import com.movieroulettetuesday.app.community.RatingAggregate
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.episodes.DinnerRecord
import com.movieroulettetuesday.app.episodes.DinnersCatalog
import com.movieroulettetuesday.app.episodes.DinnersJson
import com.movieroulettetuesday.app.episodes.DinnersRepository
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StatsAnalyticsTest {
    private val movies = listOf(
        Movie("a", "Alpha", 1983, "Horror", listOf("horror"), listOf("e1")),
        Movie("b", "Bravo", 1989, "Horror", listOf("horror", "comedy"), listOf("e2")),
        Movie("c", "Charlie", 1995, "Comedy", listOf("comedy"), listOf("e2", "e3")),
        Movie("d", "Delta", 2015, "Drama", listOf("drama"), listOf("e4")),
        Movie("e", "Echo", 0, "Drama", emptyList(), emptyList()),
    )
    private val catalog = MovieCatalog(
        categories = listOf(
            RouletteCategory("horror", "Horror", colorHex = "#AA0000"),
            RouletteCategory("comedy", "Comedy", colorHex = "#00AA00"),
            RouletteCategory("drama", "Drama", colorHex = "#0000AA"),
        ),
        movies = movies,
    )
    private fun spin(id: String, cat: String) = SpinResult(movieId = id, categoryId = cat, timestampEpochMs = 1000)
    private fun agg(avg: Double, count: Int = 3) = RatingAggregate(count, avg, List(5) { 0 })
    private val empty = SpinHistoryStore.Log()

    @Test fun emptyKpisAndCatalogChartFallbacks() {
        val s = StatsAnalytics.of(empty, PersonalRatings(), catalog)
        assertEquals(0, s.totalSpins)
        assertEquals("0 / 5", s.watchedLabel)
        assertEquals(0f, s.progress, 0f)
        assertEquals("—", s.averageLabel)
        assertEquals(0, s.watchlist)
        assertFalse(s.hasPersonalData)
        assertEquals("All movies on the show", s.categorySource)
        assertEquals("All movies on the show", s.decadeSource)
        assertNull(s.topCategory)
        assertNull(s.favoriteDecade)
        assertEquals(10, s.ratings.size)
        assertTrue(s.ratings.all { it.count == 0 })
    }

    @Test fun missingCatalogIsSafe() {
        val s = StatsAnalytics.of(empty, PersonalRatings(), null)
        assertEquals(0f, s.progress, 0f)
        assertEquals("0 / 0", s.watchedLabel)
        assertTrue(s.decades.isEmpty())
        assertTrue(s.categories.isEmpty())
        assertEquals(0, ShowStats.of(null).movies)
    }

    @Test fun kpisCountOnlyShowMoviesAndIncludeArchivedSpins() {
        val log = SpinHistoryStore.Log(
            results = listOf(spin("a", "horror")),
            archivedTotal = 3,
            archivedMovieCounts = mapOf("b" to 3),
            archivedCategoryCounts = mapOf("comedy" to 3),
        )
        val r = PersonalRatings()
            .withHalfStars(8, "a", 1)
            .withHalfStars(5, "b", 1)
            .withStatus(WatchStatus.Watched, "removed", 1)
            .withStatus(WatchStatus.WantToWatch, "c", 1)
            .withStatus(WatchStatus.WantToWatch, "d", 1)
        val s = StatsAnalytics.of(log, r, catalog)
        assertEquals(4, s.totalSpins)
        assertEquals(2, s.watched)
        assertEquals(5, s.totalShowMovies)
        assertEquals(0.4f, s.progress, 0.0001f)
        assertEquals(3.25, s.averageStars!!, 0.0001)
        assertEquals(2, s.watchlist)
        assertEquals(listOf(CountedId("b", 3), CountedId("a", 1)), s.mostSpun)
        assertEquals(listOf("a", "b"), s.topRated.map { it.movieId })

        var all = PersonalRatings()
        movies.forEach { all = all.withStatus(WatchStatus.Watched, it.id, 1) }
        assertEquals(1f, StatsAnalytics.of(empty, all, catalog).progress, 0f)
    }

    @Test fun categoryChartUsesSpinCountsAndWheelColors() {
        val log = SpinHistoryStore.Log(results = listOf(spin("a", "horror"), spin("b", "horror"), spin("c", "comedy")))
        val s = StatsAnalytics.of(log, PersonalRatings(), catalog)
        assertEquals(listOf("horror", "comedy"), s.categories.map { it.id })
        assertEquals(listOf(2, 1), s.categories.map { it.count })
        assertEquals(catalog.categories.take(2).map { it.displayHex }, s.categories.map { it.colorHex })
        assertEquals("Horror", s.topCategory)
        assertEquals("Your spins by category", s.categorySource)

        val watched = PersonalRatings().withStatus(WatchStatus.Watched, "b", 1)
        val w = StatsAnalytics.of(empty, watched, catalog)
        assertEquals(listOf("comedy", "horror"), w.categories.map { it.id })
        assertEquals("Movies you've watched or spun", w.categorySource)
    }

    @Test fun ratingHistogramHasTenHalfStarBucketsAndIgnoresClearedRatings() {
        var r = PersonalRatings()
        for (h in 1..10) r = r.withHalfStars(h, "m$h", 1)
        r = r.withHalfStars(10, "extra", 1).withHalfStars(4, "cleared", 1).withHalfStars(null, "cleared", 2)
        val s = StatsAnalytics.of(empty, r, catalog)
        assertEquals(listOf("0.5", "1", "1.5", "2", "2.5", "3", "3.5", "4", "4.5", "5"), s.ratings.map { it.label })
        assertEquals(List(9) { 1 } + 2, s.ratings.map { it.count })
    }

    @Test fun decadesCountEachWatchedOrSpunMovieOnceAndKeepGaps() {
        val log = SpinHistoryStore.Log(results = listOf(spin("a", "horror"), spin("a", "horror"), spin("d", "drama"), spin("e", "drama")))
        val r = PersonalRatings().withStatus(WatchStatus.Watched, "a", 1).withStatus(WatchStatus.Watched, "b", 1)
        val s = StatsAnalytics.of(log, r, catalog)
        assertEquals(listOf("1980s", "1990s", "2000s", "2010s"), s.decades.map { it.label })
        assertEquals(listOf(2, 0, 0, 1), s.decades.map { it.count })
        assertEquals("1980s", s.favoriteDecade)
        assertTrue(s.decadeSource.startsWith("Movies you've watched or spun"))

        val catalogOnly = StatsAnalytics.decadeBuckets(movies)
        assertEquals(listOf(2, 1, 0, 1), catalogOnly.map { it.count })
    }

    @Test fun showNumbersDeduplicateEpisodesAndRankListeners() {
        val listeners = mapOf(
            "a" to agg(4.0, 2),
            "b" to agg(4.5, 1),
            "c" to agg(4.0, 8),
            "d" to agg(5.0, 0),
            "unknown" to agg(5.0),
        )
        val s = ShowStats.of(catalog, listOf("e1", "bonus"), listeners)
        assertEquals(5, s.episodes)
        assertEquals(4, s.movies)
        assertEquals(CountedId("1980s", 2), s.topDecade)
        assertEquals(CountedId("Comedy", 2), s.topCategory)
        assertEquals(listOf("b", "c", "a"), s.topListenerMovies.map { it.movie.id })
        assertNull(s.listenerMessage)
    }

    @Test fun realDinnersProduceDinnerStats() = runBlocking {
        val file = File("src/main/assets/dinners.json")
        val repo = DinnersRepository(bundled = { file.readBytes() })
        val d = ShowStats.of(catalog, dinners = repo.load()).dinners
        assertEquals(182, d.dinners)
        assertEquals(CountedId("Pork chops", 7), d.topMain)
        assertEquals(CountedId("Salad", 12), d.topSide)
        assertEquals(CountedId("Ice cream", 7), d.topDessert)
        assertEquals(98, d.withSides)
        assertEquals(47, d.withDessert)
        assertEquals(d, ShowStats.dinnerStats(DinnersJson.decode(file.readBytes())))
    }

    @Test fun dinnersIgnoreHiddenAndDuplicateRecords() {
        val one = DinnerRecord("S01E01", 1, 1, "found", listOf("Pizza", "pizza"), emptyList(), emptyList())
        val two = DinnerRecord("S01E02", 1, 2, "found", listOf("PIZZA"), listOf("Salad"), emptyList())
        val hidden = DinnerRecord("S01E03", 1, 3, "not_found", listOf("Soup"), emptyList(), emptyList())
        val blank = DinnerRecord("S01E04", 1, 4, "found", emptyList(), emptyList(), emptyList())
        val d = ShowStats.dinnerStats(DinnersCatalog(listOf(one, one, two, hidden, blank)))
        assertEquals(2, d.dinners)
        assertEquals(CountedId("Pizza", 2), d.topMain)
        assertNull(d.topDessert)
        assertEquals(0, ShowStats.dinnerStats(DinnersCatalog.EMPTY).dinners)
    }

    @Test fun communitySummaryLoadsThroughServiceAndOfflineFallsBack() = runBlocking {
        val store = FakeCommunityStore()
        store.ratings["a"] = mutableMapOf("x" to 8, "y" to 10)
        val service = CommunityService(store, InMemoryKeyValueStore())
        val loaded = service.loadStatsRatings()
        assertNotNull(loaded)
        assertEquals(4.5, loaded!!["a"]!!.average!!, 0.0001)
        assertEquals(2, loaded["a"]!!.count)

        store.fail = CommunityError.Offline()
        val offline = service.loadStatsRatings()
        assertNull(offline)
        val s = ShowStats.of(catalog, listeners = offline)
        assertTrue(s.topListenerMovies.isEmpty())
        assertEquals("Listener ratings will appear here when you're online.", s.listenerMessage)
        assertEquals(4, s.movies)
        assertEquals("No listener ratings yet.", ShowStats.of(catalog, listeners = emptyMap()).listenerMessage)
        assertEquals("Loading listener ratings…", ShowStats.of(catalog, loading = true).listenerMessage)
        assertNull(ListenerComparison.of(PersonalRatings().withHalfStars(8, "a", 1), catalog, offline))
    }

    @Test fun comparisonFindsAgreementAndDirectionalHotTakes() {
        val r = PersonalRatings()
            .withHalfStars(8, "a", 1) // 4
            .withHalfStars(10, "b", 1) // 5
            .withHalfStars(3, "c", 1) // 1.5
            .withHalfStars(6, "d", 1) // no listeners
        val listeners = mapOf("a" to agg(4.0), "b" to agg(4.0), "c" to agg(4.5), "e" to agg(1.0), "d" to agg(3.0, 0))
        val c = ListenerComparison.of(r, catalog, listeners)!!
        assertEquals("a", c.agreement.movie.id)
        assertEquals("c", c.hotTake!!.movie.id)
        assertEquals("−3★ lower", StatsFormat.difference(c.hotTake!!.difference))

        val higher = ListenerComparison.of(
            PersonalRatings().withHalfStars(10, "b", 1), catalog, mapOf("b" to agg(3.5)),
        )!!
        assertEquals("b", higher.agreement.movie.id)
        assertEquals("+1.5★ higher", StatsFormat.difference(higher.hotTake!!.difference))
    }

    @Test fun comparisonHiddenWithoutOverlapAndNoHotTakeWhenEveryoneAgrees() {
        assertNull(ListenerComparison.of(PersonalRatings(), catalog, mapOf("a" to agg(4.0))))
        val r = PersonalRatings().withHalfStars(8, "a", 1)
        assertNull(ListenerComparison.of(r, catalog, null))
        assertNull(ListenerComparison.of(r, catalog, mapOf("b" to agg(4.0))))
        assertNull(ListenerComparison.of(r, catalog, mapOf("a" to RatingAggregate(1, Double.NaN, emptyList()))))
        assertNull(ListenerComparison.of(r, catalog, mapOf("a" to agg(4.0)))!!.hotTake)
    }
}
