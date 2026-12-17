package com.movieroulettetuesday.app.roulette

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** The share image card (iOS `ShareCard.swift`) and its share intent (iOS `ShareLink`), plus the share text (iOS `ShareTextTests`). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareCardTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @org.junit.Before fun freshProvider() = resetFileProviderCache()

    private val spec = ShareCardSpec(
        title = "The Outsiders", year = 1983, categoryName = "Listener Picks", categoryHex = "#5E7DC0",
        episodeText = "Discussed on The Outsiders (S4E34)",
    )

    private fun movie(vararg episodeIds: String, episodeTitle: String? = null) =
        Movie(id = "m", title = "The  Thing", year = 1982, genre = "Horror", episodeIds = episodeIds.toList(), episodeTitle = episodeTitle)

    // ---- bitmap render ----

    @Test fun cardIs1080By1350() {
        val bmp = ShareCardRenderer.render(context, spec)
        assertEquals(1080, bmp.width)
        assertEquals(1350, bmp.height)
        assertEquals(Bitmap.Config.ARGB_8888, bmp.config)
    }

    @Test fun cardIsOpaqueAndNotBlank() {
        val bmp = ShareCardRenderer.render(context, spec)
        val colors = HashSet<Int>()
        for (y in 0 until bmp.height step 30) for (x in 0 until bmp.width step 30) {
            val px = bmp.getPixel(x, y)
            assertEquals("opaque at $x,$y", 255, px ushr 24)
            colors += px
        }
        assertTrue("a drawn card has many colors, not one fill", colors.size > 8)
    }

    @Test fun categoryCapsuleUsesTheCategoryColor() {
        val bmp = ShareCardRenderer.render(context, spec)
        val target = 0xFF5E7DC0.toInt()
        var found = false
        for (y in 0 until bmp.height step 3) for (x in 0 until bmp.width step 3) if (bmp.getPixel(x, y) == target) { found = true }
        assertTrue("capsule fill #5E7DC0 appears on the card", found)
    }

    @Test fun jackpotHasGoldBorderAndDarkBackground() {
        val bmp = ShareCardRenderer.render(context, spec.copy(isJackpot = true))
        val gold = 0xFFF2C14E.toInt()
        assertEquals(gold, bmp.getPixel(4, 700))
        assertEquals(gold, bmp.getPixel(540, 4))
        // Inside the 6-unit (18 px) border the page is the dark gradient, not the light one.
        val inside = bmp.getPixel(60, 700)
        assertTrue("dark background", (inside shr 16 and 0xFF) < 0x40)
        val light = ShareCardRenderer.render(context, spec).getPixel(60, 700)
        assertNotEquals(inside, light)
    }


    @Test fun lightCardHasLightBackgroundWhitePanelAndLightWheelA() {
        val bmp = ShareCardRenderer.render(context, spec)
        // Light Clean Pro background
        val bg = bmp.getPixel(60, 700)
        assertTrue("light bg R > 0xD0", (bg shr 16 and 0xFF) > 0xD0)
        assertTrue("light bg G > 0xD0", (bg shr 8 and 0xFF) > 0xD0)
        // White result panel interior (overlapping lower wheel rim)
        val panel = bmp.getPixel(150, 760)
        assertEquals(0xFFFFFFFF.toInt(), panel)
        // Light Wheel A teal pointer (#24646B) at 12 o'clock of wheel (y = 228..252)
        val lightPointer = 0xFF24646B.toInt()
        var foundPointer = false
        for (y in 228..255) if (bmp.getPixel(540, y) == lightPointer) foundPointer = true
        assertTrue("light Wheel A pointer #24646B present", foundPointer)
        // Brass center knob (#B8913A) near wheel center (540, 492)
        assertEquals(0xFFB8913A.toInt(), bmp.getPixel(540, 492))
    }

    @Test fun darkCardHasDarkCleanProBackgroundDarkPanelAndDarkWheelA() {
        val bmp = ShareCardRenderer.render(context, spec.copy(isDark = true))
        assertEquals(1080, bmp.width)
        assertEquals(1350, bmp.height)
        val gold = 0xFFF2C14E.toInt()
        // No gold border on standard dark card
        assertNotEquals(gold, bmp.getPixel(4, 700))
        assertNotEquals(gold, bmp.getPixel(540, 4))
        // Dark Clean Pro background (#0E1214..#101A1C)
        val bg = bmp.getPixel(60, 700)
        assertTrue("dark bg R < 0x30", (bg shr 16 and 0xFF) < 0x30)
        assertTrue("dark bg G < 0x30", (bg shr 8 and 0xFF) < 0x30)
        // Dark result panel (#182022)
        assertEquals(0xFF182022.toInt(), bmp.getPixel(150, 760))
        // Dark Wheel A bright teal pointer (#5BC2CC) at 12 o'clock of wheel
        val darkPointer = 0xFF5BC2CC.toInt()
        var foundPointer = false
        for (y in 228..255) if (bmp.getPixel(540, y) == darkPointer) foundPointer = true
        assertTrue("dark Wheel A pointer #5BC2CC present", foundPointer)
        // Dark Wheel A brass center knob (#C9A24A) at wheel center (540, 492)
        assertEquals(0xFFC9A24A.toInt(), bmp.getPixel(540, 492))
    }

    @Test fun jackpotKeepsDarkGoldLookAndInfamousCopyRegardlessOfDarkFlag() {
        assertEquals("💀 INFAMOUS JACKPOT 💀", ShareCardRenderer.JACKPOT_EYEBROW)
        assertEquals("TONIGHT'S SPIN", ShareCardRenderer.STANDARD_EYEBROW)
        val fromLight = ShareCardRenderer.render(context, spec.copy(isJackpot = true, isDark = false))
        val fromDark = ShareCardRenderer.render(context, spec.copy(isJackpot = true, isDark = true))
        // Jackpot panel is #1C2427 and identical regardless of isDark
        assertEquals(0xFF1C2427.toInt(), fromLight.getPixel(150, 760))
        assertEquals(0xFF1C2427.toInt(), fromDark.getPixel(150, 760))
        for (y in 0 until 1350 step 45) for (x in 0 until 1080 step 45) {
            assertEquals("jackpot pixel ($x,$y) independent of isDark", fromLight.getPixel(x, y), fromDark.getPixel(x, y))
        }
    }

    @Test fun buildChooserFollowsDarkFlag() {
        val reveal = RouletteViewModel.Reveal(
            id = "r", movie = movie("g1"), spinCount = 1,
            category = RouletteCategory(id = "c", name = "Dark", fullName = "Dark", colorHex = "#2A9D8F", movieIds = listOf("m")),
        )
        fun cardBg(dark: Boolean): Int {
            val chooser = SpinShare.buildChooser(context, reveal, isDark = dark)
            @Suppress("DEPRECATION")
            val inner = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            @Suppress("DEPRECATION")
            val uri = inner.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
            return context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }.getPixel(60, 700)
        }
        val lightBg = cardBg(false)
        val darkBg = cardBg(true)
        assertTrue("light chooser bg", (lightBg shr 16 and 0xFF) > 0xD0)
        assertTrue("dark chooser bg", (darkBg shr 16 and 0xFF) < 0x30)
    }

    @Test fun exportPreviewCardsWhenRequested() {
        val outDir = System.getenv("MRT_SHARECARD_OUT") ?: return
        val dir = java.io.File(outDir).apply { mkdirs() }
        val sample = ShareCardSpec(
            title = "The Outsiders",
            year = 1983,
            categoryName = "Prestige",
            categoryHex = "#6D597A",
            episodeText = "Discussed on The Outsiders (S4E34)",
        )
        fun save(name: String, s: ShareCardSpec) {
            val bmp = ShareCardRenderer.render(context, s)
            java.io.File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        save("share-card-light.png", sample)
        save("share-card-dark.png", sample.copy(isDark = true))
        save("share-card-jackpot.png", sample.copy(isJackpot = true))
    }

    @Test fun longTitleAndEpisodeLineStillRender() {
        val long = spec.copy(
            title = "Everything Everywhere All at Once and Also the Longest Movie Title Ever Put on a Wheel of Fate",
            episodeText = "Discussed on A Very Long Episode Title That Goes On (S4E34) + 3 more",
            categoryName = "A Very Long Category Name",
        )
        val bmp = ShareCardRenderer.render(context, long)
        assertEquals(1080, bmp.width)
        assertEquals(1350, bmp.height)
    }

    @Test fun unknownCategoryHexAndEmptyEpisodeDoNotCrash() {
        val bmp = ShareCardRenderer.render(context, spec.copy(categoryHex = "nope", episodeText = ""))
        assertEquals(1080, bmp.width)
    }

    @Test fun specComesFromTheReveal() {
        val m = movie("g1", episodeTitle = "Old")
        val reveal = RouletteViewModel.Reveal(
            id = "r", movie = m, spinCount = 1, isJackpot = true,
            category = RouletteCategory(id = "c", name = "Dark", fullName = "Dark", colorHex = "#2A9D8F", movieIds = listOf("m")),
        )
        val eps = mapOf("g1" to PodcastEpisode(guid = "g1", title = "The Thing", season = 1, episode = 1))
        val s = ShareCardSpec.of(reveal, eps)
        assertEquals("The  Thing", s.title)
        assertEquals(1982, s.year)
        assertEquals(reveal.category.displayName, s.categoryName)
        assertEquals(reveal.category.displayHex, s.categoryHex)
        assertEquals("Discussed on The Thing (S1E1)", s.episodeText)
        assertTrue(s.isJackpot)
    }

    // ---- file + intent ----

    @Test fun writeCardMakesAPngFileProviderUri() {
        val uri = SpinShare.writeCard(context, spec)!!
        assertEquals("content", uri.scheme)
        assertEquals(context.packageName + ".share", uri.authority)
        val bmp = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
        assertNotNull(bmp)
        assertEquals(1080, bmp.width)
        assertEquals(1350, bmp.height)
    }

    @Test fun onlyTheLatestCardIsKept() {
        SpinShare.writeCard(context, spec.copy(title = "First"))
        SpinShare.writeCard(context, spec.copy(title = "Second"))
        val files = java.io.File(context.cacheDir, "share").listFiles()!!
        assertEquals(1, files.size)
        assertTrue(files[0].name.contains("Second"))
    }

    @Test fun imageIntentIsPngWithUriGrantAndText() {
        val uri = Uri.parse("content://com.movieroulettetuesday.app.share/share/card.png")
        val m = movie("g1")
        val send = SpinShare.imageIntent(m, uri)
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        @Suppress("DEPRECATION")
        assertEquals(uri, send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals(m.title, send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(SpinShare.message(m), send.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(1, send.clipData!!.itemCount)
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
    }

    @Test fun chooserCarriesTheGrantAndClipForThePreview() {
        val uri = Uri.parse("content://com.movieroulettetuesday.app.share/share/card.png")
        val chooser = SpinShare.chooser(SpinShare.imageIntent(movie(), uri))
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, (chooser.clipData as ClipData).getItemAt(0).uri)
        @Suppress("DEPRECATION")
        val inner = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("image/png", inner.type)
    }

    @Test fun buildChooserSharesTheRenderedCard() {
        val reveal = RouletteViewModel.Reveal(
            id = "r", movie = movie("g1"), spinCount = 1,
            category = RouletteCategory(id = "c", name = "Dark", fullName = "Dark", colorHex = "#2A9D8F", movieIds = listOf("m")),
        )
        val chooser = SpinShare.buildChooser(context, reveal)
        @Suppress("DEPRECATION")
        val inner = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("image/png", inner.type)
        @Suppress("DEPRECATION")
        val uri = inner.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertNotNull(context.contentResolver.openInputStream(uri))
    }

    @Test fun fileProviderOnlyServesTheShareFolder() {
        val other = java.io.File(context.cacheDir, "secret.txt").apply { writeText("x") }
        val ok = runCatching { androidx.core.content.FileProvider.getUriForFile(context, SpinShare.authority(context), other) }
        assertTrue("files outside cache/share/ must not be shareable", ok.isFailure)
        other.delete()
    }

    @Test fun textFallbackIsPlainText() {
        val send = SpinShare.textIntent(movie("g1"))
        assertEquals("text/plain", send.type)
        assertNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertFalse(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    // ---- share text (iOS ShareTextTests) ----

    @Test fun shareNamesNewestEpisodeAndLinksIt() {
        val m = movie("e1", "e2", episodeTitle = "Old title")
        val e1 = PodcastEpisode(guid = "e1", title = "Old", pubDate = 1, link = "https://example.com/e1")
        val e2 = PodcastEpisode(guid = "e2", title = "The  Thing  (1982)", pubDate = 2, link = "https://example.com/e2?utm_source=x&t=5")
        assertEquals(
            "Tonight’s Movie Roulette Tuesday spin: The Thing (1982). We covered it in “The Thing (1982)”. Listen: https://example.com/e2?t=5",
            ShareText.spin(m, mapOf("e1" to e1, "e2" to e2)),
        )
    }

    @Test fun fallsBackToCatalogEpisodeTitleWithoutLink() {
        val alien = Movie(id = "m", title = "Alien", year = 1979, genre = "Horror", episodeIds = listOf("x"), episodeTitle = "Alien  ")
        assertEquals("Tonight’s Movie Roulette Tuesday spin: Alien (1979). We covered it in “Alien”.", ShareText.spin(alien))
        val bare = Movie(id = "n", title = "Laura", year = 1944, genre = "Noir")
        assertEquals("Tonight’s Movie Roulette Tuesday spin: Laura (1944).", ShareText.spin(bare))
    }

    @Test fun textNitsCollapseSpaces() {
        assertEquals("A B C", TextNits.clean("  A  B\u00A0\u00A0C "))
    }

    @Test fun trackingParamsAreStripped() {
        assertEquals("https://e.com/a?t=5#x", ShareText.stripTracking("https://e.com/a?utm_medium=m&t=5&fbclid=z#x"))
        assertEquals("https://e.com/a", ShareText.stripTracking("https://e.com/a?utm_source=x&gclid=1&ref=2"))
        assertEquals("https://e.com/a", ShareText.stripTracking("https://e.com/a"))
    }
}
