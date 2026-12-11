package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The one place that decides how big a ratings grid's cells are.
 *
 * A grid (the all-seasons matrix in the app, one season's strip, the share chart) keeps its
 * preferred cell, spacing, label column and season header while they fit inside a large maximum
 * width and height. Once a count pushes past that maximum — many seasons, many episodes — the
 * cells, the spacing on that axis and the text shrink together, axis by axis, so every row and
 * column stays visible inside the bound instead of hiding behind a scroll or being cut off.
 * Shrinking stops at the spec's minimums: below them a cell could no longer be read or tapped,
 * so the fit reports [RatingsGridFit.fitsWidth]/[RatingsGridFit.fitsHeight] as false and the
 * caller keeps its scroll viewport at the minimum geometry (or, for the share image, truncates
 * to what fits at those minimums and says so).
 *
 * Every ratings surface feeds its own [RatingsGridSpec] through this single function, so the
 * shrink rule exists once. This file is pure size math: no formatting, no band lookup, no strings.
 */
internal data class RatingsGridSpec(
    val preferredCellWidth: Dp,
    val preferredCellHeight: Dp,
    val preferredSpacingX: Dp,
    val preferredSpacingY: Dp,
    /** The episode-label column. Zero on surfaces without one (the strip). */
    val preferredLabelWidth: Dp,
    /** The season-header row. Zero on surfaces without one (the strip). */
    val preferredHeaderHeight: Dp,
    val preferredCornerRadius: Dp,
    val minimumCellWidth: Dp,
    val minimumCellHeight: Dp,
    val minimumSpacing: Dp,
    val minimumLabelWidth: Dp,
    val minimumHeaderHeight: Dp,
)

/** The fitted geometry of one grid: sizes to draw, the text scale they imply, and whether they fit. */
internal data class RatingsGridFit(
    val cellWidth: Dp,
    val cellHeight: Dp,
    val spacingX: Dp,
    val spacingY: Dp,
    val labelWidth: Dp,
    val headerHeight: Dp,
    val cornerRadius: Dp,
    /** Cell-size ratio on each axis (1 when that axis kept its preferred size). */
    val scaleX: Float,
    val scaleY: Float,
    /** The tighter of the two scales: the factor a cell's score text shrinks by. */
    val textScale: Float,
    val totalWidth: Dp,
    val totalHeight: Dp,
    val fitsWidth: Boolean,
    val fitsHeight: Boolean,
) {
    val fits: Boolean get() = fitsWidth && fitsHeight
}

/**
 * Fits [countAcross] × [countDown] cells inside ([maxWidth], [maxHeight]) under [spec].
 *
 * The width total is label + one gap after it + the cells and the gaps between them; the height
 * total is header + one gap after it + the rows and the gaps between them. A surface with no
 * label/header (fixed size zero) has no gap after a fixed segment: gaps are count − 1.
 * An empty axis keeps the preferred geometry and always fits.
 */
internal fun fitRatingsGrid(
    countAcross: Int,
    countDown: Int,
    maxWidth: Dp,
    maxHeight: Dp,
    spec: RatingsGridSpec,
): RatingsGridFit {
    val across = fitAxis(
        count = countAcross,
        preferredCell = spec.preferredCellWidth,
        preferredSpacing = spec.preferredSpacingX,
        preferredFixed = spec.preferredLabelWidth,
        minimumCell = spec.minimumCellWidth,
        minimumSpacing = spec.minimumSpacing,
        minimumFixed = spec.minimumLabelWidth,
        maxTotal = maxWidth,
    )
    val down = fitAxis(
        count = countDown,
        preferredCell = spec.preferredCellHeight,
        preferredSpacing = spec.preferredSpacingY,
        preferredFixed = spec.preferredHeaderHeight,
        minimumCell = spec.minimumCellHeight,
        minimumSpacing = spec.minimumSpacing,
        minimumFixed = spec.minimumHeaderHeight,
        maxTotal = maxHeight,
    )
    val scaleX = if (spec.preferredCellWidth > 0.dp) {
        across.cell.value / spec.preferredCellWidth.value
    } else {
        1f
    }
    val scaleY = if (spec.preferredCellHeight > 0.dp) {
        down.cell.value / spec.preferredCellHeight.value
    } else {
        1f
    }
    val textScale = minOf(scaleX, scaleY).coerceIn(0f, 1f)
    val cornerRadius = minOf(
        spec.preferredCornerRadius * textScale,
        minOf(across.cell, down.cell) * CORNER_FRACTION_OF_CELL,
    )
    return RatingsGridFit(
        cellWidth = across.cell,
        cellHeight = down.cell,
        spacingX = across.spacing,
        spacingY = down.spacing,
        labelWidth = across.fixed,
        headerHeight = down.fixed,
        cornerRadius = cornerRadius,
        scaleX = scaleX,
        scaleY = scaleY,
        textScale = textScale,
        totalWidth = across.total,
        totalHeight = down.total,
        fitsWidth = across.fits,
        fitsHeight = down.fits,
    )
}

/** How many cells of at least the minimums fit one axis: the share chart's truncation capacity. */
internal fun ratingsGridCapacity(maxTotal: Dp, fixed: Dp, minimumCell: Dp, minimumSpacing: Dp): Int {
    val cellPlusGap = minimumCell + minimumSpacing
    if (cellPlusGap <= 0.dp) return 0
    // n cells take n gaps when a fixed segment precedes them (see fitRatingsGrid), so the
    // budget covers n × (cell + spacing); with no fixed segment the last cell needs no gap.
    val budget = maxTotal - fixed + if (fixed > 0.dp) 0.dp else minimumSpacing
    return (budget.value / cellPlusGap.value).toInt().coerceAtLeast(0)
}

private data class AxisFit(
    val cell: Dp,
    val spacing: Dp,
    val fixed: Dp,
    val total: Dp,
    val fits: Boolean,
)

private fun fitAxis(
    count: Int,
    preferredCell: Dp,
    preferredSpacing: Dp,
    preferredFixed: Dp,
    minimumCell: Dp,
    minimumSpacing: Dp,
    minimumFixed: Dp,
    maxTotal: Dp,
): AxisFit {
    if (count <= 0) {
        return AxisFit(preferredCell, preferredSpacing, preferredFixed, preferredFixed, fits = true)
    }
    val gaps = if (preferredFixed > 0.dp) count else (count - 1).coerceAtLeast(0)
    val natural = preferredFixed + preferredCell * count + preferredSpacing * gaps
    // An unbounded axis (a parent measuring without a limit) keeps the natural size.
    val bound = if (maxTotal == Dp.Infinity || maxTotal >= natural) natural else maxTotal
    // Try the full fixed segment first, then the smallest one: giving up label/header space is
    // the last freedom before the minimums themselves stop fitting.
    val fitted = listOf(preferredFixed, minimumFixed).distinct().firstNotNullOfOrNull { fixed ->
        scaledAxisFit(
            count = count,
            gaps = gaps,
            preferredCell = preferredCell,
            preferredSpacing = preferredSpacing,
            fixed = fixed,
            bound = bound,
            minimumCell = minimumCell,
            minimumSpacing = minimumSpacing,
        )
    }
    // Even the minimums overflow the bound: report them with fits = false. In-app surfaces keep
    // scrolling at this geometry; the share image truncates to ratingsGridCapacity instead.
    return fitted ?: AxisFit(
        cell = minimumCell,
        spacing = minimumSpacing,
        fixed = minimumFixed,
        total = minimumFixed + minimumCell * count + minimumSpacing * gaps,
        fits = false,
    )
}

/** The fit for one fixed-segment size, or null when even the minimums overflow [bound] under it. */
private fun scaledAxisFit(
    count: Int,
    gaps: Int,
    preferredCell: Dp,
    preferredSpacing: Dp,
    fixed: Dp,
    bound: Dp,
    minimumCell: Dp,
    minimumSpacing: Dp,
): AxisFit? {
    val budget = bound - fixed
    val cellsSpace = preferredCell * count + preferredSpacing * gaps
    return when {
        budget <= 0.dp -> null
        cellsSpace <= budget -> AxisFit(preferredCell, preferredSpacing, fixed, fixed + cellsSpace, fits = true)
        else -> {
            // Shrink cell and spacing by one factor for this axis; then let whichever hits its
            // minimum first hand its share to the other, so the axis fills the bound exactly.
            val scale = budget.value / cellsSpace.value
            var cell = preferredCell * scale
            var spacing = preferredSpacing * scale
            if (gaps > 0 && spacing < minimumSpacing) {
                spacing = minimumSpacing
                cell = (budget - spacing * gaps) / count
            }
            if (cell < minimumCell) {
                cell = minimumCell
                spacing = if (gaps > 0) {
                    ((budget - cell * count) / gaps).coerceIn(minimumSpacing, preferredSpacing)
                } else {
                    preferredSpacing
                }
            }
            val total = fixed + cell * count + spacing * gaps
            // The scaled sizes sum back to the bound up to float rounding; a hair past it is a fit.
            if (total <= bound + FIT_EPSILON) {
                AxisFit(cell, spacing, fixed, total.coerceAtMost(bound), fits = true)
            } else {
                null
            }
        }
    }
}

/** A corner wider than this fraction of the smaller cell side turns a shrunk cell into a pill. */
private const val CORNER_FRACTION_OF_CELL = 0.3f

/** Sub-pixel slack for the scaled sizes summing back to their bound in float arithmetic. */
private val FIT_EPSILON = 0.1.dp
