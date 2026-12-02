package com.movieroulettetuesday.app.movies

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.taste.OfferRow
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.taste.TasteModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Where to Watch on the shared offers rules (1.2): your services first, then free, stream, rent or buy;
 * one row per brand; no prices, no deal alerts. Stream rows link to the catalog's `offerLinks` official
 * page when the brand matches (taste-model `brandKey`) and show the name only otherwise. Your services and
 * free rows keep "Watch on X" through [ProviderLaunch] (installed-app detection).
 */
data class WhereToWatchOffers(val groups: List<Group>, val asOf: String?) {
    enum class Kind(val title: String, val tag: String, val watchButton: Boolean) {
        Included("On your services", "included", true),
        Free("Free", "free", true),
        Stream("Stream", "stream", false),
        RentOrBuy("Rent or buy", "rent-buy", false),
    }

    data class Item(val provider: StreamingInfo.Provider, val badge: String?, val offerUrl: String? = null)
    data class Group(val kind: Kind, val items: List<Item>)

    val isEmpty: Boolean get() = groups.isEmpty()

    companion object {
        private val AS_OF = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

        fun badgeLabel(badge: String?): String? = when (badge) {
            "yourService" -> "Your service"
            "freeWithAds" -> "Free with ads"
            else -> null // rentOrBuy: the group title already says it
        }

        fun of(movie: Movie, catalog: MovieCatalog?, services: MyServices, today: LocalDate = LocalDate.now()): WhereToWatchOffers {
            val s = movie.streaming ?: return WhereToWatchOffers(emptyList(), null)
            val names = TasteAdapter.serviceNames(catalog, services).ifEmpty {
                (s.stream + s.free).filter { services.contains(it.id) }.map { it.name }
            }
            val offers = TasteModel.offers(TasteAdapter.movie(movie), names, today.toString(), catalog?.offerLinks.orEmpty())
            val all = s.stream + s.free + s.rent + s.buy
            fun provider(row: OfferRow) = all.firstOrNull { it.name == row.provider } ?: StreamingInfo.Provider(-1, row.provider)
            val kinds = linkedMapOf<Kind, MutableList<Item>>()
            for (row in offers.rows) {
                val kind = when (row.type) {
                    "included" -> Kind.Included
                    "free" -> Kind.Free
                    "stream" -> Kind.Stream
                    else -> Kind.RentOrBuy
                }
                kinds.getOrPut(kind) { mutableListOf() } += Item(provider(row), if (offers.badgesHidden) null else badgeLabel(row.badge), row.offerUrl?.takeIf { it.startsWith("https://") })
            }
            val asOf = offers.asOf?.takeIf { offers.showAsOf }?.let { runCatching { LocalDate.parse(it.take(10)).format(AS_OF) }.getOrNull() }
            return WhereToWatchOffers(Kind.entries.mapNotNull { k -> kinds[k]?.let { Group(k, it) } }, asOf)
        }
    }
}
