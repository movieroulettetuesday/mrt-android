package com.movieroulettetuesday.app.movies

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.ui.MrtApp
import com.movieroulettetuesday.app.ui.theme.MrtTheme
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Spec §5.1: tapping a tag chip routes to the Movies tab root with that tag filter active. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class EnrichmentNavTest {
    @get:Rule val compose = createComposeRule()

    private fun waitFor(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun moviePageChipOpensMoviesRootFilteredToThatTag() {
        compose.setContent { MrtTheme { MrtApp() } }
        compose.onNodeWithTag("tab-movies").performClick()
        waitFor("movies-search")
        compose.onNodeWithTag("movies-search").performTextInput("outsiders")
        waitFor("movie-row-the-outsiders-1983")
        compose.onNodeWithTag("movie-row-the-outsiders-1983").performClick()
        waitFor("movie-synopsis-section")
        compose.onNodeWithTag("movie-detail").assertIsDisplayed()
        compose.onNodeWithTag("enrichment-tag-coming-of-age").performScrollTo().performClick()

        waitFor("active-tag-chip")
        compose.onNodeWithTag("tab-movies").assertIsSelected()
        compose.onNodeWithTag("screen-movies").assertIsDisplayed()
        compose.onNodeWithTag("movie-detail").assertDoesNotExist()
        compose.onNodeWithTag("active-tag-chip").assertIsDisplayed()
        // Search text cleared by the chip tap; the filtered list shows the tag's movies.
        compose.onNodeWithTag("movies-list").performScrollToNode(hasTestTag("movie-row-the-outsiders-1983"))
        compose.onNodeWithTag("movie-row-the-outsiders-1983").assertIsDisplayed()
        val app = ApplicationProvider.getApplicationContext<MrtApplication>()
        assertNull(app.pendingMovieTag.value)
    }

}
