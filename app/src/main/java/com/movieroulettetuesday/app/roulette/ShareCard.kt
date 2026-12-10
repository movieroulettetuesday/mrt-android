package com.movieroulettetuesday.app.roulette

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.DisplayMetrics
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.shared.SharedPalette
import com.movieroulettetuesday.app.ui.theme.BrandColors
import androidx.compose.ui.graphics.toArgb

/** What the card shows (iOS `ShareCardView` inputs). */
data class ShareCardSpec(
    val title: String,
    val year: Int,
    val categoryName: String,
    val categoryHex: String,
    val episodeText: String,
    val isJackpot: Boolean = false,
) {
    companion object {
        /** Same fields iOS `ShareCardRenderer.image(for:episodeText:)` reads from a reveal. */
        fun of(
            reveal: RouletteViewModel.Reveal,
            episodesByGUID: Map<String, PodcastEpisode> = emptyMap(),
        ) = ShareCardSpec(
            title = reveal.movie.title,
            year = reveal.movie.year,
            categoryName = reveal.category.displayName,
            categoryHex = reveal.category.displayHex,
            episodeText = EpisodeLabel.discussedText(reveal.movie, episodesByGUID),
            isJackpot = reveal.isJackpot,
        )
    }
}

/**
 * Branded result card as a bitmap (iOS `Roulette/ShareCard.swift`). Fixed 4:5 layout: 360 x 450 design
 * units drawn at scale 3, so 1080 x 1350 px, the same image in light and dark mode. Drawn with
 * `Canvas` and `StaticLayout` (no window needed), only from assets already in the app.
 */
object ShareCardRenderer {
    const val WIDTH_PX = 1080
    const val HEIGHT_PX = 1350
    private const val SCALE = 3f
    private const val W = 360f
    private const val H = 450f
    private const val PAD = 24f

