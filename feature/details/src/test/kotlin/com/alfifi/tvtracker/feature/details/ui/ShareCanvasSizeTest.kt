package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Fixed-format canvas sizing: grow to the chosen aspect, never crop the card's content. */
class ShareCanvasSizeTest {

    @Test
    fun `original format follows the background aspect only when one exists`() {
        assertThat(shareCanvasAspect(ShareFormat.ORIGINAL, backgroundAspect = 16f / 9f))
            .isEqualTo(16f / 9f)
        assertThat(shareCanvasAspect(ShareFormat.ORIGINAL, backgroundAspect = null)).isNull()
    }

    @Test
    fun `fixed formats ignore the background aspect`() {
        assertThat(shareCanvasAspect(ShareFormat.PORTRAIT, backgroundAspect = 16f / 9f))
            .isEqualTo(4f / 5f)
        assertThat(shareCanvasAspect(ShareFormat.STORY, backgroundAspect = 16f / 9f))
            .isEqualTo(9f / 16f)
        assertThat(shareCanvasAspect(ShareFormat.SQUARE, backgroundAspect = 16f / 9f))
            .isEqualTo(1f)
    }

    @Test
    fun `original format keeps the natural size`() {
        val natural = IntSize(684, 430)

        assertThat(shareCanvasSize(natural, aspectRatio = null)).isEqualTo(natural)
    }

    @Test
    fun `a wider natural card grows vertically to portrait and story`() {
        val natural = IntSize(684, 430)

        val portrait = shareCanvasSize(natural, aspectRatio = 4f / 5f)
        val story = shareCanvasSize(natural, aspectRatio = 9f / 16f)
        val square = shareCanvasSize(natural, aspectRatio = 1f)

        assertThat(portrait).isEqualTo(IntSize(684, 855))
        assertThat(story).isEqualTo(IntSize(684, 1216))
        assertThat(square).isEqualTo(IntSize(684, 684))
    }

    @Test
    fun `a taller natural card grows horizontally to a square canvas`() {
        val natural = IntSize(684, 900)

        val square = shareCanvasSize(natural, aspectRatio = 1f)

        assertThat(square).isEqualTo(IntSize(900, 900))
    }

    @Test
    fun `expanded canvas always contains the natural card at the requested aspect`() {
        val cases = listOf(
            IntSize(684, 430) to (4f / 5f),
            IntSize(684, 430) to (9f / 16f),
            IntSize(684, 430) to 1f,
            IntSize(684, 1300) to (9f / 16f),
            IntSize(684, 1300) to 1f,
            IntSize(1200, 700) to (4f / 5f),
        )

        cases.forEach { (natural, aspect) ->
            val canvas = shareCanvasSize(natural, aspect)
            assertThat(canvas.width).isAtLeast(natural.width)
            assertThat(canvas.height).isAtLeast(natural.height)
            assertThat(canvas.width.toFloat() / canvas.height).isWithin(0.002f).of(aspect)
        }
    }
}
