package com.movieroulettetuesday.app.stats

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import androidx.core.content.FileProvider
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.roulette.SpinShare
import java.io.File

/** Shareable 1080 × 1350 MRT stats graphic. */
object StatsShareCard {
    const val WIDTH = 1080
    const val HEIGHT = 1350

    data class Content(
        val topCategory: String,
        val favoriteDecade: String,
        val watched: String,
        val average: String,
        val progress: Float,
        val totalSpins: Int,
    )

    fun content(stats: StatsAnalytics) = Content(
        topCategory = stats.topCategory ?: "—",
        favoriteDecade = stats.favoriteDecade ?: "—",
        watched = stats.watchedLabel,
        average = stats.averageLabel,
        progress = stats.progress,
        totalSpins = stats.totalSpins,
    )

    fun render(context: Context, stats: StatsAnalytics, dark: Boolean = true): Bitmap {
        val data = content(stats)
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val bg = if (dark) 0xFF0F1618.toInt() else 0xFFF1F6F6.toInt()
        val panel = if (dark) 0xFF1D2B2E.toInt() else Color.WHITE
        val ink = if (dark) Color.WHITE else 0xFF1D2B2E.toInt()
        val muted = if (dark) 0xFFC4D3D5.toInt() else 0xFF45585B.toInt()
        val accent = if (dark) 0xFF5BC2CC.toInt() else 0xFF24646B.toInt()
        val gold = if (dark) 0xFFF2C14E.toInt() else 0xFF8A6A24.toInt()
        c.drawColor(bg)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        fun text(value: String, x: Float, baseline: Float, size: Float, color: Int, bold: Boolean = false, maxWidth: Float = 936f) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            }
            while (paint.measureText(value) > maxWidth && paint.textSize > size * 0.6f) paint.textSize -= 2f
            val shown = TextUtils.ellipsize(value, paint, maxWidth, TextUtils.TruncateAt.END).toString()
            c.drawText(shown, x, baseline, paint)
        }

        val mark = runCatching {
            (context.resources.getDrawableForDensity(R.mipmap.ic_launcher_foreground, DisplayMetrics.DENSITY_XXXHIGH, context.theme)
                as? android.graphics.drawable.BitmapDrawable)?.bitmap
        }.getOrNull()
        val markRect = RectF(72f, 72f, 184f, 184f)
        fill.color = context.getColor(R.color.ic_launcher_background)
        c.drawRoundRect(markRect, 24f, 24f, fill)
        if (mark != null) {
            val inset = mark.width / 6
            c.save()
            val clip = android.graphics.Path().apply { addRoundRect(markRect, 24f, 24f, android.graphics.Path.Direction.CW) }
            c.clipPath(clip)
            c.drawBitmap(mark, Rect(inset, inset, mark.width - inset, mark.height - inset), markRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            c.restore()
        }
        text("Movie Roulette Tuesday", 208f, 122f, 46f, ink, true, 800f)
        text("MRT · The Podcast", 208f, 170f, 30f, accent, false, 800f)

        text("My Movie Stats", 72f, 300f, 76f, ink, true)
        val spins = if (data.totalSpins == 1) "1 spin on the wheel" else "${data.totalSpins} spins on the wheel"
        text(spins, 72f, 356f, 34f, muted)

        fun card(top: Float, height: Float) {
            fill.color = panel
            fill.style = Paint.Style.FILL
            c.drawRoundRect(RectF(72f, top, 1008f, top + height), 40f, 40f, fill)
        }

        card(404f, 300f)
        text("SHOW MOVIES WATCHED", 116f, 490f, 30f, muted, true, 540f)
        text(data.watched, 116f, 610f, 100f, ink, true, 540f)
        val ring = RectF(736f, 454f, 936f, 654f)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 24f
            strokeCap = Paint.Cap.ROUND
            color = if (dark) 0xFF3A4C4F.toInt() else 0xFFD6ECEE.toInt()
        }
        c.drawOval(ring, stroke)
        if (data.progress > 0f) {
            stroke.color = accent
            c.drawArc(ring, -90f, 360f * data.progress, false, stroke)
        }

        fun row(top: Float, label: String, value: String, color: Int = ink) {
            card(top, 160f)
            text(label, 116f, top + 54f, 28f, muted, true, 848f)
            text(value, 116f, top + 122f, 56f, color, true, 848f)
        }
        row(728f, "TOP CATEGORY", data.topCategory)
        row(912f, "FAVORITE DECADE", data.favoriteDecade)
        row(1096f, "YOUR AVERAGE RATING", data.average, gold)

        text("Spin the wheel. Pick a movie.", 72f, 1312f, 30f, accent, true)
        return bitmap
    }

    fun message(stats: StatsAnalytics): String {
        val d = content(stats)
        return "My Movie Roulette Tuesday stats: ${d.watched} show movies watched. " +
            "Top category: ${d.topCategory}. Favorite decade: ${d.favoriteDecade}. Average rating: ${d.average}."
    }

    /** Renders off the main thread and builds the Android share sheet intent. */
    fun buildChooser(context: Context, stats: StatsAnalytics, dark: Boolean = true): Intent {
        val uri = runCatching {
            val dir = File(context.cacheDir, SpinShare.CARD_DIR).apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "mrt-stats.png")
            val bitmap = render(context, stats, dark)
            try {
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            FileProvider.getUriForFile(context, SpinShare.authority(context), file)
        }.getOrNull()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = if (uri != null) SpinShare.MIME_PNG else "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "My Movie Roulette Tuesday stats")
            putExtra(Intent.EXTRA_TEXT, message(stats))
            if (uri != null) {
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("My Movie Roulette Tuesday stats", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return SpinShare.chooser(send, "Share your stats")
    }
}
