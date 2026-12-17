package com.movieroulettetuesday.app.roulette

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.catalog.HexColor
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.shared.SharedPalette
import com.movieroulettetuesday.app.ui.theme.BrandColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** What the card shows (iOS `ShareCardView` inputs). */
data class ShareCardSpec(
    val title: String,
    val year: Int,
    val categoryName: String,
    val categoryHex: String,
    val episodeText: String,
    val isJackpot: Boolean = false,
    /** Renders the dark Clean Pro card with dark Wheel A art; ignored when [isJackpot] is true (jackpot is always dark gold). */
    val isDark: Boolean = false,
) {
    companion object {
        /** Same fields iOS `ShareCardRenderer.image(for:episodeText:)` reads from a reveal. */
        fun of(
            reveal: RouletteViewModel.Reveal,
            episodesByGUID: Map<String, PodcastEpisode> = emptyMap(),
            isDark: Boolean = false,
        ) = ShareCardSpec(
            title = reveal.movie.title,
            year = reveal.movie.year,
            categoryName = reveal.category.displayName,
            categoryHex = reveal.category.displayHex,
            episodeText = EpisodeLabel.discussedText(reveal.movie, episodesByGUID),
            isJackpot = reveal.isJackpot,
            isDark = isDark,
        )
    }
}

