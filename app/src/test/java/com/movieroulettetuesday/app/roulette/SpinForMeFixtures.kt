package com.movieroulettetuesday.app.roulette

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.WatchStatus

/** Four categories (a-d), four movies each ("a-1".."a-4"). Netflix (8) carries every "-1" and "-2"; "-3" is free on Tubi; "-4" is on Hulu (15). */
object SpinForMeFixtures {
    const val NETFLIX = 8
    const val HULU = 15
    private val cats = listOf("a", "b", "c", "d")

    private fun streaming(n: Int): StreamingInfo = when (n) {
        1, 2 -> StreamingInfo(updated = "2026-12-01", stream = listOf(StreamingInfo.Provider(NETFLIX, "Netflix")))
        3 -> StreamingInfo(updated = "2026-12-01", free = listOf(StreamingInfo.Provider(73, "Tubi TV")))
        else -> StreamingInfo(updated = "2026-12-01", stream = listOf(StreamingInfo.Provider(HULU, "Hulu")))
    }

    val catalog: MovieCatalog = MovieCatalog(
        schemaVersion = 2,
        categories = cats.mapIndexed { i, c ->
            RouletteCategory(id = c, name = c.uppercase(), fullName = "Category ${c.uppercase()}", colorHex = listOf("#C1121F", "#7B2CBF", "#E9C46A", "#2A9D8F")[i], movieIds = (1..4).map { "$c-$it" })
        },
        movies = cats.flatMap { c ->
            (1..4).map { n ->
                Movie(
                    id = "$c-$n", title = "Movie $c $n", year = 1990 + n, genre = "Drama", categories = listOf(c),
                    episodeIds = listOf("Buzzsprout-${100 + n}"), streaming = streaming(n),
                )
            }
        },
    )

    val allIds: List<String> = catalog.movies.map { it.id }

    /** [watched] id -> half stars (watched with a rating), applied in order. */
    fun ratings(vararg watched: Pair<String, Int>): PersonalRatings =
        watched.fold(PersonalRatings()) { r, (id, hs) -> r.withHalfStars(hs, id, 1L).withStatus(WatchStatus.Watched, id, 1L) }
}
