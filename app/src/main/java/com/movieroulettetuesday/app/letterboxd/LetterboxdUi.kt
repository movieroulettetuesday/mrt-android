package com.movieroulettetuesday.app.letterboxd

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.taste.LetterboxdResult
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

/** What the import did, in words (no counts of anything that left the phone: nothing does). */
data class LetterboxdReport(
    val ratings: Int,
    val watched: Int,
    val watchlist: Int,
    val notOnShow: List<String>,
    val skippedNotForMe: Int,
    val noFiles: Boolean = false,
) {
    val addedNothing: Boolean get() = ratings + watched + watchlist == 0

    val summary: String get() = when {
        noFiles -> "That file isn't a Letterboxd export. Pick the ZIP from letterboxd.com › Settings › Import & Export, or its ratings.csv, watched.csv or watchlist.csv."
        addedNothing -> "Everything from Letterboxd that's on the show is already in the app."
        else -> listOfNotNull(
            plural(ratings, "rating"), plural(watched, "watched movie"), plural(watchlist, "watchlist pick"),
        ).joinToString(", ", prefix = "Added ") + "."
    }

    companion object {
        private fun plural(n: Int, w: String) = if (n == 0) null else if (n == 1) "1 $w" else "$n ${w}s"

        fun of(result: LetterboxdResult): LetterboxdReport = LetterboxdReport(
            ratings = result.added.halfStars,
            watched = result.added.watched,
            watchlist = result.added.wantToWatch,
            notOnShow = result.unmatched.map { "${it.name} (${it.year})" }.distinct(),
            skippedNotForMe = result.skipped.map { it.movieId }.distinct().size,
        )
    }
}

@Composable
fun LetterboxdReportDialog(report: LetterboxdReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (report.noFiles) "Nothing to import" else "Letterboxd import") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(report.summary, Modifier.testTag("letterboxd-summary"))
                if (report.skippedNotForMe > 0) {
                    Text(
                        if (report.skippedNotForMe == 1) "1 movie you marked Not for me was left alone." else "${report.skippedNotForMe} movies you marked Not for me were left alone.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = MrtSpacing.sm).testTag("letterboxd-skipped"),
                    )
                }
                if (report.notOnShow.isNotEmpty()) {
                    Text("Not on the show yet (${report.notOnShow.size})", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = MrtSpacing.lg))
                    Text(report.notOnShow.take(50).joinToString("\n") + if (report.notOnShow.size > 50) "\n…" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = MrtSpacing.xs).testTag("letterboxd-unmatched"))
                }
                Text("Read on your phone. Nothing is sent, and nothing you already had was changed.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = MrtSpacing.lg))
            }
        },
        confirmButton = { TextButton(onDismiss, Modifier.testTag("letterboxd-done")) { Text("Done") } },
        modifier = Modifier.testTag("letterboxd-report"),
    )
}
