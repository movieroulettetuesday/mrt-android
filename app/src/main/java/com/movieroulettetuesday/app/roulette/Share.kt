package com.movieroulettetuesday.app.roulette

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.episodes.PodcastEpisode

/** iOS `MRTCore/ShareText.swift`: the text that rides along with the card. */
object ShareText {
    /** The episode to share: the newest of the movie's episodes the feed knows, else null. */
    fun episode(movie: Movie, episodesByGUID: Map<String, PodcastEpisode>): PodcastEpisode? =
        movie.episodeIds.mapNotNull { episodesByGUID[it] }.maxWithOrNull(compareBy { it.pubDate ?: Long.MIN_VALUE })

    fun spin(movie: Movie, episodesByGUID: Map<String, PodcastEpisode> = emptyMap()): String {
        var text = "Tonight’s Movie Roulette Tuesday spin: ${TextNits.clean(movie.title)} (${movie.year})."
        val ep = episode(movie, episodesByGUID)
        val title = (ep?.title ?: movie.episodeTitle)?.let(TextNits::clean)
        if (!title.isNullOrEmpty()) text += " We covered it in “$title”."
        ep?.link?.let(::stripTracking)?.let { text += " Listen: $it" }
        return text
    }

    /** Drops utm_* and other tracking query items from a link (query order and escaping kept). */
    fun stripTracking(link: String): String? {
        val hash = link.indexOf('#')
        val fragment = if (hash >= 0) link.substring(hash) else ""
        val noFragment = if (hash >= 0) link.substring(0, hash) else link
        val q = noFragment.indexOf('?')
        if (q < 0) return link
        val kept = noFragment.substring(q + 1).split('&').filter { item ->
            val name = item.substringBefore('=').lowercase()
            item.isNotEmpty() && !name.startsWith("utm_") && name !in setOf("fbclid", "gclid", "ref")
        }
        return noFragment.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + fragment
    }
}

/** iOS `TextNits`: collapse runs of spaces (and no-break spaces) and trim. */
object TextNits {
    fun clean(s: String): String = s.split(' ', '\u00A0').filter { it.isNotEmpty() }.joinToString(" ").trim()
}

/**
 * Share for a reveal (iOS RevealSheet `ShareLink`): the rendered [ShareCardRenderer] card as a PNG
 * through a FileProvider content URI, with the spin text and the movie title as the subject.
 * If the card can't be rendered or written, it falls back to the text-only share.
 */
object SpinShare {
    const val AUTHORITY_SUFFIX = ".share"
    const val CARD_DIR = "share"
    const val MIME_PNG = "image/png"

    fun authority(context: Context): String = context.packageName + AUTHORITY_SUFFIX

    /** Old messages (tests and callers without the feed) keep working. */
    fun message(movie: Movie, episodesByGUID: Map<String, PodcastEpisode> = emptyMap()): String = ShareText.spin(movie, episodesByGUID)

