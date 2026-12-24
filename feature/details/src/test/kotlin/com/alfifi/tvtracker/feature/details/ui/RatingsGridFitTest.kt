package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Locks the shrink rule every ratings surface shares: preferred cells while the series fits the
 * bound, smaller cells (never a cut row or column) once it does not, and an honest not-fits at
 * the minimums so the caller can scroll (in-app) or truncate-and-say-so (share image).
 */
class RatingsGridFitTest {

    @Test
    fun `a small series keeps the preferred geometry untouched`() {
        val fit = fitRatingsGrid(
            countAcross = 5,
            countDown = 10,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fits).isTrue()
        assertThat(fit.cellWidth).isEqualTo(46.dp)
        assertThat(fit.cellHeight).isEqualTo(38.dp)
        assertThat(fit.spacingX).isEqualTo(6.dp)
        assertThat(fit.spacingY).isEqualTo(6.dp)
        assertThat(fit.labelWidth).isEqualTo(28.dp)
        assertThat(fit.headerHeight).isEqualTo(24.dp)
        assertThat(fit.textScale).isEqualTo(1f)
        // label + its gap + 5 cells + the gaps between them; header likewise on the height axis.
        assertThat(fit.totalWidth).isEqualTo(28.dp + 6.dp + 46.dp * 5 + 6.dp * 4)
        assertThat(fit.totalHeight).isEqualTo(24.dp + 6.dp * 10 + 38.dp * 10)
    }

    @Test
    fun `many seasons shrink only the width axis`() {
        val fit = fitRatingsGrid(
            countAcross = 20,
            countDown = 10,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fitsWidth).isTrue()
        assertThat(fit.totalWidth.value).isAtMost(360f)
        assertThat(fit.cellWidth).isLessThan(46.dp)
        assertThat(fit.cellWidth).isAtLeast(MATRIX_GRID_SPEC.minimumCellWidth)
        assertThat(fit.cellHeight).isEqualTo(38.dp)
        assertThat(fit.scaleY).isEqualTo(1f)
        assertThat(fit.scaleX).isLessThan(1f)
    }

    @Test
    fun `many episodes shrink only the height axis`() {
        val fit = fitRatingsGrid(
            countAcross = 5,
            countDown = 40,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fitsHeight).isTrue()
        assertThat(fit.totalHeight.value).isAtMost(720f)
        assertThat(fit.cellHeight).isLessThan(38.dp)
        assertThat(fit.cellHeight).isAtLeast(MATRIX_GRID_SPEC.minimumCellHeight)
        assertThat(fit.cellWidth).isEqualTo(46.dp)
        assertThat(fit.scaleX).isEqualTo(1f)
    }

    @Test
    fun `a long-running series fits both bounds with every row and column kept`() {
        // 20 seasons × 40 episodes: past both preferred bounds, inside both minimums.
        val fit = fitRatingsGrid(
            countAcross = 20,
            countDown = 40,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fits).isTrue()
        assertThat(fit.totalWidth.value).isAtMost(360f)
        assertThat(fit.totalHeight.value).isAtMost(720f)
        assertThat(fit.cellWidth.value).isAtLeast(MATRIX_GRID_SPEC.minimumCellWidth.value)
        assertThat(fit.cellHeight.value).isAtLeast(MATRIX_GRID_SPEC.minimumCellHeight.value)
        assertThat(fit.textScale).isLessThan(1f)
        assertThat(fit.textScale).isEqualTo(minOf(fit.scaleX, fit.scaleY))
    }

    @Test
    fun `past the minimums the fit says so instead of crushing cells further`() {
        val fit = fitRatingsGrid(
            countAcross = 60,
            countDown = 400,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fitsWidth).isFalse()
        assertThat(fit.fitsHeight).isFalse()
        assertThat(fit.cellWidth).isEqualTo(MATRIX_GRID_SPEC.minimumCellWidth)
        assertThat(fit.cellHeight).isEqualTo(MATRIX_GRID_SPEC.minimumCellHeight)
        assertThat(fit.totalWidth.value).isGreaterThan(360f)
        assertThat(fit.totalHeight.value).isGreaterThan(720f)
    }

    @Test
    fun `a single column shrinks to the width left by the label`() {
        val fit = fitRatingsGrid(
            countAcross = 1,
            countDown = 1,
            maxWidth = 60.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fitsWidth).isTrue()
        assertThat(fit.totalWidth.value).isAtMost(60f)
        assertThat(fit.cellWidth).isLessThan(46.dp)
    }

