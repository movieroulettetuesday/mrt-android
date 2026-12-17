package com.movieroulettetuesday.app.roulette

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.catalog.CatalogJson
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

    private fun bundledCategories(): List<RouletteCategory> =
        CatalogJson.decode(java.io.File("src/main/assets/movies.json").readBytes()).categories

    private val spec = ShareCardSpec(
        title = "The Outsiders", year = 1983, categoryName = "Listener Picks", categoryHex = "#5E7DC0",
        episodeText = "Discussed on The Outsiders (S4E34)",
        categories = bundledCategories(),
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
        // Brass center knob (#B8913A) at the wheel's center (it moves when the wheel shrinks).
        val hub = ShareCardRenderer.lastLayout!!
        assertTrue(hub.wheelDrawn)
        assertEquals(0xFFB8913A.toInt(), bmp.getPixel(540, hub.wheelCenterY.toInt()))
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
        // Dark Wheel A brass center knob (#C9A24A) at the wheel's center.
        val hub = ShareCardRenderer.lastLayout!!
        assertTrue(hub.wheelDrawn)
        assertEquals(0xFFC9A24A.toInt(), bmp.getPixel(540, hub.wheelCenterY.toInt()))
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
        val cats = bundledCategories()
        val prestige = cats.first { it.id == "cat-prestige" }
        val sample = ShareCardSpec(
            title = "The Outsiders",
            year = 1983,
            // The iOS reference renders use a Prestige category without a fullName, so "PRESTIGE".
            categoryName = prestige.name,
            categoryHex = prestige.displayHex,
            episodeText = "Discussed on The Outsiders (S4E34)",
            categories = cats,
        )
        fun save(name: String, s: ShareCardSpec) {
            val bmp = ShareCardRenderer.render(context, s)
            java.io.File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        save("share-card-light.png", sample)
        save("share-card-dark.png", sample.copy(isDark = true))
        save("share-card-jackpot.png", sample.copy(isJackpot = true))
        save(
            "share-card-long-title-dark.png",
            sample.copy(title = "Dr. Strangelove or: How I Learned to Stop Worrying and Love the Bomb", year = 1964, isDark = true),
        )
        save("share-card-no-wheel-light.png", sample.copy(categories = emptyList()))
    }


    // ---- final spec (mrt-shared specs/share-card-wheel-a.md) ----

    private val longTitle = "Dr. Strangelove or: How I Learned to Stop Worrying and Love the Bomb"

    @Test fun longTitleShrinksTheWheelAndDoesNotClip() {
        for (dark in listOf(false, true)) {
            ShareCardRenderer.render(context, spec.copy(isDark = dark))
            val normal = ShareCardRenderer.lastLayout!!
            val bmp = ShareCardRenderer.render(context, spec.copy(isDark = dark, title = longTitle, year = 1964))
            val long = ShareCardRenderer.lastLayout!!
            assertEquals(1080, bmp.width)
            assertEquals(1350, bmp.height)
            assertTrue("wheel drawn for long title (dark=$dark)", long.wheelDrawn)
            assertTrue(
                "wheel shrinks for the long title (dark=$dark): ${long.wheelSize} < ${normal.wheelSize}",
                long.wheelSize < normal.wheelSize - 30f,
            )
            assertTrue("long title uses more than one line", long.titleLines in 2..3)
            assertFalse("long title is not ellipsized (dark=$dark)", long.titleEllipsized)
            assertTrue("title stays at or above half of 34", long.titleSize >= 17f)
            assertTrue("panel ends above the episode pill", long.panelBottom <= long.pillTop)
            // The panel still overlaps the wheel's lower rim.
            assertEquals(42f, long.wheelTop + long.wheelSize - long.panelTop, 1.5f)
            // Title ink is inside the panel, not cut off at its edges.
            val inkRows = (long.panelTop.toInt() until long.panelBottom.toInt()).count { y ->
                (100 until 980).any { x ->
                    val px = bmp.getPixel(x, y)
                    (px shr 16 and 0xFF) > 0xC0 && (px shr 8 and 0xFF) > 0xC0 && (px and 0xFF) > 0xC0
                }
            }
            assertTrue("title glyphs visible inside the panel", inkRows > 40)
        }
    }

    @Test fun emptyCategoriesOmitsTheWheel() {
        val withWheel = ShareCardRenderer.render(context, spec)
        assertTrue(ShareCardRenderer.lastLayout!!.wheelDrawn)
        val pointer = 0xFF24646B.toInt()
        fun hasPointer(bmp: Bitmap): Boolean {
            for (y in 220..760) for (x in 520..560) if (bmp.getPixel(x, y) == pointer) return true
            return false
        }
        assertTrue("pointer drawn with categories", hasPointer(withWheel))
        val noWheel = ShareCardRenderer.render(context, spec.copy(categories = emptyList()))
        val info = ShareCardRenderer.lastLayout!!
        assertFalse(info.wheelDrawn)
        // Walnut rim pixels (dark brown) appear only when the wheel is drawn.
        fun walnutPixels(bmp: Bitmap): Int {
            var n = 0
            for (y in 220..700 step 2) for (x in 250..830 step 2) {
                val px = bmp.getPixel(x, y)
                val r = px shr 16 and 0xFF; val g = px shr 8 and 0xFF; val b = px and 0xFF
                if (r in 0x38..0x80 && g in 0x22..0x55 && b in 0x12..0x38 && r > g && g > b) n++
            }
            return n
        }
        assertTrue("walnut rim present with categories", walnutPixels(withWheel) > 200)
        assertEquals("no walnut rim without categories", 0, walnutPixels(noWheel))
        assertEquals(1080, noWheel.width)
        assertEquals(1350, noWheel.height)
        // Panel starts 12 pt (36 px) below the header (bottom at 68 pt = 204 px).
        assertEquals(240f, info.panelTop, 1.5f)
        // The middle of the card above the panel is plain background.
        // Between the header (ends at 204 px) and the panel there is plain background, no wheel.
        val bg = noWheel.getPixel(30, 222)
        assertEquals(bg, noWheel.getPixel(540, 222))
        assertNotEquals("with categories the wheel is there", withWheel.getPixel(30, 300), withWheel.getPixel(540, 300))
    }

    @Test fun ballSitsInTheHorrorPocketUnderThePointer() {
        val cats = bundledCategories()
        assertEquals("cat-horror", cats.first().id)
        for ((s, dark) in listOf(spec to false, spec.copy(isDark = true) to true, spec.copy(isJackpot = true) to true)) {
            val bmp = ShareCardRenderer.render(context, s)
            val info = ShareCardRenderer.lastLayout!!
            // Ball is on the vertical centre line, above the wheel centre, in the pocket under the pointer.
            assertEquals(540f, info.ballX, 0.5f)
            assertTrue(info.ballY < info.wheelCenterY)
            val ball = bmp.getPixel(info.ballX.toInt(), info.ballY.toInt())
            val r = ball shr 16 and 0xFF; val g = ball shr 8 and 0xFF; val b = ball and 0xFF
            assertTrue("ball is the light ball colour at (${info.ballX}, ${info.ballY}): #${Integer.toHexString(ball)}", r > 0xE0 && g > 0xE0 && b > 0xD8)
            // Pointer just under the wheel top, same teal as the theme.
            val pointer = if (dark) 0xFF5BC2CC.toInt() else 0xFF24646B.toInt()
            var found = false
            for (y in info.wheelTop.toInt()..(info.wheelTop + info.wheelSize * 0.08f).toInt()) if (bmp.getPixel(540, y) == pointer) found = true
            assertTrue("pointer at 12 o'clock above the ball", found)
            assertTrue(info.wheelTop < info.ballY)
            // The pocket around the ball (just below it) is Horror's display colour, not another slice.
            val horror = com.movieroulettetuesday.app.catalog.CategoryPalette.hex("cat-horror")
            val want = android.graphics.Color.parseColor(horror)
            val below = bmp.getPixel(540, (info.ballY + info.ballRadius * 2.2f).toInt())
            fun close(a: Int, b: Int) = kotlin.math.abs(a - b) <= 6
            assertTrue(
                "pocket under the ball is Horror ($horror), got #${Integer.toHexString(below)}",
                close(below shr 16 and 0xFF, want shr 16 and 0xFF) && close(below shr 8 and 0xFF, want shr 8 and 0xFF) && close(below and 0xFF, want and 0xFF),
            )
        }
        // Horror elsewhere in the list still rests under the pointer: rotate so its pocket is at the top.
        val rotated = cats.drop(3) + cats.take(3)
        ShareCardRenderer.render(context, spec.copy(categories = rotated))
        val info = ShareCardRenderer.lastLayout!!
        val below = ShareCardRenderer.render(context, spec.copy(categories = rotated)).getPixel(540, (info.ballY + info.ballRadius * 2.2f).toInt())
        val want = android.graphics.Color.parseColor(com.movieroulettetuesday.app.catalog.CategoryPalette.hex("cat-horror"))
        fun close(a: Int, b: Int) = kotlin.math.abs(a - b) <= 6
        assertTrue(close(below shr 16 and 0xFF, want shr 16 and 0xFF) && close(below shr 8 and 0xFF, want shr 8 and 0xFF) && close(below and 0xFF, want and 0xFF))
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