    fun textIntent(movie: Movie, episodesByGUID: Map<String, PodcastEpisode> = emptyMap()): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, movie.title)
            putExtra(Intent.EXTRA_TEXT, message(movie, episodesByGUID))
        }

    /** The image share: `image/png` + `EXTRA_STREAM` content URI, read grant on the intent and its ClipData. */
    fun imageIntent(movie: Movie, uri: Uri, episodesByGUID: Map<String, PodcastEpisode> = emptyMap()): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = MIME_PNG
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, movie.title)
            putExtra(Intent.EXTRA_TEXT, message(movie, episodesByGUID))
            clipData = ClipData.newRawUri(movie.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    fun chooser(send: Intent, title: String? = null): Intent = Intent.createChooser(send, title).apply {
        // The chooser needs the grant and ClipData too, or it can't show the thumbnail.
        send.clipData?.let { clipData = it }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Renders the card and writes it to `cache/share/` (older cards are deleted first). Null if it can't. */
    fun writeCard(context: Context, spec: ShareCardSpec): Uri? = runCatching {
        val dir = File(context.cacheDir, CARD_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "mrt-spin-${spec.title.filter(Char::isLetterOrDigit).take(40).ifEmpty { "card" }}.png")
        val bmp = ShareCardRenderer.render(context, spec)
        try {
            file.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bmp.recycle()
        }
        FileProvider.getUriForFile(context, authority(context), file)
    }.getOrNull()

    /** Builds the chooser for a reveal. Heavy (renders a bitmap): call off the main thread. */
    fun buildChooser(
        context: Context,
        reveal: RouletteViewModel.Reveal,
        episodesByGUID: Map<String, PodcastEpisode> = emptyMap(),
        isDark: Boolean = context.isSystemDarkMode(),
        categories: List<com.movieroulettetuesday.app.catalog.RouletteCategory> = emptyList(),
    ): Intent {
        val app = context.applicationContext as? com.movieroulettetuesday.app.MrtApplication
        val valentines = app?.preferences?.holidayTheme?.value == true &&
            com.movieroulettetuesday.app.holiday.ValentinesSeason.isActive(java.time.LocalDate.now())
        val holiday2027 = if (app?.preferences?.holidayTheme?.value == true) {
            com.movieroulettetuesday.app.holiday.HolidayTheme2027.forDate(java.time.LocalDate.now())
        } else null
        val uri = writeCard(context, ShareCardSpec.of(reveal, episodesByGUID, isDark = isDark, categories = categories, valentines = valentines, holiday2027 = holiday2027))
        val send = if (uri != null) imageIntent(reveal.movie, uri, episodesByGUID) else textIntent(reveal.movie, episodesByGUID)
        return chooser(send)
    }

    fun launch(context: Context, chooser: Intent) {
        context.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** "Discussed on …" line (RouletteCore/EpisodeLabel.swift, feed titles and SxEy once the feed is loaded). */
object EpisodeLabel {
    /** Resolve a Buzzsprout guid to a human title: feed title, else the catalog's episodeTitle, else the id. */
    const val SAMPLE_PREFIX = "sample-ep-"

    /** `sample-ep-6` -> 6 (placeholder ids in the bundled sample data). */
    fun sampleEpisodeNumber(id: String): Int? = if (id.startsWith(SAMPLE_PREFIX)) id.removePrefix(SAMPLE_PREFIX).toIntOrNull() else null

    fun title(id: String, movie: Movie? = null, episodesByGUID: Map<String, PodcastEpisode> = emptyMap()): String {
        episodesByGUID[id]?.let { return it.title }
        if (movie != null && movie.episodeTitle != null && id in movie.episodeIds) return movie.episodeTitle
        sampleEpisodeNumber(id)?.let { return "Episode $it" }
        return id
    }

    /** "Discussed on The Outsiders (S4E34)" etc. Port of `EpisodeLabel.discussedText`. */
    fun discussedText(movie: Movie, episodesByGUID: Map<String, PodcastEpisode> = emptyMap()): String {
        val ids = movie.episodeIds
        if (ids.isEmpty()) return "Not discussed on the show yet"
        val numbers = ids.mapNotNull(::sampleEpisodeNumber)
        if (numbers.size == ids.size) {
            return when (numbers.size) {
                1 -> "Discussed on Episode ${numbers[0]} (sample)"
                2 -> "Discussed on Episodes ${numbers[0]} & ${numbers[1]} (sample)"
                else -> "Discussed on Episode ${numbers[0]} + ${numbers.size - 1} more (sample)"
            }
        }
        fun label(id: String): String {
            val t = title(id, movie, episodesByGUID)
            return episodesByGUID[id]?.seasonEpisodeLabel?.let { "$t ($it)" } ?: t
        }
        // iOS 1.0.2 (EpisodeLabel.swift @ 7322559): one label per id, no collapse ("X & X" stays).
        // The Q9 collapse in discussedFormats.expected is not shipped on iOS, so Android doesn't either.
        val labels = ids.map(::label)
        return when (labels.size) {
            1 -> "Discussed on ${labels[0]}"
            2 -> "Discussed on ${labels[0]} & ${labels[1]}"
            else -> "Discussed on ${labels[0]} + ${labels.size - 1} more"
        }
    }
}
