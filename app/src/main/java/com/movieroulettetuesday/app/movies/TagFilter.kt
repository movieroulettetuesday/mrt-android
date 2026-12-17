package com.movieroulettetuesday.app.movies

import com.movieroulettetuesday.app.catalog.EnrichmentCatalog
import com.movieroulettetuesday.app.catalog.Movie

/**
 * Display formatting and case-insensitive normalization for enrichment tag chips.
 *
 * Kept isolated here so tag-filter behaviour can be adjusted in one place once the iOS
 * enrichment spec (/workspace/mrt-shared/specs/enrichment-synopsis-tags.md) lands.
 */
object EnrichmentTags {
    private val decadePattern = Regex("""(?<![0-9’'])\b([2-9]0s)\b""")
    private val whitespacePattern = Regex("""\s+""")
    private val leadingDecadeApostrophe = Regex("""^'(\d0s)""")

    /** Formats a raw slug like "coming-of-age" -> "Coming of age", "80s-nostalgia" -> "’80s nostalgia". */
    fun displayLabel(rawTag: String): String {
        val cleaned = rawTag.trim().replace('-', ' ').replace(whitespacePattern, " ")
        if (cleaned.isEmpty()) return ""
        val withDecades = decadePattern.replace(cleaned) { "’" + it.groupValues[1] }
        return if (withDecades.startsWith("’")) {
            withDecades
        } else {
            withDecades.replaceFirstChar { it.uppercaseChar() }
        }
    }

    /** Case-insensitive canonical form for comparing raw slugs and formatted display labels. */
    fun normalize(tag: String): String =
        tag.trim()
            .lowercase()
            .replace('’', '\'')
            .replace(leadingDecadeApostrophe, "$1")
            .replace('-', ' ')
            .replace(whitespacePattern, " ")
}

/**
 * Provisional single-tag filter for the Movies tab (kept isolated for easy updates):
 * tapping a tag chip opens Movies filtered to movies with a visible (high/medium) enrichment
 * entry containing a case-insensitive match for that tag.
 */
object TagFilter {
    fun matches(enrichment: EnrichmentCatalog, movieId: String, activeTag: String): Boolean {
        val needle = EnrichmentTags.normalize(activeTag)
        if (needle.isEmpty()) return true
        val entry = enrichment.visibleFor(movieId) ?: return false
        return entry.tags.any { EnrichmentTags.normalize(it) == needle }
    }

    fun filter(movies: List<Movie>, enrichment: EnrichmentCatalog, activeTag: String): List<Movie> {
        if (activeTag.isBlank()) return movies
        return movies.filter { matches(enrichment, it.id, activeTag) }
    }
}