    private fun hex(h: String): Int = (HexColor.parse(h) ?: HexColor(0.5, 0.5, 0.5)).argb
    private fun alpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a * 255).toInt() shl 24)

    private val INK = hex("#14181A")
    private val WHITE = Color.WHITE
    private val GOLD = BrandColors.JackpotGold.toArgb()
    private val HEADING = hex(SharedPalette.CleanPro.headingLight)
    private val PEACH = hex(SharedPalette.CleanPro.peach)

    private fun face(weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false)
        else if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    private fun paint(size: Float, weight: Int, color: Int, tracking: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = size
        this.typeface = face(weight)
        this.color = color
        this.letterSpacing = tracking / size
    }

    private fun layout(text: CharSequence, p: TextPaint, width: Int, maxLines: Int = Int.MAX_VALUE): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(maxLines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()

    /** SwiftUI `minimumScaleFactor`: the largest size (down to [minScale] of [size]) that fits [maxLines] lines. */
    private fun fitted(text: String, p: TextPaint, size: Float, width: Int, maxLines: Int, minScale: Float): StaticLayout {
        var s = size
        val floor = size * minScale
        while (true) {
            p.textSize = s
            p.letterSpacing = 0f
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            if (l.lineCount <= maxLines || s <= floor) return layout(text, p, width, maxLines)
            s -= 1f
        }
    }

    private fun Canvas.drawLayout(l: StaticLayout, x: Float, y: Float) {
        withTranslation(x, y) { l.draw(this) }
    }

    fun render(context: Context, spec: ShareCardSpec): Bitmap {
        val bmp = createBitmap(WIDTH_PX, HEIGHT_PX, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(SCALE, SCALE)
        val jackpot = spec.isJackpot
        val ink = if (jackpot) WHITE else INK
        val secondary = if (jackpot) alpha(WHITE, 0.75f) else alpha(INK, 0.65f)

        // Background gradient (CleanProColors, dark one for the jackpot).
        val stops = (if (jackpot) SharedPalette.CleanPro.backgroundDark else SharedPalette.CleanPro.backgroundLight).map(::hex)
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, 0f, H, stops.first(), stops.last(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W, H, bg)

        // Header: brand mark + "Movie Roulette" / "Tuesday".
        drawHeader(context, c, ink, jackpot)
        val headerBottom = PAD + 44f

        // Bottom: tagline, then the episode pill above it.
        val contentW = (W - 2 * PAD).toInt()
        val tagPaint = paint(11f, 500, secondary)
        val tag = layout("Spun in the Movie Roulette Tuesday app", tagPaint, contentW, 1)
        val tagTop = H - PAD - tag.height
        val pillPadH = 14f
        val pillPadV = 10f
        val micW = 12f
        val micGap = 6f
        val epPaint = paint(13f, 600, INK)
        val epLayout = fitted(spec.episodeText, epPaint, 13f, (contentW - 2 * pillPadH - micW - micGap).toInt(), 3, 0.7f)
        val pillH = epLayout.height + 2 * pillPadV
        val pillTop = tagTop - 10f - pillH

        // Middle card.
        val cardPadV = 22f
        val cardPadH = 16f
        val inner = (contentW - 2 * cardPadH).toInt()
        val kickerText = if (jackpot) "💀 INFAMOUS JACKPOT 💀" else "TONIGHT'S SPIN"
        val kicker = layout(kickerText, paint(13f, 700, if (jackpot) GOLD else HEADING, tracking = 2f), inner, 1)
        val year = layout(spec.year.toString(), paint(19f, 600, secondary), inner, 1)
        val catPaint = paint(12f, 700, if (spec.categoryHexColor().prefersDarkText) alpha(Color.BLACK, 0.85f) else WHITE, tracking = 1f)
        val catText = spec.categoryName.uppercase()
        val catW = catPaint.measureText(catText).coerceAtMost(inner - 24f)
        val catLayout = layout(catText, catPaint, (catW + 1).toInt(), 1)
        val capsuleH = catLayout.height + 12f
        val fixed = cardPadV * 2 + kicker.height + year.height + capsuleH + 12f * 3
        // Title: 36 down to 0.5x, 3 lines; keeps shrinking only if the card would not fit the column.
        val titlePaint = paint(36f, 700, if (jackpot) GOLD else ink)
        val room = pillTop - headerBottom - 2 * 12f - fixed
        var title = fitted(spec.title, titlePaint, 36f, inner, 3, 0.5f)
        var size = titlePaint.textSize
        while (title.height > room && size > 14f) {
            size -= 1f
            titlePaint.textSize = size
            title = StaticLayout.Builder.obtain(spec.title, 0, spec.title.length, titlePaint, inner)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3)
                .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        }
        val cardH = fixed + title.height
        val free = pillTop - headerBottom - cardH
        val cardTop = headerBottom + (free / 2f).coerceAtLeast(12f)
        val cardRect = RectF(PAD, cardTop, W - PAD, cardTop + cardH)
        drawCardBackground(c, cardRect, jackpot)

        var y = cardTop + cardPadV
        val x0 = PAD + cardPadH
        c.drawLayout(kicker, x0, y); y += kicker.height + 12f
        c.drawLayout(title, x0, y); y += title.height + 12f
        c.drawLayout(year, x0, y); y += year.height + 12f
        val capsule = RectF(W / 2f - (catW + 24f) / 2f, y, W / 2f + (catW + 24f) / 2f, y + capsuleH)
        c.drawRoundRect(capsule, capsuleH / 2f, capsuleH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = spec.categoryHexColor().argb })
        c.drawLayout(catLayout, capsule.left + 12f, y + 6f)

        // Episode pill.
        val pill = RectF(PAD, pillTop, W - PAD, pillTop + pillH)
        c.drawRoundRect(
            pill, pillH / 2f, pillH / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(pill.left, 0f, pill.right, 0f, PEACH, hex("#F9D3AE"), Shader.TileMode.CLAMP) },
        )
        var widest = 0f
        for (i in 0 until epLayout.lineCount) widest = maxOf(widest, epLayout.getLineWidth(i))
        val group = micW + micGap + widest
        val gx = W / 2f - group / 2f
        drawMic(c, gx, pill.centerY(), INK)
        // The layout is centered in its own width; shift so the lines center on the text part of the group.
        val textLeft = gx + micW + micGap
        c.drawLayout(epLayout, textLeft + widest / 2f - epLayout.width / 2f, pillTop + pillPadV)

        c.drawLayout(tag, PAD, tagTop)

        if (jackpot) {
            // strokeBorder(lineWidth 6): drawn inside the card edge.
            val border = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = GOLD }
            c.drawRect(3f, 3f, W - 3f, H - 3f, border)
        }
        return bmp
    }

    private fun ShareCardSpec.categoryHexColor(): HexColor = HexColor.parse(categoryHex) ?: HexColor(0.5, 0.5, 0.5)

    private fun drawCardBackground(c: Canvas, r: RectF, jackpot: Boolean) {
        val fill = if (jackpot) hex("#1C2427") else WHITE
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
        // Two layered shadows, as iOS (radius 2 / y 1 / 5% and radius 14 / y 8 / 8%).
        p.setShadowLayer(2f, 0f, 1f, alpha(Color.BLACK, 0.05f)); c.drawRoundRect(r, 20f, 20f, p)
        p.setShadowLayer(14f, 0f, 8f, alpha(Color.BLACK, 0.08f)); c.drawRoundRect(r, 20f, 20f, p)
        p.clearShadowLayer(); c.drawRoundRect(r, 20f, 20f, p)
    }

    private fun drawHeader(context: Context, c: Canvas, ink: Int, jackpot: Boolean) {
        val markRect = RectF(PAD, PAD, PAD + 44f, PAD + 44f)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE; setShadowLayer(6f, 0f, 3f, alpha(Color.BLACK, 0.12f)) }
        c.drawRoundRect(markRect, 10f, 10f, shadow)
        val mark = brandMark(context)
        val clip = Path().apply { addRoundRect(markRect, 10f, 10f, Path.Direction.CW) }
        c.withClip(clip) {
            drawRect(markRect, Paint().apply { color = context.getColor(R.color.ic_launcher_background) })
            if (mark != null) {
                // The adaptive-icon foreground keeps the logo in its central two thirds (safe zone).
                val inset = mark.width / 6
                drawBitmap(mark, Rect(inset, inset, mark.width - inset, mark.height - inset), markRect, Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
        val x = PAD + 44f + 10f
        val p1 = paint(17f, 700, ink)
        val p2 = paint(17f, 700, if (jackpot) PEACH else HEADING)
        val lineH = p1.fontMetrics.let { it.descent - it.ascent }
        val top = PAD + 22f - lineH // two lines, vertically centered on the 44 mark
        c.drawText("Movie Roulette", x, top - p1.fontMetrics.ascent, p1)
        c.drawText("Tuesday", x, top + lineH - p2.fontMetrics.ascent, p2)
    }

    /** The app's own launcher artwork (adaptive-icon foreground), at the largest density. */
    private fun brandMark(context: Context): Bitmap? =
        (context.resources.getDrawableForDensity(R.mipmap.ic_launcher_foreground, DisplayMetrics.DENSITY_XXXHIGH, context.theme)
            as? android.graphics.drawable.BitmapDrawable)?.bitmap

    /** A small microphone glyph (SF Symbol `mic.fill` stand-in): capsule, cradle arc, stem. */
    private fun drawMic(c: Canvas, left: Float, cy: Float, color: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = 1.1f; strokeCap = Paint.Cap.ROUND }
        c.drawRoundRect(RectF(left + 3.8f, cy - 6.5f, left + 8.2f, cy + 1.5f), 2.2f, 2.2f, fill)
        c.drawArc(RectF(left + 1.5f, cy - 4.2f, left + 10.5f, cy + 4.2f), 0f, 180f, false, line)
        c.drawLine(left + 6f, cy + 4.2f, left + 6f, cy + 6.8f, line)
        c.drawLine(left + 4f, cy + 6.8f, left + 8f, cy + 6.8f, line)
    }
}
