package com.movieroulettetuesday.app.letterboxd

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.movieroulettetuesday.app.catalog.CatalogJson
import com.movieroulettetuesday.app.movies.PersonalMovieEntry
import com.movieroulettetuesday.app.movies.PersonalRatings
import com.movieroulettetuesday.app.movies.PersonalRatingsStore
import com.movieroulettetuesday.app.movies.WatchStatus
import com.movieroulettetuesday.app.screenshots.Shots
import com.movieroulettetuesday.app.settings.PersonalizationActions
import com.movieroulettetuesday.app.settings.PersonalizationScreen
import com.movieroulettetuesday.app.settings.PersonalizationSettings
import com.movieroulettetuesday.app.taste.Personalization
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
class LetterboxdImportTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val catalog = CatalogJson.decode(File("src/main/assets/movies.json").readBytes())
    private val thing = catalog.movies.first { it.title == "The Thing" }
    private val others = catalog.movies.filter { it.id != thing.id }.take(3)

    private val ratingsCsv = "\uFEFFDate,Name,Year,Letterboxd URI,Rating\r\n" +
        "2024-01-02,The Thing,${thing.year},https://boxd.it/x,4.5\r\n" +
        "2024-01-03,\"${others[0].title.replace("\"", "\"\"")}\",${others[0].year},https://boxd.it/y,3\r\n" +
        "2024-01-04,\"Paddington 2, the Sequel\",2017,https://boxd.it/z,5\r\n"
    private val watchedCsv = "Date,Name,Year,Letterboxd URI\n2024-01-05,${others[1].title.replace(",", "")},${others[1].year},u\n"
    private val watchlistCsv = "Date,Name,Year,Letterboxd URI\n2024-01-06,\"${others[2].title}\",${others[2].year},u\n"

    @Test fun csvHandlesQuotesCommasBomAndCrlf() {
        val rows = LetterboxdImport.parseCsv("a,\"b, c\",\"say \"\"hi\"\"\"\r\n\"multi\nline\",2,3\n\n")
        assertEquals(listOf(listOf("a", "b, c", "say \"hi\""), listOf("multi\nline", "2", "3")), rows)
        val r = LetterboxdImport.rows(ratingsCsv, LetterboxdImport.Kind.Ratings)
        assertEquals(3, r.size)
        assertEquals("Paddington 2, the Sequel", r[2].name)
        assertEquals("4.5", r[0].rating)
        assertEquals("not a Letterboxd file", emptyList<Any>(), LetterboxdImport.rows("foo,bar\n1,2\n", LetterboxdImport.Kind.Watched))
    }

    @Test fun zipReadsTopLevelFilesOnly() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                for ((n, t) in listOf("ratings.csv" to ratingsCsv, "watchlist.csv" to watchlistCsv, "likes/films.csv" to watchedCsv, "diary.csv" to watchedCsv)) {
                    z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry()
                }
            }
        }.toByteArray()
        val texts = LetterboxdImport.readZip(bytes.inputStream())
        assertEquals(setOf(LetterboxdImport.Kind.Ratings, LetterboxdImport.Kind.Watchlist), texts.keys)
    }

    @Test fun importFillsOnlyWhatsMissingAndRespectsNotForMe() {
        val store = PersonalRatingsStore(null)
        store.setHalfStars(10, thing.id) // already rated 5: the import must not lower it
        val p = Personalization(notForMe = listOf(others[2].id))
        val files = LetterboxdImport.files(mapOf(
            LetterboxdImport.Kind.Ratings to ratingsCsv, LetterboxdImport.Kind.Watched to watchedCsv, LetterboxdImport.Kind.Watchlist to watchlistCsv,
        ))
        val before = store.ratings.value
        val result = LetterboxdImport.run(catalog, before, p, files)
        store.importEntries(LetterboxdImport.changes(result, before))
        val after = store.ratings.value
        assertEquals(10, after.halfStars(thing.id))
        assertEquals(6, after.halfStars(others[0].id))
        assertEquals(WatchStatus.Watched, after.status(others[0].id))
        assertEquals(WatchStatus.Watched, after.status(others[1].id))
        assertEquals("Not for me wins", null, after.status(others[2].id))
        val report = LetterboxdReport.of(result)
        assertEquals(listOf("Paddington 2, the Sequel (2017)"), report.notOnShow)
        assertEquals(1, report.skippedNotForMe)
        assertTrue(report.summary, report.summary.startsWith("Added 1 rating"))
        // Running it again changes nothing.
        val again = LetterboxdImport.run(catalog, after, p, files)
        assertTrue(LetterboxdImport.changes(again, after).isEmpty())
        assertTrue(LetterboxdReport.of(again).addedNothing)
    }

    @Test fun importNeverDowngradesWatchedToWatchlist() {
        val store = PersonalRatingsStore(null)
        store.importEntries(mapOf("a" to PersonalMovieEntry(null, WatchStatus.Watched)))
        store.importEntries(mapOf("a" to PersonalMovieEntry(null, WatchStatus.WantToWatch)))
        assertEquals(WatchStatus.Watched, store.ratings.value.status("a"))
        assertEquals(PersonalRatings::class, store.ratings.value::class)
    }

    @Test fun settingsRowAndReportDialog() {
        var asked = false
        compose.setContent {
            MrtTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                PersonalizationScreen(
                    PersonalizationSettings(true, "Netflix", emptyList(), emptyList()),
                    PersonalizationActions({}, {}, {}, {}, {}, importLetterboxd = { asked = true }),
                )
                LetterboxdReportDialog(LetterboxdReport(12, 30, 5, listOf("Paddington 2 (2017)", "Aftersun (2022)"), 1)) {}
            } }
        }
        compose.onNodeWithTag("letterboxd-summary").assertTextContains("Added 12 ratings, 30 watched movies, 5 watchlist picks.")
        compose.onNodeWithTag("letterboxd-unmatched").assertIsDisplayed()
        Shots.save(compose.activity, "letterboxd-settings")
        compose.onNodeWithTag("letterboxd-done").performClick()
        compose.onNodeWithTag("import-letterboxd").performClick()
        assertTrue(asked)
    }
}
