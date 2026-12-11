package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.roulette.SpinResult
import java.time.Instant
import java.time.ZoneId

/** Builds the shared model's inputs from the app's stores. All on device. */
object TasteAdapter {
    fun movie(m: Movie) = TasteMovie(
        id = m.id,
        title = m.title,
        year = m.year,
        genre = m.genre,
        categories = m.categories,
        episodeIds = m.episodeIds,
        // The legacy isInfamous key is ignored by CatalogJson (all false in the catalog); see notes/1.2-questions.md #6.
        isInfamous = false,
        streaming = m.streaming?.let { s ->
            TasteStreaming(s.updated, s.stream.map { it.name }, s.free.map { it.name }, s.rent.map { it.name }, s.buy.map { it.name })
        },
        // `related`: catalog ids (1.2) then off-catalog tmdb refs (1.3); empty → the model's feature-overlap fallback.
        related = m.related.map { RelatedRef(movieId = it) } + m.relatedTmdbIds.map { RelatedRef(tmdbId = it) },
    )

    /**
     * Episode order (MRT App ruling, Dec 1, matches iOS): the catalog's distinct episode ids sorted by
     * the number after "Buzzsprout-", descending (newest first). No titles, no feed order. Ids without
     * that number (none today) go last, by id, so the order stays total.
     */
    fun episodeOrder(catalog: MovieCatalog): List<String> =
        catalog.movies.flatMap { it.episodeIds }.distinct()
            .sortedWith(compareByDescending<String> { buzzsproutNumber(it) ?: -1L }.thenBy { it })

    fun buzzsproutNumber(id: String): Long? = id.substringAfter("Buzzsprout-", "").takeIf { it.isNotEmpty() }?.toLongOrNull()

    fun catalog(catalog: MovieCatalog) = TasteCatalog(
        catalog.movies.map(::movie), episodeOrder(catalog),
        offCatalog = catalog.offCatalog.mapValues { (_, o) -> OffCatalogMovie(o.tmdbId, o.title, o.year, o.genre) },
    )

    /** My Services are provider ids; the model matches display names by brand. */
    fun serviceNames(catalog: MovieCatalog?, services: MyServices): List<String> {
        if (catalog == null || services.isEmpty) return emptyList()
        val names = LinkedHashSet<String>()
        for (m in catalog.movies) {
            val s = m.streaming ?: continue
            for (p in s.stream + s.free) if (services.contains(p.id)) names += p.name
        }
        return names.toList()
    }

    fun day(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toEpochDay()

    fun state(
        ratings: PersonalRatings,
        p: Personalization,
        serviceNames: List<String>,
        spins: List<SpinResult>,
    ): TasteState {
        val personal = LinkedHashMap<String, TasteEntry>()
        val hidden = p.notForMe.toSet()
        for ((id, e) in ratings.entries.entries.sortedWith(compareBy({ it.value.updatedAt }, { it.key }))) {
            personal[id] = TasteEntry(e.ratedHalfStars, e.status?.raw, id in hidden)
        }
        for (id in p.notForMe) if (id !in personal) personal[id] = TasteEntry(notInterested = true)
        return TasteState(
            personal = personal,
            keptSpins = p.keptSpins.map { KeptSpin(it.movieId, it.day) },
            lovedMovies = p.lovedMovies,
            services = serviceNames,
            recentSpins = spins.map { it.movieId },
            personalize = p.personalize,
            onboarded = p.onboarded,
            onboardingDismissed = p.onboardingDismissed,
            existingUser = p.existingUser ?: false,
        )
    }

    /** existingUser rule (MRT App, Dec 1): any ratings, watched, watchlist, spins or chosen services. */
    fun hasExistingData(ratings: PersonalRatings, spinCount: Int, services: MyServices): Boolean =
        ratings.entries.isNotEmpty() || spinCount > 0 || !services.isEmpty
}
