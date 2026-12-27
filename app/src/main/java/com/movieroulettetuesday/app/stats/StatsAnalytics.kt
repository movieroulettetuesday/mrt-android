package com.movieroulettetuesday.app.stats

import com.movieroulettetuesday.app.catalog.CategoryPalette
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.community.RatingAggregate
import com.movieroulettetuesday.app.episodes.DinnerRecord
import com.movieroulettetuesday.app.episodes.DinnersCatalog
import com.movieroulettetuesday.app.movies.HalfStars
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.PersonalRatingsSummary
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.roulette.SpinStats
import java.util.Locale
import kotlin.math.abs

data class StatsBucket(val id: String, val label: String, val count: Int, val colorHex: String? = null)

data class StatsAnalytics(
    val totalSpins: Int,
    val watched: Int,
    val totalShowMovies: Int,
    val averageStars: Double?,
    val watchlist: Int,
    val categories: List<StatsBucket>,
    val categorySource: String,
    val ratings: List<StatsBucket>,
    val decades: List<StatsBucket>,
    val decadeSource: String,
    val favoriteDecade: String?,
    val topCategory: String?,
    val mostSpun: List<CountedId>,
    val topRated: List<PersonalRatingsSummary.Rated>,
    val hasPersonalData: Boolean,
) {
    val progress: Float get() = if (totalShowMovies <= 0) 0f else (watched.toFloat() / totalShowMovies).coerceIn(0f, 1f)
    val watchedLabel: String get() = "$watched / $totalShowMovies"
    val averageLabel: String get() = averageStars?.let { StatsFormat.stars(it) + "★" } ?: "—"

    companion object {
        fun of(log: SpinHistoryStore.Log, personal: PersonalRatings, catalog: MovieCatalog?): StatsAnalytics {
            val spins = SpinStats(log)
            val mine = PersonalRatingsSummary.of(personal, catalog)
            val movies = catalog?.movies.orEmpty().distinctBy { it.id }
            val watched = movies.filter { it.id in personal.watched }
            val spun = spins.movieCounts.filterValues { it > 0 }
            val personalMovies = movies.filter { it.id in personal.watched || it.id in spun }

            fun category(id: String, count: Int) = StatsBucket(
                id, catalog?.category(id)?.displayName ?: id, count,
                catalog?.category(id)?.displayHex ?: CategoryPalette.hex(id),
            )
            fun categoryCounts(list: List<Movie>): List<StatsBucket> {
                val counts = LinkedHashMap<String, Int>()
                list.forEach { m -> m.categories.distinct().forEach { counts[it] = (counts[it] ?: 0) + 1 } }
                return ranked(counts).map { category(it.id, it.count) }
            }
            val spinCategories = ranked(spins.categoryCounts.filterValues { it > 0 }).map { category(it.id, it.count) }
            val (categories, categorySource) = when {
                spinCategories.isNotEmpty() -> spinCategories to "Your spins by category"
                personalMovies.isNotEmpty() -> categoryCounts(personalMovies) to "Movies you've watched or spun"
                else -> categoryCounts(movies) to "All movies on the show"
            }
            val hasPersonalDecades = personalMovies.any { it.year > 0 }
            val decades = decadeBuckets(if (hasPersonalDecades) personalMovies else movies)
            val favorite = if (!hasPersonalDecades) null else decades.filter { it.count > 0 }
                .sortedWith(compareByDescending<StatsBucket> { it.count }.thenBy { it.id.toInt() }).firstOrNull()?.label

            return StatsAnalytics(
                totalSpins = spins.totalSpins,
                watched = watched.size,
                totalShowMovies = movies.size,
                averageStars = mine.averageStars,
                watchlist = mine.watchlistCount,
                categories = categories,
                categorySource = categorySource,
                ratings = (1..10).map { h -> StatsBucket("$h", HalfStars.label(h), mine.distribution[h - 1]) },
                decades = decades,
                decadeSource = if (hasPersonalDecades) "Movies you've watched or spun (each movie counted once)" else "All movies on the show",
                favoriteDecade = favorite,
                topCategory = if (spinCategories.isNotEmpty() || personalMovies.isNotEmpty()) categories.firstOrNull()?.label else null,
                mostSpun = ranked(spun).take(5),
                topRated = mine.topRated,
                hasPersonalData = spins.totalSpins > 0 || mine.ratedCount > 0 || mine.watchlistCount > 0 || mine.watchedCount > 0,
            )
        }

        internal fun ranked(counts: Map<String, Int>): List<CountedId> =
            counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { CountedId(it.key, it.value) }

        fun decadeBuckets(movies: List<Movie>): List<StatsBucket> {
            val counts = movies.filter { it.year > 0 }.groupingBy { it.year / 10 * 10 }.eachCount()
            if (counts.isEmpty()) return emptyList()
            return (counts.keys.min()..counts.keys.max() step 10).map { d ->
                StatsBucket("$d", "${d}s", counts[d] ?: 0)
            }
        }
    }
}

object StatsFormat {
    fun stars(value: Double): String {
        val rounded = Math.round(value * 10.0) / 10.0
        return if (rounded == Math.floor(rounded)) "${rounded.toInt()}" else String.format(Locale.US, "%.1f", rounded)
    }

