package com.movieroulettetuesday.app.roulette

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.Reason
import com.movieroulettetuesday.app.taste.SpinOptions
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.taste.TasteCatalog
import com.movieroulettetuesday.app.taste.TasteModel
import com.movieroulettetuesday.app.taste.WatchState

/** A taste-weighted pick for one spin: the wheel is aimed at [movie]'s first category. */
data class SpinForMeChoice(val movie: Movie, val isRewatch: Boolean, val ratedHalfStars: Int? = null)

/**
 * 1.3 Spin options as the Roulette view model sees them. [Classic] is the default: no options, so a
 * spin is exactly the 1.0 spin.
 */
interface SpinPlanner {
    /** Spin for me is on and allowed (Personalize on). The idle hint says so. */
    val forMeActive: Boolean

    /** Only my services: a classic spin (and a jackpot) may only land on movies this accepts; null = any. */
    fun movieFilter(catalog: MovieCatalog): ((Movie) -> Boolean)?

    /** The taste pick for this [seed], or null for a classic spin (option off, Personalize off, empty pool). */
    fun forMe(catalog: MovieCatalog, history: List<SpinResult>, seed: Int): SpinForMeChoice?

    object Classic : SpinPlanner {
        override val forMeActive = false
        override fun movieFilter(catalog: MovieCatalog): ((Movie) -> Boolean)? = null
        override fun forMe(catalog: MovieCatalog, history: List<SpinResult>, seed: Int): SpinForMeChoice? = null
    }
}

/** The app's planner: shared taste model (`spin_for_me`) fed from the on-device stores. Nothing leaves the device. */
class TasteSpinPlanner(
    private val personalization: () -> Personalization,
    private val ratings: () -> PersonalRatings,
    private val services: () -> MyServices,
    private val today: () -> Long = { TasteAdapter.day(System.currentTimeMillis()) },
) : SpinPlanner {
    private val options: SpinOptions get() = personalization().spinOptions

    override val forMeActive: Boolean get() = options.spinForMe && personalization().personalize

    private fun servicesFilterOn(catalog: MovieCatalog): Boolean =
        options.onlyMyServices && TasteAdapter.serviceNames(catalog, services()).isNotEmpty()

    private fun onMyServices(movie: Movie, names: List<String>): Boolean =
        TasteModel.availability(TasteAdapter.movie(movie), names).second is Reason.OnYourServices

    override fun movieFilter(catalog: MovieCatalog): ((Movie) -> Boolean)? {
        if (!servicesFilterOn(catalog)) return null
        val names = TasteAdapter.serviceNames(catalog, services())
        return { onMyServices(it, names) }
    }

    override fun forMe(catalog: MovieCatalog, history: List<SpinResult>, seed: Int): SpinForMeChoice? {
        if (!forMeActive) return null
        val names = TasteAdapter.serviceNames(catalog, services())
        val full = TasteAdapter.catalog(catalog)
        val pool: TasteCatalog = if (servicesFilterOn(catalog)) {
            full.copy(movies = full.movies.filter { TasteModel.availability(it, names).second is Reason.OnYourServices })
        } else {
            full
        }
        val r = ratings()
        val state = TasteAdapter.state(r, personalization(), names, history).copy(rewatch = options.includeRewatches)
        val pick = runCatching { TasteModel.spinForMe(pool, state, today(), seed) }.getOrNull() ?: return null
        val movie = catalog.movie(pick.movieId) ?: return null
        val rewatch = r.status(movie.id)?.raw == WatchState.WATCHED || (r.halfStars(movie.id) ?: 0) > 0
        return SpinForMeChoice(movie, isRewatch = rewatch, ratedHalfStars = r.halfStars(movie.id)?.takeIf { it > 0 })
    }
}
