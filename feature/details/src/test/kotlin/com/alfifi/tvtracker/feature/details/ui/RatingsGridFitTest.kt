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
    fun `the share layout keeps a long series whole inside the card bounds`() {
        // The old card cut this off at 12 seasons and 24 rows; now every cell is drawn smaller.
        val layout = shareChartLayout(columnCount = 22, rowCount = 108)

        assertThat(layout.truncated).isFalse()
        assertThat(layout.shownColumns).isEqualTo(22)
        assertThat(layout.shownRows).isEqualTo(108)
        assertThat(layout.fit.totalWidth.value).isAtMost(444f)
        assertThat(layout.fit.totalHeight.value).isAtMost(1200f)
        assertThat(layout.fit.cellWidth).isAtLeast(SHARE_GRID_SPEC.minimumCellWidth)
        assertThat(layout.fit.cellHeight).isAtLeast(SHARE_GRID_SPEC.minimumCellHeight)
    }

    @Test
    fun `the share layout truncates only past the minimums and fits what it keeps`() {
        val layout = shareChartLayout(columnCount = 80, rowCount = 400)

        assertThat(layout.truncated).isTrue()
        assertThat(layout.shownColumns).isLessThan(80)
        assertThat(layout.shownRows).isLessThan(400)
        assertThat(layout.fit.fits).isTrue()
        assertThat(layout.fit.totalWidth.value).isAtMost(444f)
        assertThat(layout.fit.totalHeight.value).isAtMost(1200f)
    }

    @Test
    fun `the share card height is the fixed frame plus the fitted grid`() {
        val layout = shareChartLayout(columnCount = 22, rowCount = 108)

        assertThat(shareChartHeight(layout).value)
            .isWithin(0.01f)
            .of(18f * 2 + 24f + 8f + 126f + 16f + layout.fit.totalHeight.value)
    }
}