    fun difference(value: Double): String {
        if (abs(value) < 0.000001) return "Exact match"
        val magnitude = abs(value)
        val text = if (magnitude < 0.05) "<0.1" else stars(magnitude)
        return if (value > 0) "+$text★ higher" else "−$text★ lower"
    }
}

data class ListenerMovie(val movie: Movie, val average: Double, val count: Int)

data class DinnerStats(
    val dinners: Int,
    val topMain: CountedId?,
    val topSide: CountedId?,
    val topDessert: CountedId?,
    val withSides: Int,
    val withDessert: Int,
)

data class ShowStats(
    val episodes: Int,
    val movies: Int,
    val topDecade: CountedId?,
    val topCategory: CountedId?,
    val topListenerMovies: List<ListenerMovie>,
    val listenerMessage: String?,
    val dinners: DinnerStats,
) {
    companion object {
        fun of(
            catalog: MovieCatalog?,
            feedEpisodeIds: Collection<String> = emptyList(),
            listeners: Map<String, RatingAggregate>? = null,
            dinners: DinnersCatalog = DinnersCatalog.EMPTY,
            loading: Boolean = false,
        ): ShowStats {
            val covered = catalog?.movies.orEmpty().distinctBy { it.id }.filter { it.episodeIds.isNotEmpty() }
            val episodeIds = HashSet<String>()
            covered.forEach { m -> m.episodeIds.filter { it.isNotBlank() }.forEach(episodeIds::add) }
            feedEpisodeIds.filter { it.isNotBlank() }.forEach(episodeIds::add)
            val decades = covered.filter { it.year > 0 }.groupingBy { "${it.year / 10 * 10}s" }.eachCount()
            val categories = LinkedHashMap<String, Int>()
            covered.forEach { m -> m.categories.distinct().forEach { categories[it] = (categories[it] ?: 0) + 1 } }
            val topCategory = StatsAnalytics.ranked(categories).firstOrNull()?.let {
                CountedId(catalog?.category(it.id)?.displayName ?: it.id, it.count)
            }
            val topListeners = catalog?.movies.orEmpty().distinctBy { it.id }.mapNotNull { m ->
                val a = listeners?.get(m.id)
                if (validListener(a)) ListenerMovie(m, a!!.average!!, a.count) else null
            }.sortedWith(
                compareByDescending<ListenerMovie> { it.average }
                    .thenByDescending { it.count }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.movie.title }
                    .thenBy { it.movie.id },
            ).take(5)
            val message = when {
                topListeners.isNotEmpty() -> null
                loading -> "Loading listener ratings…"
                listeners == null -> "Listener ratings will appear here when you're online."
                else -> "No listener ratings yet."
            }
            return ShowStats(
                episodes = episodeIds.size,
                movies = covered.size,
                topDecade = StatsAnalytics.ranked(decades).firstOrNull(),
                topCategory = topCategory,
                topListenerMovies = topListeners,
                listenerMessage = message,
                dinners = dinnerStats(dinners),
            )
        }

        internal fun validListener(a: RatingAggregate?): Boolean =
            a != null && a.count > 0 && a.average != null && a.average.isFinite() && a.average in 0.5..5.0

        fun dinnerStats(catalog: DinnersCatalog): DinnerStats {
            val visible = catalog.records.distinctBy { it.key }.filter { it.isVisible }
            fun top(items: (DinnerRecord) -> List<String>): CountedId? {
                val counts = LinkedHashMap<String, Int>()
                val names = HashMap<String, String>()
                visible.forEach { r ->
                    items(r).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }.forEach {
                        val key = it.lowercase(Locale.ROOT)
                        names.putIfAbsent(key, it)
                        counts[key] = (counts[key] ?: 0) + 1
                    }
                }
                return StatsAnalytics.ranked(counts).firstOrNull()?.let { CountedId(names.getValue(it.id), it.count) }
            }
            return DinnerStats(
                dinners = visible.size,
                topMain = top { it.mains },
                topSide = top { it.sides },
                topDessert = top { it.dessert },
                withSides = visible.count { r -> r.sides.any { it.isNotBlank() } },
                withDessert = visible.count { r -> r.dessert.any { it.isNotBlank() } },
            )
        }
    }
}

data class RatingComparison(val movie: Movie, val user: Double, val listeners: Double) {
    val difference: Double get() = user - listeners
}

data class ListenerComparison(val agreement: RatingComparison, val hotTake: RatingComparison?) {
    companion object {
        /** Null hides the section: no community data, or no movie rated by both. */
        fun of(personal: PersonalRatings, catalog: MovieCatalog?, listeners: Map<String, RatingAggregate>?): ListenerComparison? {
            if (catalog == null || listeners == null) return null
            val all = catalog.movies.distinctBy { it.id }.mapNotNull { m ->
                val mine = personal.halfStars(m.id) ?: return@mapNotNull null
                val a = listeners[m.id]
                if (!ShowStats.validListener(a)) null else RatingComparison(m, HalfStars.stars(mine), a!!.average!!)
            }.sortedBy { it.movie.id }
            if (all.isEmpty()) return null
            val agreement = all.minBy { abs(it.difference) }
            val largest = all.maxOf { abs(it.difference) }
            val hotTake = if (largest < 0.000001) null else {
                val candidates = all.filter { abs(abs(it.difference) - largest) < 0.000001 }
                candidates.firstOrNull { it.movie.id != agreement.movie.id } ?: candidates.first()
            }
            return ListenerComparison(agreement, hotTake)
        }
    }
}
