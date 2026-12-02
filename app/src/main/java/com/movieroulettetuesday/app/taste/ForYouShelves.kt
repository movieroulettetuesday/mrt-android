package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.movies.HalfStars
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.roulette.SpinResult

/** Everything the Movies tab's personal shelves show, worked out on the device from the shared model. */
data class ForYouShelves(
    val rows: List<MoviesRow>,
    val forYou: List<RankedMovie>,
    val anchorId: String?,
    val because: List<RelatedItem>,
    val watchlistOnServices: Int,
) {
    val showsCard: Boolean get() = MoviesRow.OnboardingCard in rows

    companion object {
        val EMPTY = ForYouShelves(emptyList(), emptyList(), null, emptyList(), 0)

        fun build(
            catalog: MovieCatalog,
            ratings: PersonalRatings,
            personalization: Personalization,
            services: MyServices,
            spins: List<SpinResult>,
            nowDay: Long,
            seed: Int = 0,
        ): ForYouShelves {
            val tc = TasteAdapter.catalog(catalog)
            val state = TasteAdapter.state(ratings, personalization, TasteAdapter.serviceNames(catalog, services), spins)
            val rows = TasteModel.rows(tc, state, nowDay, seed)
            val anchor = rows.filterIsInstance<MoviesRow.BecauseYouLiked>().firstOrNull()?.movieId
            return ForYouShelves(
                rows = rows,
                forYou = TasteModel.rank(tc, state, nowDay, seed),
                anchorId = anchor,
                because = anchor?.let { TasteModel.related(tc, state, it, nowDay, seed).items }.orEmpty(),
                watchlistOnServices = rows.filterIsInstance<MoviesRow.WatchlistOnServices>().firstOrNull()?.count ?: 0,
            )
        }
    }
}

/**
 * Fixed, app-written reason copy (the spec's reasons; never model text). Mockup wording: "Because you
 * rated Hereditary 4½ stars", "Free on Kanopy", "From the episode “Possession”".
 */
object ReasonText {
    fun stars(h: Int): String = HalfStars.label(h).replace(".5", "½")

    fun full(r: Reason, catalog: MovieCatalog?, ratings: PersonalRatings, loved: List<String>, episodes: Map<String, PodcastEpisode>): String = when (r) {
        Reason.OnWatchlist -> "On your watchlist"
        is Reason.BecauseYouLiked -> {
            val title = catalog?.movie(r.movieId)?.title ?: "a movie you love"
            val h = ratings.halfStars(r.movieId)
            when {
                h != null -> "Because you rated $title ${stars(h)} stars"
                r.movieId in loved -> "Because you love $title"
                else -> "Because you liked $title"
            }
        }
        is Reason.OnYourServices -> "Streaming on ${r.provider}, one of your services"
        is Reason.FreeOn -> "Free on ${r.provider}"
        is Reason.FromEpisode -> episodeTitle(r.episodeId, catalog, episodes)?.let { "From the episode “$it”" } ?: "From an episode of the show"
        is Reason.SameCategory -> "Also in ${catalog?.category(r.categoryId)?.displayName ?: "the same category"}"
        is Reason.SameGenre -> "Another ${r.genre.lowercase()} pick"
        is Reason.SameDecade -> "Also from the ${r.decade}s"
        is Reason.RecommendedWith -> "Often recommended together"
        Reason.NotOnShowYet -> "Not on the show yet"
        is Reason.WeCovered -> "We covered ${catalog?.movie(r.movieId)?.title ?: "it"}"
    }

    /** One short line under a poster (the first reason). */
    fun short(r: Reason?, catalog: MovieCatalog?, ratings: PersonalRatings, loved: List<String>): String? = when (r) {
        null -> null
        Reason.OnWatchlist -> "On your watchlist"
        is Reason.BecauseYouLiked -> catalog?.movie(r.movieId)?.title?.let { "Like $it" }
        is Reason.OnYourServices -> "On ${r.provider}"
        is Reason.FreeOn -> "Free on ${r.provider}"
        is Reason.FromEpisode -> "From the show"
        is Reason.SameCategory -> catalog?.category(r.categoryId)?.name
        is Reason.SameGenre -> r.genre
        is Reason.SameDecade -> "${r.decade}s"
        else -> full(r, catalog, ratings, loved, emptyMap())
    }

    fun episodeTitle(guid: String, catalog: MovieCatalog?, episodes: Map<String, PodcastEpisode>): String? =
        episodes[guid]?.title ?: catalog?.movieForEpisodeGuid(guid)?.let { it.episodeTitle ?: it.title }
}