    @Test
    fun `an empty grid keeps the preferred geometry`() {
        val fit = fitRatingsGrid(
            countAcross = 0,
            countDown = 0,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fits).isTrue()
        assertThat(fit.cellWidth).isEqualTo(46.dp)
        assertThat(fit.cellHeight).isEqualTo(38.dp)
    }

    @Test
    fun `an ordinary series keeps full-size cells inside the raised matrix bounds`() {
        // Game of Thrones: 8 seasons × 10 episodes. The matrix fits against max(available, 600)
        // wide × 960 high, so a series this size is never shrunk to a phone's width.
        val fit = fitRatingsGrid(
            countAcross = 8,
            countDown = 10,
            maxWidth = 600.dp,
            maxHeight = 960.dp,
            spec = MATRIX_GRID_SPEC,
        )

        assertThat(fit.fits).isTrue()
        assertThat(fit.cellWidth).isEqualTo(46.dp)
        assertThat(fit.cellHeight).isEqualTo(38.dp)
        assertThat(fit.totalWidth).isEqualTo(28.dp + 6.dp + 46.dp * 8 + 6.dp * 7)
    }

    @Test
    fun `the strip spec shrinks a long season's rows inside its bound`() {
        // 100 episodes at five per row = 20 rows of the strip's tall cells.
        val fit = fitRatingsGrid(
            countAcross = 5,
            countDown = 20,
            maxWidth = 360.dp,
            maxHeight = 720.dp,
            spec = STRIP_GRID_SPEC,
        )

        assertThat(fit.fits).isTrue()
        assertThat(fit.totalHeight.value).isAtMost(720f)
        assertThat(fit.cellHeight).isLessThan(68.dp)
        assertThat(fit.cellHeight).isAtLeast(STRIP_GRID_SPEC.minimumCellHeight)
        assertThat(fit.labelWidth).isEqualTo(0.dp)
        assertThat(fit.headerHeight).isEqualTo(0.dp)
    }

    @Test
    fun `the share layout keeps the source sheet width for a normal series`() {
        // SeriesGraph's web card is a fixed 684 sheet whose cells never shrink (52x32 at a
        // 56 pitch); a five-season show simply leaves the right side of the sheet empty.
        val layout = shareChartLayout(columnCount = 5, rowCount = 23)

        assertThat(layout.truncated).isFalse()
        assertThat(layout.shownColumns).isEqualTo(5)
        assertThat(layout.shownRows).isEqualTo(23)
        assertThat(layout.cardWidth).isEqualTo(684.dp)
    }

    @Test
    fun `the share layout grows sideways for a long run instead of shrinking cells`() {
        val layout = shareChartLayout(columnCount = 12, rowCount = 24)

        assertThat(layout.truncated).isFalse()
        assertThat(layout.shownColumns).isEqualTo(12)
        // padding 24 + poster column 140 + gap 20 + labels 36 + gap 4, then 56 per season
        // less the last gap: 224 + 56*12 - 4.
        assertThat(layout.cardWidth).isEqualTo(892.dp)
    }

    @Test
    fun `the share layout truncates only past this app's caps and says what it keeps`() {
        val layout = shareChartLayout(columnCount = 40, rowCount = 100)

        assertThat(layout.truncated).isTrue()
        assertThat(layout.shownColumns).isEqualTo(16)
        assertThat(layout.shownRows).isEqualTo(31)
        assertThat(layout.cardWidth).isEqualTo(1116.dp)
    }

    @Test
    fun `the wrapped share layout flows ten cells a line inside the widened sheet`() {
        // Person of Interest at the source: 5 seasons, 23 episodes in the longest.
        val layout = shareChartLayout(
            columnCount = 5,
            rowCount = 23,
            posterLayout = SharePosterLayout.LEFT,
            chartStyle = ShareChartStyle.WRAPPED,
        )

        assertThat(layout.wrappedPerLine).isEqualTo(10)
        // pads 24 + poster column 140 + gap 20 + inner pads 24 - last gap 6, then 66 a cell.
        assertThat(layout.cardWidth).isEqualTo(862.dp)
    }

