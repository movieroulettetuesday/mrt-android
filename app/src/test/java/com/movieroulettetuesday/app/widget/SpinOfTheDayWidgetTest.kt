package com.movieroulettetuesday.app.widget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.AndroidResourceImageProvider
import androidx.glance.EmittableImage
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.GlanceNodeMatcher
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtActivity
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.actions.DeepLink
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Glance widget parity tests for 1.3 Wheel A static art (iOS `SpinOfTheDayWidget.swift` PR #93):
 * small (label-free wheel + SPIN OF THE DAY), medium & large (labeled wheel), compact / lock screen
 * (label-free wheel + two-line title), empty state, light/dark drawables, and `mrt://movie/<id>` tap.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SpinOfTheDayWidgetTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sample = WidgetEntry.sample
    private val empty = WidgetEntry(pick = null, latestEpisode = null, lastSpin = null)

    private fun hasDrawable(resId: Int) = GlanceNodeMatcher<androidx.glance.testing.unit.MappedNode>(
        "hasDrawable($resId)",
    ) { node ->
        val img = node.value.emittable as? EmittableImage
        val provider = img?.provider as? AndroidResourceImageProvider
        provider?.resId == resId
    }

    @Test fun smallWithPickShowsLabelFreeWheelAndHeadingOnly() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(150.dp, 150.dp))
        provideComposable { WidgetContent(sample) }
        onNode(hasDrawable(R.drawable.wheel_static_a_nolabels)).assertExists()
        onNode(hasDrawable(R.drawable.wheel_static_a)).assertDoesNotExist()
        onNode(hasText("SPIN OF THE DAY")).assertExists()
        onNode(hasText("Tap to spin.")).assertDoesNotExist()
        onNode(hasText("The Outsiders")).assertDoesNotExist()
        onNode(hasText("New episode · S4E34")).assertDoesNotExist()
        onNode(hasContentDescription("Spin of the Day: The Outsiders, 1983")).assertExists()
    }

    @Test fun smallWithoutPickShowsTapToSpinAndEmptyAccessibilityLabel() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(150.dp, 150.dp))
        provideComposable { WidgetContent(empty) }
        onNode(hasDrawable(R.drawable.wheel_static_a_nolabels)).assertExists()
        onNode(hasText("SPIN OF THE DAY")).assertExists()
        onNode(hasText("Tap to spin.")).assertExists()
        onNode(hasContentDescription("Spin of the Day. Tap to spin.")).assertExists()
    }

    @Test fun mediumShowsLabeledWheelPickAndLatestEpisode() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 150.dp))
        provideComposable { WidgetContent(sample) }
        onNode(hasDrawable(R.drawable.wheel_static_a)).assertExists()
        onNode(hasDrawable(R.drawable.wheel_static_a_nolabels)).assertDoesNotExist()
        onNode(hasText("SPIN OF THE DAY")).assertExists()
        onNode(hasText("Prestige")).assertExists()
        onNode(hasText("1983")).assertExists()
        onNode(hasText("LATEST EPISODE")).assertExists()
        onNode(hasText("S4E34")).assertExists()
    }

    @Test fun largeShowsLabeledWheelPickEpisodeAndLastSpin() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 300.dp))
        provideComposable { WidgetContent(sample) }
        onNode(hasDrawable(R.drawable.wheel_static_a)).assertExists()
        onNode(hasDrawable(R.drawable.wheel_static_a_nolabels)).assertDoesNotExist()
        onNode(hasText("SPIN OF THE DAY")).assertExists()
        onNode(hasText("Prestige")).assertExists()
        onNode(hasText("LATEST EPISODE")).assertExists()
        onNode(hasText("S4E34")).assertExists()
        onNode(hasText("YOUR LAST SPIN")).assertExists()
        onNode(hasText("Hereditary")).assertExists()
        onNode(hasText("Horror")).assertExists()
    }

    @Test fun compactLockScreenShowsLabelFreeWheelTitleAndEpisodeLine() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(220.dp, 68.dp))
        provideComposable { WidgetContent(sample) }
        onNode(hasDrawable(R.drawable.wheel_static_a_nolabels)).assertExists()
        onNode(hasDrawable(R.drawable.wheel_static_a)).assertDoesNotExist()
        onNode(hasText("Spin of the Day")).assertExists()
        onNode(hasText("The Outsiders")).assertExists()
        onNode(hasText("New episode · S4E34")).assertExists()
    }

    @Test fun compactWithoutPickFallsBackToMovieRouletteTitle() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(220.dp, 68.dp))
        provideComposable { WidgetContent(empty) }
        onNode(hasDrawable(R.drawable.wheel_static_a_nolabels)).assertExists()
        onNode(hasText("Spin of the Day")).assertExists()
        onNode(hasText("Movie Roulette")).assertExists()
    }

    @Test fun tapIntentOpensTodaysPickDeepLinkAndIsNullWhenEmpty() {
        val intent = SpinOfTheDayWidget.openIntent(context, sample)
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent!!.action)
        assertEquals("mrt://movie/the-outsiders-1983", intent.data.toString())
        assertEquals(ComponentName(context, MrtActivity::class.java), intent.component)
        assertEquals(DeepLink.OpenMovie("the-outsiders-1983"), DeepLink.parse(intent))

        assertNull(SpinOfTheDayWidget.openIntent(context, empty))
    }

    @Test fun lightAndDarkWheelDrawablesDecodeAt512AndDifferByNightMode() {
        val dayCtx = themedContext(night = false)
        val nightCtx = themedContext(night = true)
        for (resId in listOf(R.drawable.wheel_static_a, R.drawable.wheel_static_a_nolabels)) {
            val dayBmp = BitmapFactory.decodeResource(dayCtx.resources, resId)
            val nightBmp = BitmapFactory.decodeResource(nightCtx.resources, resId)
            assertNotNull(dayBmp)
            assertNotNull(nightBmp)
            assertEquals(512, dayBmp.width)
            assertEquals(512, dayBmp.height)
            assertEquals(512, nightBmp.width)
            assertEquals(512, nightBmp.height)
            // Sample around the rim to verify day and night art are distinct variants.
            val dayPx = dayBmp.getPixel(256, 30)
            val nightPx = nightBmp.getPixel(256, 30)
            assertNotEquals("day and night variants should differ for $resId", dayPx, nightPx)
        }
    }

    @Test fun renderWidgetPreviewsWhenRequested() = runTest {
        val outPath = System.getProperty("mrt.screenshots").orEmpty()
        if (outPath.isBlank()) return@runTest
        val outDir = File(outPath).apply { mkdirs() }
        val cases = listOf(
            Triple("widget-compact", DpSize(240.dp, 72.dp), sample),
            Triple("widget-small", DpSize(160.dp, 160.dp), sample),
            Triple("widget-small-empty", DpSize(160.dp, 160.dp), empty),
            Triple("widget-medium", DpSize(320.dp, 160.dp), sample),
            Triple("widget-large", DpSize(320.dp, 320.dp), sample),
        )
        for (night in listOf(false, true)) {
            val mode = if (night) "dark" else "light"
            val ctx = themedContext(night)
            val density = ctx.resources.displayMetrics.density
            for ((name, size, entry) in cases) {
                val widget = PreviewGlanceWidget(entry)
                val rv = widget.compose(ctx, size = size)
                val parent = FrameLayout(ctx)
                val view = rv.apply(ctx, parent)
                val wPx = (size.width.value * density).toInt()
                val hPx = (size.height.value * density).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, wPx, hPx)
                val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(if (night) 0xFF000000.toInt() else 0xFFE5E7EB.toInt())
                view.draw(canvas)
                File(outDir, "${name}-${mode}.png").outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                assertTrue(bmp.width == wPx && bmp.height == hPx)
            }
        }
    }

    private fun themedContext(night: Boolean): Context {
        val cfg = Configuration(context.resources.configuration)
        cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        return context.createConfigurationContext(cfg)
    }

    private class PreviewGlanceWidget(private val entry: WidgetEntry) : androidx.glance.appwidget.GlanceAppWidget() {
        override val sizeMode = androidx.glance.appwidget.SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: androidx.glance.GlanceId) {
            provideContent { WidgetContent(entry) }
        }
    }
}
