package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.movies.HalfStars
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.WatchStatus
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
        const val PAGE_LIMIT = 40

        /**
         * The full For You page: New to Me is the normal ranking; Rewatch Favorites ranks with rewatch on
         * and keeps only watched movies rated 4+ stars (8+ half-stars), the shared rule. Onboarding picks
         * are cleared from lovedMovies for that rank only (same as iOS ForYouPage.build) so a pick that
         * has been watched and rated 4+ appears here like any other favorite, while New to Me still
         * never suggests them back.
         */
        fun page(
            catalog: MovieCatalog,
            ratings: PersonalRatings,
            personalization: Personalization,
            services: MyServices,
            spins: List<SpinResult>,
            nowDay: Long,
            seed: Int = 0,
        ): ForYouPage {
            val tc = TasteAdapter.catalog(catalog)
            val state = TasteAdapter.state(ratings, personalization, TasteAdapter.serviceNames(catalog, services), spins)
            // Onboarding picks ("we won't suggest them back") are excluded from suggestions, not from
            // Rewatch Favorites: once watched and rated 4 stars or more they belong here like any other.
            val rewatch = TasteModel.rank(tc, state.copy(rewatch = true, lovedMovies = emptyList()), nowDay, seed, limit = catalog.movies.size)
                .filter { ratings.status(it.movieId) == WatchStatus.Watched && (ratings.halfStars(it.movieId) ?: 0) >= TasteModel.REWATCH_MIN_HALF_STARS }
            return ForYouPage(TasteModel.rank(tc, state, nowDay, seed, limit = PAGE_LIMIT), rewatch)
        }

        /** "If you like this": catalog movies from the shared related rule (feature overlap until related lists land). */
        fun related(catalog: MovieCatalog, ratings: PersonalRatings, personalization: Personalization, services: MyServices, movieId: String, nowDay: Long): List<RelatedItem> {
            val tc = TasteAdapter.catalog(catalog)
            val state = TasteAdapter.state(ratings, personalization, TasteAdapter.serviceNames(catalog, services), emptyList())
            return TasteModel.related(tc, state, movieId, nowDay).items.filter { it.movieId != null }
        }

        /**
         * The If You Like This row (movie and episode pages, 1.3): the same shared related rule with
         * `includeOffCatalog` on, so catalog and off-catalog films are sorted together by score (spec section 7).
         * Nothing else turns the decision on.
         */
        fun ifYouLikeThis(catalog: MovieCatalog, ratings: PersonalRatings, personalization: Personalization, services: MyServices, movieId: String, nowDay: Long): List<RelatedItem> {
            val tc = TasteAdapter.catalog(catalog)
            val state = TasteAdapter.state(ratings, personalization, TasteAdapter.serviceNames(catalog, services), emptyList())
            return TasteModel.related(tc, state, movieId, nowDay, decisions = TasteDecisions(includeOffCatalog = true)).items
        }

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

data class ForYouPage(val newToMe: List<RankedMovie>, val rewatch: List<RankedMovie>)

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