    @Test
    fun `the inverted share layout counts episodes as columns plus the average column`() {
        val layout = shareChartLayout(
            columnCount = 5,
            rowCount = 23,
            posterLayout = SharePosterLayout.LEFT,
            chartStyle = ShareChartStyle.GRID,
            invert = true,
            showAverages = true,
        )

        // 224 base + 56*23 - 4 cells + the 106-wide average column with its gap.
        assertThat(layout.cardWidth).isEqualTo(1618.dp)
    }

    @Test
    fun `the inverted share layout without averages drops the average column`() {
        val layout = shareChartLayout(
            columnCount = 5,
            rowCount = 23,
            posterLayout = SharePosterLayout.LEFT,
            chartStyle = ShareChartStyle.GRID,
            invert = true,
            showAverages = false,
        )

        assertThat(layout.cardWidth).isEqualTo(1508.dp)
    }

    @Test
    fun `the top and background posters keep their own minimum sheet widths`() {
        val top = shareChartLayout(
            columnCount = 5,
            rowCount = 23,
            posterLayout = SharePosterLayout.TOP,
            chartStyle = ShareChartStyle.GRID,
        )
        val background = shareChartLayout(
            columnCount = 5,
            rowCount = 23,
            posterLayout = SharePosterLayout.BACKGROUND,
            chartStyle = ShareChartStyle.GRID,
        )

        assertThat(top.cardWidth).isEqualTo(400.dp)
        assertThat(background.cardWidth).isEqualTo(640.dp)
    }

    @Test
    fun `fill metrics stretch grid cells and gaps to the whole fixed canvas`() {
        val metrics = shareFillGridMetrics(
            availableWidth = 500.dp,
            availableHeight = 1000.dp,
            horizontalCount = 8,
            verticalCount = 10,
            hasAverageRow = true,
        )

        // Height: header + average row + ten cells + eleven gaps land exactly on the canvas.
        val totalHeight = 20.dp + 29.dp + metrics.cellHeight * 10f + metrics.rowGap * 11f
        assertThat(totalHeight.value).isWithin(0.5f).of(1000f)
        // Width: label + eight cells + nine gaps use the full chart column.
        val totalWidth = 36.dp + metrics.cellWidth * 8f + metrics.columnGap * 9f
        assertThat(totalWidth.value).isWithin(0.5f).of(500f)
        assertThat(metrics.cellHeight).isEqualTo(64.dp)
        assertThat(metrics.cellWidth).isAtLeast(52.dp)
        assertThat(metrics.cellWidth).isAtMost(72.dp)
        assertThat(metrics.textScale).isGreaterThan(1f)
    }

    @Test
    fun `fill metrics cap wide cells and spread the rest into column gaps`() {
        val metrics = shareFillGridMetrics(
            availableWidth = 500.dp,
            availableHeight = 600.dp,
            horizontalCount = 5,
            verticalCount = 8,
        )

        assertThat(metrics.cellWidth).isEqualTo(72.dp)
        val totalWidth = 36.dp + metrics.cellWidth * 5f + metrics.columnGap * 6f
        assertThat(totalWidth.value).isWithin(0.5f).of(500f)
        assertThat(metrics.columnGap).isGreaterThan(4.dp)
    }

    @Test
    fun `fill metrics keep the inverted average column inside the canvas`() {
        val metrics = shareFillGridMetrics(
            availableWidth = 1000.dp,
            availableHeight = 700.dp,
            horizontalCount = 12,
            verticalCount = 5,
            averageColumnWidth = 106.dp,
        )

        val totalWidth = 36.dp + metrics.cellWidth * 12f + 106.dp + metrics.columnGap * 14f
        assertThat(totalWidth.value).isWithin(0.5f).of(1000f)
        assertThat(metrics.cellWidth).isAtMost(72.dp)
        assertThat(metrics.cellWidth).isAtLeast(52.dp)
    }

    @Test
    fun `fill metrics never shrink a cell below the source geometry`() {
        val metrics = shareFillGridMetrics(
            availableWidth = 300.dp,
            availableHeight = 200.dp,
            horizontalCount = 12,
            verticalCount = 10,
            hasAverageRow = true,
        )

        assertThat(metrics.cellWidth).isEqualTo(52.dp)
        assertThat(metrics.cellHeight).isEqualTo(32.dp)
        assertThat(metrics.columnGap).isEqualTo(4.dp)
        assertThat(metrics.rowGap).isEqualTo(6.dp)
        assertThat(metrics.textScale).isEqualTo(1f)
    }
}
