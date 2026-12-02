package com.movieroulettetuesday.app.letterboxd

import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.movies.PersonalMovieEntry
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.taste.LetterboxdFiles
import com.movieroulettetuesday.app.taste.LetterboxdResult
import com.movieroulettetuesday.app.taste.LetterboxdRow
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.taste.TasteAdapter
import com.movieroulettetuesday.app.taste.TasteModel
import com.movieroulettetuesday.app.taste.WatchState
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Letterboxd import (1.2): the export ZIP, or its `ratings.csv` / `watched.csv` / `watchlist.csv`.
 * Parsing is local; matching and fill-only rules are the shared `letterboxd_import` (catalog movies only,
 * Not for me is respected, nothing is overwritten). Nothing leaves the phone.
 */
object LetterboxdImport {
    enum class Kind(val file: String) { Ratings("ratings.csv"), Watched("watched.csv"), Watchlist("watchlist.csv") }

    /** RFC 4180-ish: quoted fields, doubled quotes, commas and newlines inside quotes, CRLF, a BOM. */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val f = StringBuilder()
        var q = false
        var i = if (text.startsWith("\uFEFF")) 1 else 0
        while (i < text.length) {
            val c = text[i]
            if (q) {
                if (c == '"') { if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else q = false } else f.append(c)
            } else when (c) {
                '"' -> q = true
                ',' -> { row += f.toString(); f.setLength(0) }
                '\r' -> {}
                '\n' -> { row += f.toString(); f.setLength(0); rows += row; row = ArrayList() }
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row += f.toString(); rows += row }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    /** Rows by header name; files without Name and Year give nothing. Ratings rows need a Rating. */
    fun rows(text: String, kind: Kind): List<LetterboxdRow> {
        val all = parseCsv(text)
        val head = all.firstOrNull()?.map { it.trim() } ?: return emptyList()
        val n = head.indexOf("Name"); val y = head.indexOf("Year"); val r = head.indexOf("Rating")
        if (n < 0 || y < 0 || (kind == Kind.Ratings && r < 0)) return emptyList()
        return all.drop(1).mapNotNull { cells ->
            val name = cells.getOrNull(n)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val rating = if (r >= 0) cells.getOrNull(r)?.takeIf { it.isNotBlank() } else null
            if (kind == Kind.Ratings && rating?.toDoubleOrNull() == null) return@mapNotNull null
            LetterboxdRow(name, cells.getOrNull(y).orEmpty(), rating)
        }
    }

    fun kindOf(fileName: String): Kind? = fileName.substringAfterLast('/').lowercase().let { n -> Kind.entries.firstOrNull { it.file == n } }

    /** Only the export's top-level files count (`likes/films.csv` etc. are ignored). */
    fun readZip(stream: InputStream): Map<Kind, String> {
        val out = LinkedHashMap<Kind, String>()
        ZipInputStream(stream).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && !e.name.trimStart('/').contains('/')) {
                    kindOf(e.name)?.let { out[it] = z.readBytes().toString(Charsets.UTF_8) }
                }
            }
        }
        return out
    }

    fun files(texts: Map<Kind, String>) = LetterboxdFiles(
        ratings = texts[Kind.Ratings]?.let { rows(it, Kind.Ratings) }.orEmpty(),
        watched = texts[Kind.Watched]?.let { rows(it, Kind.Watched) }.orEmpty(),
        watchlist = texts[Kind.Watchlist]?.let { rows(it, Kind.Watchlist) }.orEmpty(),
    )

    fun run(catalog: MovieCatalog, ratings: PersonalRatings, p: Personalization, files: LetterboxdFiles): LetterboxdResult =
        TasteModel.letterboxdImport(TasteAdapter.catalog(catalog), TasteAdapter.state(ratings, p, emptyList(), emptyList()), files)

    /** The entries the import filled in, as app entries, for [com.movieroulettetuesday.app.movies.PersonalRatingsStore.importEntries]. */
    fun changes(result: LetterboxdResult, before: PersonalRatings): Map<String, PersonalMovieEntry> =
        result.personal.mapNotNull { (id, e) ->
            val status = when (e.status) { WatchState.WATCHED -> WatchStatus.Watched; WatchState.WANT_TO_WATCH -> WatchStatus.WantToWatch; else -> null }
            val cur = before.entries[id]
            if (e.notInterested || (cur?.ratedHalfStars == e.halfStars && cur?.status == status)) null
            else id to PersonalMovieEntry(e.halfStars, status)
        }.toMap()
}
