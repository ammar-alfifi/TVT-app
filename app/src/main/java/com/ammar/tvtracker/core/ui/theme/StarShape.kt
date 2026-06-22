package com.ammar.tvtracker.core.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Exact Font Awesome Free v7.0.2 star path (viewBox 640x640)
// https://fontawesome.com/icons/star
private fun DrawScope.drawFAStar(
    w: Float,
    h: Float,
    color: Color,
    style: androidx.compose.ui.graphics.drawscope.DrawStyle? = null,
) {
    val sx = w / 640f
    val sy = h / 640f
    val path = Path().apply {
        // M 341.5 45.1
        moveTo(341.5f * sx, 45.1f * sy)
        // C 337.4 37.1 329.1 32 320.1 32
        cubicTo(337.4f * sx, 37.1f * sy, 329.1f * sx, 32f * sy, 320.1f * sx, 32f * sy)
        // C 311.1 32 302.8 37.1 298.7 45.1
        cubicTo(311.1f * sx, 32f * sy, 302.8f * sx, 37.1f * sy, 298.7f * sx, 45.1f * sy)
        // L 225.1 189.3
        lineTo(225.1f * sx, 189.3f * sy)
        // L 65.2 214.7
        lineTo(65.2f * sx, 214.7f * sy)
        // C 56.3 216.1 48.9 222.4 46.1 231
        cubicTo(56.3f * sx, 216.1f * sy, 48.9f * sx, 222.4f * sy, 46.1f * sx, 231f * sy)
        // C 43.3 239.6 45.6 249 51.9 255.4
        cubicTo(43.3f * sx, 239.6f * sy, 45.6f * sx, 249f * sy, 51.9f * sx, 255.4f * sy)
        // L 166.3 369.9
        lineTo(166.3f * sx, 369.9f * sy)
        // L 141.1 529.8
        lineTo(141.1f * sx, 529.8f * sy)
        // C 139.7 538.7 143.4 547.7 150.7 553
        cubicTo(139.7f * sx, 538.7f * sy, 143.4f * sx, 547.7f * sy, 150.7f * sx, 553f * sy)
        // C 158 558.3 167.6 559.1 175.7 555
        cubicTo(158f * sx, 558.3f * sy, 167.6f * sx, 559.1f * sy, 175.7f * sx, 555f * sy)
        // L 320.1 481.6
        lineTo(320.1f * sx, 481.6f * sy)
        // L 464.4 555
        lineTo(464.4f * sx, 555f * sy)
        // C 472.4 559.1 482.1 558.3 489.4 553
        cubicTo(472.4f * sx, 559.1f * sy, 482.1f * sx, 558.3f * sy, 489.4f * sx, 553f * sy)
        // C 496.7 547.7 500.4 538.8 499 529.8
        cubicTo(496.7f * sx, 547.7f * sy, 500.4f * sx, 538.8f * sy, 499f * sx, 529.8f * sy)
        // L 473.7 369.9
        lineTo(473.7f * sx, 369.9f * sy)
        // L 588.1 255.4
        lineTo(588.1f * sx, 255.4f * sy)
        // C 594.5 249 596.7 239.6 593.9 231
        cubicTo(594.5f * sx, 249f * sy, 596.7f * sx, 239.6f * sy, 593.9f * sx, 231f * sy)
        // C 591.1 222.4 583.8 216.1 574.8 214.7
        cubicTo(591.1f * sx, 222.4f * sy, 583.8f * sx, 216.1f * sy, 574.8f * sx, 214.7f * sy)
        // L 415 189.3
        lineTo(415f * sx, 189.3f * sy)
        // L 341.5 45.1
        lineTo(341.5f * sx, 45.1f * sy)
        close()
    }
    drawPath(path, color = color, style = style ?: androidx.compose.ui.graphics.drawscope.Fill)
}

@Composable
fun StarIcon(
    fillFraction: Float,
    size: Dp = 24.dp,
    activeColor: Color = Color(0xFF4CAF50),
    inactiveColor: Color = Color(0xFF333333),
    strokeWidth: Dp = 0.dp,
) {
    // Keep the logical fill fraction (used for rating value) but render
    // certain quarter-step values more prominently so the user can
    // visually distinguish them from empty/full stars.
    // Map ~0.25 -> 0.35 and ~0.75 -> 0.65 while preserving 0.0, 0.5, 1.0.
    val clampedRaw = fillFraction.coerceIn(0f, 1f)
    val eps = 0.02f
    val clamped = when {
        kotlin.math.abs(clampedRaw - 0.25f) <= eps -> 0.35f
        kotlin.math.abs(clampedRaw - 0.75f) <= eps -> 0.65f
        else -> clampedRaw
    }
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokePx = strokeWidth.toPx()

        if (clamped >= 1f) {
            drawFAStar(w, h, activeColor)
        } else if (clamped <= 0f) {
            drawFAStar(w, h, inactiveColor, Stroke(width = strokePx.coerceAtLeast(w * 0.06f)))
        } else {
            drawFAStar(w, h, inactiveColor, Stroke(width = strokePx.coerceAtLeast(w * 0.06f)))
            drawContext.canvas.save()
            drawContext.canvas.clipRect(w * (1f - clamped), 0f, w, h)
            drawFAStar(w, h, activeColor)
            drawContext.canvas.restore()
        }
    }
}
