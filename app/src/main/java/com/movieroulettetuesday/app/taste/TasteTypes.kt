package com.movieroulettetuesday.app.taste

/**
 * Inputs and outputs of the shared taste model v2 (mrt-shared `personalization/TASTE-MODEL.md`,
 * reference `taste.py`). Pure data: no Android types, so the model runs in plain JUnit against the
 * shared case files. Field names follow the spec's JSON keys.
 */

/** Streaming rows as the catalog lists them (provider display names). */
data class TasteStreaming(
    val updated: String? = null,
    val stream: List<String> = emptyList(),
    val free: List<String> = emptyList(),
    val rent: List<String> = emptyList(),
    val buy: List<String> = emptyList(),
)

/** One entry of a movie's precomputed `related` list: a catalog movie or an off-catalog TMDB film. */
data class RelatedRef(val movieId: String? = null, val tmdbId: Int? = null)

data class TasteMovie(
    val id: String,
    val title: String,
    val year: Int,
    val genre: String,
    val categories: List<String> = emptyList(),
    val episodeIds: List<String> = emptyList(),
    val isInfamous: Boolean = false,
    val streaming: TasteStreaming? = null,
    val related: List<RelatedRef> = emptyList(),
)

/** A TMDB film the show hasn't covered (decision #6, 1.3). Features are genre + decade only. */
data class OffCatalogMovie(val tmdbId: Int, val title: String, val year: Int, val genre: String)

data class TasteCatalog(
    val movies: List<TasteMovie>,
    /** Episode GUIDs, newest first (drives the show prior). */
    val episodeOrder: List<String> = emptyList(),
    /** Keyed `tmdb:<id>`. */
    val offCatalog: Map<String, OffCatalogMovie> = emptyMap(),
) {
    val byId: Map<String, TasteMovie> = movies.associateBy { it.id }
}

object WatchState {
    const val WATCHED = "watched"
    const val WANT_TO_WATCH = "wantToWatch"
}

/** One movie's on-device record. `status` is the raw iOS value ("watched" | "wantToWatch"). */
data class TasteEntry(val halfStars: Int? = null, val status: String? = null, val notInterested: Boolean = false) {
    val isEmpty: Boolean get() = (halfStars ?: 0) <= 0 && status == null && !notInterested
}

data class KeptSpin(val movieId: String, val day: Long)

/**
 * The user's on-device state as the model sees it. Every key is optional in the spec; the defaults
 * here are the spec's "absent" behavior. [personal] keeps insertion order (it feeds float sums).
 */
data class TasteState(
    val personal: Map<String, TasteEntry> = emptyMap(),
    val keptSpins: List<KeptSpin> = emptyList(),
    val lovedMovies: List<String> = emptyList(),
    /** Service display names (brand-matched, so "Netflix" matches "Netflix Standard with Ads"). */
    val services: List<String> = emptyList(),
    /** Movie ids of past spins, oldest first. */
    val recentSpins: List<String> = emptyList(),
    val personalize: Boolean = true,
    /** null = the decision default (#5). */
    val rewatch: Boolean? = null,
    val onboarded: Boolean = false,
    val onboardingDismissed: Boolean = false,
    val existingUser: Boolean = false,
    val remindersOn: Boolean = true,
    val lastReminderDay: Long? = null,
)

/** Matthew's Needs-OK #4/#5/#6, all at the approved defaults ("Go with defaults", Dec 1 2026). */
data class TasteDecisions(
    /** "card" | "sheet" | "none" */
    val onboardingExistingUsers: String = "card",
    val rewatchDefault: Boolean = false,
    val includeOffCatalog: Boolean = false,
) {
    companion object {
        val DEFAULT = TasteDecisions()
    }
}

/** App-written reasons (fixed copy; never model text). */
sealed interface Reason {
    data object OnWatchlist : Reason
    data class BecauseYouLiked(val movieId: String) : Reason
    data class OnYourServices(val provider: String) : Reason
    data class FreeOn(val provider: String) : Reason
    data class FromEpisode(val episodeId: String) : Reason
    data class SameCategory(val categoryId: String) : Reason
    data class SameGenre(val genre: String) : Reason
    data class SameDecade(val decade: Int) : Reason
    data class RecommendedWith(val movieId: String) : Reason
    data object NotOnShowYet : Reason
    data class WeCovered(val movieId: String) : Reason
}

data class RankedMovie(val movieId: String, val score: Double, val reasons: List<Reason>)

/** A films-like-X item: a catalog movie ([movieId]) or, with decision #6, an off-catalog film. */
data class RelatedItem(
    val movieId: String? = null,
    val tmdbId: Int? = null,
    val title: String? = null,
    val year: Int? = null,
    val score: Double,
    val reasons: List<Reason>,
)

data class RelatedResult(val items: List<RelatedItem>, val showRow: Boolean)

data class SpinForMePick(val movieId: String, val categoryId: String, val poolSize: Int)

data class RankedEpisode(val episodeId: String, val score: Double, val reasons: List<Reason>)

sealed interface MoviesRow {
    data object OnboardingSheet : MoviesRow
    data object OnboardingCard : MoviesRow
    data object ForYou : MoviesRow
    data class BecauseYouLiked(val movieId: String) : MoviesRow
    data class WatchlistOnServices(val count: Int) : MoviesRow
    data object AllMovies : MoviesRow
}

data class UpcomingEpisode(val movieId: String, val episodeDay: Long)

data class ReminderPick(val movieId: String, val episodeDay: Long, val because: String)

/** One CSV row from a Letterboxd export. Year and Rating arrive as strings, as in the real files. */
data class LetterboxdRow(val name: String, val year: String, val rating: String? = null)

data class LetterboxdFiles(
    val ratings: List<LetterboxdRow> = emptyList(),
    val watched: List<LetterboxdRow> = emptyList(),
    val watchlist: List<LetterboxdRow> = emptyList(),
)

data class LetterboxdAdded(val halfStars: Int = 0, val watched: Int = 0, val wantToWatch: Int = 0)

data class LetterboxdUnmatched(val file: String, val name: String, val year: Int)

data class LetterboxdSkipped(val file: String, val name: String, val year: Int, val movieId: String, val reason: String)

data class LetterboxdResult(
    val personal: Map<String, TasteEntry>,
    val added: LetterboxdAdded,
    val unmatched: List<LetterboxdUnmatched>,
    val skipped: List<LetterboxdSkipped>,
)

/** Where to Watch row. `type`: included | free | stream | rent | buy. `badge`: yourService | freeWithAds | rentOrBuy | null. */
data class OfferRow(val type: String, val provider: String, val badge: String?, val offerUrl: String? = null)

data class Offers(val asOf: String?, val showAsOf: Boolean, val badgesHidden: Boolean, val rows: List<OfferRow>)

data class TitleYear(val title: String, val year: Int)

data class WhyContext(
    val movie: TitleYear,
    val anchor: TitleYear? = null,
    val catalogTitles: List<String> = emptyList(),
    val providers: List<String> = emptyList(),
)

data class WhyCheck(val ok: Boolean, val rule: String?)
