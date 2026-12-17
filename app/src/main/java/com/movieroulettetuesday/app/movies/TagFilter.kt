package com.movieroulettetuesday.app.movies

import com.movieroulettetuesday.app.catalog.EnrichmentCatalog
import com.movieroulettetuesday.app.catalog.Movie

/**
 * Tag chip display labels, a port of iOS `EnrichmentCatalog.displayLabel(forTag:)`
 * (spec /workspace/mrt-shared/specs/enrichment-synopsis-tags.md §4).
 */
object EnrichmentTags {
    private val sciFi = Regex("sci fi", RegexOption.IGNORE_CASE)

    /**
     * 1. Trim; "" if empty. 2. "-" to spaces, then "sci fi" back to "sci-fi" (case-insensitive).
     * 3. A leading 2-digit decade ("80s", "80s nostalgia", "90s/2000s") gets an ASCII apostrophe.
     * 4. Otherwise sentence case: "coming-of-age" -> "Coming of age", "1970s" -> "1970s",
     *    "sci-fi-horror" -> "Sci-fi horror".
     */
    fun displayLabel(rawTag: String): String {
        val trimmed = rawTag.trim()
        if (trimmed.isEmpty()) return ""
        val spaced = sciFi.replace(trimmed.replace('-', ' '), "sci-fi")
        if (spaced.length >= 3 &&
            spaced[0] in '0'..'9' && spaced[1] in '0'..'9' &&
            (spaced[2] == 's' || spaced[2] == 'S') &&
            (spaced.length == 3 || spaced[3] == ' ' || spaced[3] == '/')
        ) {
            return "'" + spaced
        }
        return spaced.take(1).uppercase() + spaced.drop(1)
    }
}

/**
 * Single active enrichment tag filter on the Movies tab (spec §5). Matching is exact and
 * case-insensitive on trimmed tag strings; only high + medium entries match, and an unknown or
 * empty/whitespace tag returns an empty list.
 */
object TagFilter {
    fun matches(enrichment: EnrichmentCatalog, movieId: String, activeTag: String): Boolean {
        val needle = enrichment.normalizedTag(activeTag)
        if (needle.isEmpty()) return false
        val entry = enrichment.visibleFor(movieId) ?: return false
        return entry.tags.any { enrichment.normalizedTag(it) == needle }
    }

    fun filter(movies: List<Movie>, enrichment: EnrichmentCatalog, activeTag: String): List<Movie> =
        movies.filter { matches(enrichment, it.id, activeTag) }
}