/** True when Android's current UI configuration is in night (dark) mode. */
fun Context.isSystemDarkMode(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/**
 * Branded result card as a bitmap (iOS `Roulette/ShareCard.swift`, 1.3 Wheel A redesign).
 * Fixed 4:5 layout: 360 x 450 design units drawn at scale 3, so 1080 x 1350 px. Follows the app/system
 * appearance (light card in light mode, dark Clean Pro card in dark mode), while jackpot always keeps
 * its dark gold look. Full labeled Wheel A static art sits between the header and the result panel,
 * with the result panel overlapping the wheel's lower rim slightly.
 */
object ShareCardRenderer {
    const val WIDTH_PX = 1080
    const val HEIGHT_PX = 1350
    const val STANDARD_EYEBROW = "TONIGHT'S SPIN"
    const val JACKPOT_EYEBROW = "💀 INFAMOUS JACKPOT 💀"
    private const val SCALE = 3f
    private const val W = 360f
    private const val H = 450f
    private const val PAD = 24f
    private const val WHEEL_SIZE = 176f
    private const val WHEEL_TOP_GAP = 8f
    private const val WHEEL_PANEL_OVERLAP = 14f

    private fun hex(h: String): Int = (HexColor.parse(h) ?: HexColor(0.5, 0.5, 0.5)).argb
    private fun alpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a * 255).toInt() shl 24)

    private val INK = hex("#14181A")
    private val WHITE = Color.WHITE
    private val GOLD = BrandColors.JackpotGold.toArgb()
    private val HEADING_LIGHT = hex(SharedPalette.CleanPro.headingLight)
    private val HEADING_DARK = hex(SharedPalette.CleanPro.headingDark)
    private val PEACH = hex(SharedPalette.CleanPro.peach)
    private val PANEL_DARK = hex("#182022")
    private val PANEL_JACKPOT = hex("#1C2427")

    /** Standard 10 MRT categories in wheel order (starting at 12 o'clock clockwise), matching iOS Wheel A static art. */
    private data class StaticWheelSlice(val name: String, val hex: String)
    private val WHEEL_SLICES: List<StaticWheelSlice> = listOf(
        StaticWheelSlice("Horror", SharedPalette.knownCategoryColors["cat-horror"] ?: "#C25B5E"),
        StaticWheelSlice("Cult", SharedPalette.knownCategoryColors["cat-cult"] ?: "#8670AE"),
        StaticWheelSlice("Criterion", SharedPalette.knownCategoryColors["cat-criterion"] ?: "#CFAE63"),
        StaticWheelSlice("Love Hurts", SharedPalette.knownCategoryColors["cat-love"] ?: "#C66E8E"),
        StaticWheelSlice("Sci-Fi", SharedPalette.knownCategoryColors["cat-scifi"] ?: "#4D97C2"),
        StaticWheelSlice("Action", SharedPalette.knownCategoryColors["cat-action"] ?: "#D4884F"),
        StaticWheelSlice("Dark Comedy", SharedPalette.knownCategoryColors["cat-dark-comedy"] ?: "#4A988B"),
        StaticWheelSlice("Listeners", SharedPalette.knownCategoryColors["cat-listener"] ?: "#5E7DC0"),
        StaticWheelSlice("Prestige", SharedPalette.knownCategoryColors["cat-prestige"] ?: "#9086A1"),
        StaticWheelSlice("Escape", SharedPalette.knownCategoryColors["cat-escape"] ?: "#977758"),
    )
    private val WHEEL_GEOMETRY = WheelGeometry.uniform(WHEEL_SLICES.size)

    private fun face(weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false)
        else if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    private fun paint(size: Float, weight: Int, color: Int, tracking: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = size
        this.typeface = face(weight)
        this.color = color
        this.letterSpacing = if (size > 0f) tracking / size else 0f
    }

    private fun layout(text: CharSequence, p: TextPaint, width: Int, maxLines: Int = Int.MAX_VALUE): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    /** SwiftUI `minimumScaleFactor`: the largest size (down to [minScale] of [size]) that fits [maxLines] lines. */
    private fun fitted(text: String, p: TextPaint, size: Float, width: Int, maxLines: Int, minScale: Float): StaticLayout {
        var s = size
        val floor = size * minScale
        while (true) {
            p.textSize = s
            p.letterSpacing = 0f
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, width.coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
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
        val dark = jackpot || spec.isDark
        val ink = if (dark) WHITE else INK
        val secondary = if (dark) alpha(WHITE, 0.75f) else alpha(INK, 0.65f)
        val accent = if (dark) HEADING_DARK else HEADING_LIGHT

        // Background gradient (CleanProColors: dark for dark mode & jackpot, light for light mode).
        val stops = (if (dark) SharedPalette.CleanPro.backgroundDark else SharedPalette.CleanPro.backgroundLight).map(::hex)
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, 0f, H, stops.first(), stops.last(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W, H, bg)

        // Header: brand mark + "Movie Roulette" / "Tuesday".
        drawHeader(context, c, ink, accent)
        val headerBottom = PAD + 44f

        // Full labeled Wheel A static art, centered between header and result panel.
        val wheelTop = headerBottom + WHEEL_TOP_GAP
        val wheelRadius = WHEEL_SIZE / 2f
        val wheelBottom = wheelTop + WHEEL_SIZE
        drawStaticWheelA(c, W / 2f, wheelTop + wheelRadius, wheelRadius, dark)

        // Bottom: tagline, then the episode pill above it.
        val contentW = (W - 2 * PAD).toInt()
        val tagPaint = paint(11f, 500, secondary)
        val tag = layout("Spun in the Movie Roulette Tuesday app", tagPaint, contentW, 1)
        val tagBottom = H - 14f
        val tagTop = tagBottom - tag.height
        val pillPadH = 14f
        val pillPadV = 8f
        val micW = 12f
        val micGap = 6f
        val epPaint = paint(13f, 600, INK)
        val epLayout = fitted(spec.episodeText, epPaint, 13f, (contentW - 2 * pillPadH - micW - micGap).toInt(), 3, 0.7f)
        val pillH = epLayout.height + 2 * pillPadV
        val pillTop = tagTop - 10f - pillH

        // Result panel (overlaps the wheel's lower rim by 14 design units / 42 px).
        val cardPadTop = 12f
        val cardPadBottom = 14f
        val cardPadH = 16f
        val gap = 5f
        val capsuleExtraGap = 2f
        val inner = (contentW - 2 * cardPadH).toInt()
        val kickerText = if (jackpot) JACKPOT_EYEBROW else STANDARD_EYEBROW
        val kicker = layout(kickerText, paint(13f, 700, if (jackpot) GOLD else accent, tracking = 2f), inner, 1)
        val year = layout(spec.year.toString(), paint(19f, 600, secondary), inner, 1)
        val catPaint = paint(12f, 700, if (spec.categoryHexColor().prefersDarkText) alpha(Color.BLACK, 0.85f) else WHITE, tracking = 1f)
        val catText = spec.categoryName.uppercase()
        val catW = catPaint.measureText(catText).coerceAtMost(inner - 24f)
        val catLayout = layout(catText, catPaint, (catW + 1).toInt(), 1)
        val capsuleH = catLayout.height + 10f
        val fixed = cardPadTop + cardPadBottom + kicker.height + year.height + capsuleH + gap * 3 + capsuleExtraGap
        val preferredCardTop = wheelBottom - WHEEL_PANEL_OVERLAP
        val minPillGap = 6f
        // Title: 34 down to 0.5x, 3 lines; keeps shrinking only if the panel would reach the episode pill.
        val titlePaint = paint(34f, 700, if (jackpot) GOLD else ink)
        val room = (pillTop - minPillGap - preferredCardTop - fixed).coerceAtLeast(18f)
        var title = fitted(spec.title, titlePaint, 34f, inner, 3, 0.5f)
        var size = titlePaint.textSize
        while (title.height > room && size > 12f) {
            size -= 1f
            titlePaint.textSize = size
            title = StaticLayout.Builder.obtain(spec.title, 0, spec.title.length, titlePaint, inner)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setMaxLines(3)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
        }
        val cardH = fixed + title.height
        val cardTop = minOf(preferredCardTop, pillTop - minPillGap - cardH).coerceAtLeast(headerBottom + 8f)
        val cardRect = RectF(PAD, cardTop, W - PAD, cardTop + cardH)
        drawCardBackground(c, cardRect, dark, jackpot)

        var y = cardTop + cardPadTop
        val x0 = PAD + cardPadH
        c.drawLayout(kicker, x0, y); y += kicker.height + gap
        c.drawLayout(title, x0, y); y += title.height + gap
        c.drawLayout(year, x0, y); y += year.height + gap + capsuleExtraGap
        val capsule = RectF(W / 2f - (catW + 24f) / 2f, y, W / 2f + (catW + 24f) / 2f, y + capsuleH)
        c.drawRoundRect(capsule, capsuleH / 2f, capsuleH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = spec.categoryHexColor().argb })
        c.drawLayout(catLayout, capsule.left + 12f, y + 5f)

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

    private fun drawCardBackground(c: Canvas, r: RectF, dark: Boolean, jackpot: Boolean) {
        val fill = when {
            jackpot -> PANEL_JACKPOT
            dark -> PANEL_DARK
            else -> WHITE
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
        // Two layered shadows, as iOS (radius 2 / y 1 / 5% and radius 14 / y 8 / 8%).
        p.setShadowLayer(2f, 0f, 1f, alpha(Color.BLACK, 0.05f)); c.drawRoundRect(r, 20f, 20f, p)
        p.setShadowLayer(14f, 0f, 8f, alpha(Color.BLACK, 0.08f)); c.drawRoundRect(r, 20f, 20f, p)
        p.clearShadowLayer(); c.drawRoundRect(r, 20f, 20f, p)
    }

    private fun drawHeader(context: Context, c: Canvas, ink: Int, accent: Int) {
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
        val p2 = paint(17f, 700, accent)
        val lineH = p1.fontMetrics.let { it.descent - it.ascent }
        val top = PAD + 22f - lineH // two lines, vertically centered on the 44 mark
        c.drawText("Movie Roulette", x, top - p1.fontMetrics.ascent, p1)
        c.drawText("Tuesday", x, top + lineH - p2.fontMetrics.ascent, p2)
    }

    /**
     * Full labeled Wheel A static art (walnut and brass, Horror centered at 12 o'clock with the ball
     * seated in pocket 0 under the teal pointer), using the locked [WheelATheme] tokens and geometry.
     */
    private fun drawStaticWheelA(c: Canvas, cx: Float, cy: Float, r: Float, dark: Boolean) {
        val theme = WheelATheme.forDarkMode(dark)
        val metal = theme.metal.toInt()
        val metalHighlight = theme.metalHighlight.toInt()

        fun px(radius: Float, angleDeg: Double): Float = cx + radius * sin(angleDeg * PI / 180).toFloat()
        fun py(radius: Float, angleDeg: Double): Float = cy - radius * cos(angleDeg * PI / 180).toFloat()
        fun oval(radius: Float) = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        fun ringPath(r0: Float, r1: Float) = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addOval(oval(r1), Path.Direction.CW)
            if (r0 > 0f) addOval(oval(r0), Path.Direction.CW)
        }
        fun ringShader(r0: Float, r1: Float, inner: Int, outer: Int) = RadialGradient(
            cx, cy, r1, intArrayOf(inner, inner, outer), floatArrayOf(0f, r0 / r1, 1f), Shader.TileMode.CLAMP,
        )
        fun sectorPath(r0: Float, r1: Float, a0: Double, a1: Double) = Path().apply {
            moveTo(px(r1, a0), py(r1, a0))
            arcTo(oval(r1), (a0 - 90).toFloat(), (a1 - a0).toFloat(), false)
            lineTo(px(r0, a1), py(r0, a1))
            arcTo(oval(r0), (a1 - 90).toFloat(), (a0 - a1).toFloat(), false)
            close()
        }

        // 1. Bowl: drop shadow, walnut rim + wood grain, brass bead, ball track, 8 deflectors.
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((theme.shadowOpacity * 255).toInt(), 0, 0, 0)
            maskFilter = BlurMaskFilter(maxOf(1f, r * WheelATheme.SHADOW_BLUR), BlurMaskFilter.Blur.NORMAL)
        }
        c.drawCircle(cx, cy + r * WheelATheme.SHADOW_OFFSET_Y, r, shadowPaint)

        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = ringShader(r * WheelATheme.RIM_INNER_RADIUS, r, theme.rimInner.toInt(), theme.rimOuter.toInt())
        }
        c.drawPath(ringPath(r * WheelATheme.RIM_INNER_RADIUS, r), rimPaint)

        val grain = Path()
        var a = 0.0
        while (a < 360.0) {
            grain.moveTo(px(r * 0.905f, a), py(r * 0.905f, a))
            grain.lineTo(px(r * 0.995f, a), py(r * 0.995f, a))
            a += WheelATheme.GRAIN_STEP
        }
        c.drawPath(
            grain,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(0.5f, r * 0.003f)
                color = alpha(WHITE, WheelATheme.GRAIN_OPACITY)
            },
        )

        c.drawCircle(
            cx, cy, r * WheelATheme.BEAD_RADIUS,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = r * WheelATheme.BEAD_WIDTH
                color = metal
            },
        )

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = ringShader(
                r * WheelATheme.TRACK_INNER_RADIUS,
                r * WheelATheme.TRACK_OUTER_RADIUS,
                theme.trackInner.toInt(),
                theme.trackOuter.toInt(),
            )
        }
        c.drawPath(ringPath(r * WheelATheme.TRACK_INNER_RADIUS, r * WheelATheme.TRACK_OUTER_RADIUS), trackPaint)

        val metalFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = metal }
        for (angle in BallPath.DEFLECTOR_ANGLES) {
            val dx = px(r * WheelATheme.DEFLECTOR_RADIUS, angle)
            val dy = py(r * WheelATheme.DEFLECTOR_RADIUS, angle)
            val s = r * WheelATheme.DEFLECTOR_SIZE
            val rad = angle * PI / 180
            val ux = sin(rad).toFloat()
            val uy = -cos(rad).toFloat()
            val vx = -uy
            val vy = ux
            val d = Path().apply {
                moveTo(dx + ux * s, dy + uy * s)
                lineTo(dx + vx * s * 0.6f, dy + vy * s * 0.6f)
                lineTo(dx - ux * s, dy - uy * s)
                lineTo(dx - vx * s * 0.6f, dy - vy * s * 0.6f)
                close()
            }
            c.drawPath(d, metalFill)
        }

        // 2. Head: rotated so pocket 0 (Horror) sits directly under the 12 o'clock pointer.
        val wheelRotation = -WHEEL_GEOMETRY.segments[0].midAngle
        c.withRotation(wheelRotation.toFloat(), cx, cy) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (seg in WHEEL_GEOMETRY.segments) {
                val slice = WHEEL_SLICES[seg.index]
                fillPaint.color = WheelATheme.shaded(slice.hex, WheelATheme.POCKET_SHADE).toArgb()
                drawPath(sectorPath(r * WheelATheme.POCKET_INNER, r * WheelATheme.POCKET_OUTER, seg.startAngle, seg.endAngle), fillPaint)
                fillPaint.color = hex(slice.hex)
                drawPath(sectorPath(r * WheelATheme.CONE_INNER, r * WheelATheme.POCKET_INNER, seg.startAngle, seg.endAngle), fillPaint)
            }

            val coneShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = ringShader(
                    r * WheelATheme.CONE_INNER,
                    r * WheelATheme.POCKET_INNER,
                    alpha(Color.BLACK, WheelATheme.CONE_SHADE),
                    Color.TRANSPARENT,
                )
            }
            drawPath(ringPath(r * WheelATheme.CONE_INNER, r * WheelATheme.POCKET_INNER), coneShade)

            val frets = Path()
            val hairlines = Path()
            for (seg in WHEEL_GEOMETRY.segments) {
                val sa = seg.startAngle
                frets.moveTo(px(r * WheelATheme.POCKET_INNER, sa), py(r * WheelATheme.POCKET_INNER, sa))
                frets.lineTo(px(r * WheelATheme.FRET_OUTER, sa), py(r * WheelATheme.FRET_OUTER, sa))
                hairlines.moveTo(px(r * WheelATheme.CONE_INNER, sa), py(r * WheelATheme.CONE_INNER, sa))
                hairlines.lineTo(px(r * WheelATheme.POCKET_INNER, sa), py(r * WheelATheme.POCKET_INNER, sa))
            }
            drawPath(
                frets,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = r * WheelATheme.FRET_WIDTH
                    color = metal
                },
            )
            drawPath(
                hairlines,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = maxOf(0.5f, r * WheelATheme.HAIRLINE_WIDTH)
                    color = alpha(WHITE, WheelATheme.HAIRLINE_OPACITY)
                },
            )

            drawCircle(
                cx, cy, r * WheelATheme.FRET_OUTER,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = r * 0.01f; color = metal },
            )
            drawCircle(
                cx, cy, r * WheelATheme.POCKET_INNER,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = r * 0.008f; color = metal },
            )

            // Hub and brass turret.
            val hub = r * WheelATheme.HUB_RADIUS
            drawCircle(
                cx, cy, hub,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(cx, cy, hub, theme.hubInner.toInt(), theme.hubOuter.toInt(), Shader.TileMode.CLAMP)
                },
            )
            drawCircle(
                cx, cy, hub,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = r * 0.01f; color = metal },
            )
            val spokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = r * WheelATheme.SPOKE_WIDTH
                color = metal
            }
            val endFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = metalHighlight }
            val endR = r * WheelATheme.SPOKE_END_RADIUS
            for (k in 0 until 4) {
                val angle = k * 90.0 + 45.0
                val ex = px(r * WheelATheme.SPOKE_RADIUS, angle)
                val ey = py(r * WheelATheme.SPOKE_RADIUS, angle)
                drawLine(cx, cy, ex, ey, spokePaint)
                drawCircle(ex, ey, endR, endFill)
            }
            drawCircle(cx, cy, r * WheelATheme.KNOB_RADIUS, metalFill)

            // Upright category labels in turning head's frame.
            val labelRadius = r * WheelATheme.LABEL_RADIUS
            val baseFontPx = r * WheelATheme.LABEL_FONT_SIZE
            for (seg in WHEEL_GEOMETRY.segments) {
                val slice = WHEEL_SLICES[seg.index]
                val labelText = WheelATheme.labelText(slice.name)
                val expectedLines = if (labelText.contains('\n')) 2 else 1
                val halfSweep = min(seg.sweep, 180.0) / 2 * PI / 180
                val chordWidth = maxOf(1f, (2 * labelRadius * sin(halfSweep) * WheelATheme.LABEL_CHORD_SHARE).toFloat())
                val lp = paint(baseFontPx, 700, WheelATheme.LABEL.toInt())
                var scale = 1f
                var sl = layout(labelText, lp, chordWidth.toInt().coerceAtLeast(1), expectedLines)
                while (scale > 0.5f) {
                    val maxLineW = (0 until sl.lineCount).maxOfOrNull { sl.getLineWidth(it) } ?: 0f
                    val ellipsized = (0 until sl.lineCount).any { sl.getEllipsisCount(it) > 0 }
                    if (!ellipsized && sl.lineCount <= expectedLines && maxLineW <= chordWidth) break
                    scale -= 0.05f
                    lp.textSize = baseFontPx * scale
                    sl = layout(labelText, lp, chordWidth.toInt().coerceAtLeast(1), expectedLines)
                }
                val flipped = WheelATheme.labelIsFlipped(seg.midAngle + wheelRotation)
                withRotation(seg.midAngle.toFloat(), cx, cy) {
                    val lx = cx
                    val ly = cy - labelRadius
                    withRotation(if (flipped) 180f else 0f, lx, ly) {
                        drawLayout(sl, lx - sl.width / 2f, ly - sl.height / 2f)
                    }
                }
            }
        }

        // 3. Ball seated in pocket 0 (12 o'clock).
        val bx = cx
        val by = cy - r * BallPath.REST_RADIUS.toFloat()
        val br = r * BallPath.BALL_RADIUS.toFloat()
        c.drawOval(
            RectF(bx - br * 1.1f, by - br * 0.8f, bx + br * 1.1f, by + br * 1.4f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 0, 0, 0) },
        )
        c.drawCircle(bx, by, br, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WheelATheme.BALL.toInt() })
        c.drawOval(
            RectF(bx - br * 0.55f, by - br * 0.6f, bx - br * 0.05f, by - br * 0.15f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WheelATheme.BALL_HIGHLIGHT.toInt() },
        )

        // 4. Teal pointer at 12 o'clock.
        val half = r * WheelATheme.POINTER_BASE_HALF_WIDTH
        val pointer = Path().apply {
            moveTo(cx - half, cy - r)
            lineTo(cx + half, cy - r)
            lineTo(cx, cy - r * WheelATheme.POINTER_TIP_RADIUS)
            close()
        }
        c.drawPath(pointer, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.pointer.toInt() })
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
