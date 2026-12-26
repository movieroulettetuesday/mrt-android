package com.movieroulettetuesday.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Shared spacing on the 4 dp scale, matching iOS `DesignSpec.spacing` ([4, 8, 12, 16, 24, 32, 48])
 * plus 20 dp (a 4 dp step used by the approved 1.4 sheet/card padding). Use these instead of
 * ad-hoc padding, gap or spacer literals. [minTouchTarget] is Material 3's 48 dp minimum.
 */
object MrtSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val minTouchTarget = 48.dp

    /** Screen side margin: 16 dp on phones, 24 dp on tablets (`DesignSpec.screenMarginPhone/Tablet`). */
    val screenMarginPhone = lg
    val screenMarginTablet = xxl
    val cardPadding = lg
    val rowVerticalPadding = md
    val sectionGap = xxl

    /** Every spacing step, smallest first. */
    val scale = listOf(xs, sm, md, lg, xl, xxl, xxxl, minTouchTarget)
}

/**
 * Shared corner radii, matching iOS `DesignSpec`: small 8 dp (chips, logos, thumbnails),
 * medium 12 dp (artwork, posters), large 20 dp (cards, sheets). Pills and circles stay
 * [androidx.compose.foundation.shape.CircleShape].
 */
object MrtRadius {
    val small = 8.dp
    val medium = 12.dp
    val large = 20.dp

    val smallShape = RoundedCornerShape(small)
    val mediumShape = RoundedCornerShape(medium)
    val largeShape = RoundedCornerShape(large)

    /** Top corners of every modal bottom sheet. */
    val sheetShape = RoundedCornerShape(topStart = large, topEnd = large)

    val scale = listOf(small, medium, large)
}

/**
 * Lines a row or tile title may use. Two at normal text size; at large font scales (1.5x and up) four,
 * so long titles wrap instead of being cut off with an ellipsis.
 */
@androidx.compose.runtime.Composable
fun titleMaxLines(): Int = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 4 else 2
