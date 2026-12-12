package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/** Theme colors the share image is drawn with, resolved from the app theme by the caller. */
internal data class ShareImagePalette(
    val background: Int,
    val onBackground: Int,
    val primary: Int,
    val avatarBackground: Int,
    val avatarForeground: Int,
)

/** One badge highlight as the image draws it: its localized name and tier color. */
internal data class ShareBadgeLabel(
    val label: String,
    val color: Int,
)

/**
 * Draws the share card image directly on a 1080px-wide canvas — square or story-tall — with
 * native text measurement, so the exported PNG is born at handing-out resolution instead of
 * being an upscaled screen capture. Arabic shaping and centering are the platform text
 * stack's job (Paint), which is exactly what a messaging app's own renderer would do.
 */
internal object ProfileShareImageRenderer {

    fun render(
        name: String,
        levelLine: String,
        statsLine: String,
        footer: String,
        badges: List<ShareBadgeLabel>,
        variant: ShareCardVariant,
        palette: ShareImagePalette,
    ): Bitmap {
        val layout = layoutFor(variant)
        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH_PX, layout.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawColor(palette.background)
        drawAvatar(canvas, paint, layout, palette)
        drawFittedText(canvas, paint, name, layout.nameSizePx, palette.onBackground, layout.nameBaselinePx)
        paint.color = palette.primary
        paint.textSize = layout.levelSizePx
        canvas.drawText(levelLine, CENTER_X, layout.levelBaselinePx, paint)
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.color = palette.onBackground
        paint.textSize = layout.statsSizePx
        canvas.drawText(statsLine, CENTER_X, layout.statsBaselinePx, paint)
        drawBadges(canvas, paint, badges, layout, palette)
        paint.color = palette.onBackground
        paint.alpha = FOOTER_ALPHA
        paint.textSize = layout.footerSizePx
        canvas.drawText(footer, CENTER_X, layout.footerBaselinePx, paint)
        return bitmap
    }

    private fun drawAvatar(canvas: Canvas, paint: Paint, layout: Layout, palette: ShareImagePalette) {
        val bounds = RectF(
            CENTER_X - layout.avatarRadiusPx,
            layout.avatarCenterYPx - layout.avatarRadiusPx,
            CENTER_X + layout.avatarRadiusPx,
            layout.avatarCenterYPx + layout.avatarRadiusPx,
        )
        paint.color = palette.avatarBackground
        canvas.drawCircle(CENTER_X, layout.avatarCenterYPx, layout.avatarRadiusPx, paint)
        val clip = Path().apply { addOval(bounds, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        paint.color = palette.avatarForeground
        canvas.drawCircle(
            CENTER_X,
            layout.avatarCenterYPx - layout.avatarRadiusPx * HEAD_LIFT,
            layout.avatarRadiusPx * HEAD_RADIUS,
            paint,
        )
        val body = RectF(
            CENTER_X - layout.avatarRadiusPx * BODY_HALF_WIDTH,
            layout.avatarCenterYPx + layout.avatarRadiusPx * BODY_TOP,
            CENTER_X + layout.avatarRadiusPx * BODY_HALF_WIDTH,
            layout.avatarCenterYPx + layout.avatarRadiusPx,
        )
        canvas.drawOval(body, paint)
        canvas.restore()
    }

    /** Shrinks the text to fit the card width, then ellipsizes — a name never overflows. */
    private fun drawFittedText(
        canvas: Canvas,
        paint: Paint,
        text: String,
        targetSizePx: Float,
        color: Int,
        baselinePx: Float,
    ) {
        paint.color = color
        var size = targetSizePx
        paint.textSize = size
        while (size > MIN_NAME_SIZE_PX && paint.measureText(text) > MAX_TEXT_WIDTH_PX) {
            size -= NAME_SHRINK_STEP_PX
            paint.textSize = size
        }
        val fitted = if (paint.measureText(text) > MAX_TEXT_WIDTH_PX) ellipsize(paint, text) else text
        canvas.drawText(fitted, CENTER_X, baselinePx, paint)
    }

    private fun ellipsize(paint: Paint, text: String): String {
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ELLIPSIS) > MAX_TEXT_WIDTH_PX) {
            end--
        }
        return text.substring(0, end) + ELLIPSIS
    }

    private fun drawBadges(
        canvas: Canvas,
        paint: Paint,
        badges: List<ShareBadgeLabel>,
        layout: Layout,
        palette: ShareImagePalette,
    ) {
        if (badges.isEmpty()) return
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.textSize = layout.badgeTextSizePx
        paint.textAlign = Paint.Align.LEFT
        val measured = badges.map { badge -> badge to paint.measureText(badge.label) }
        val rows = packRows(measured, layout)
        rows.forEachIndexed { rowIndex, row ->
            val rowWidth = row.fold(0f) { total, (_, labelWidth) ->
                total + layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX + labelWidth
            } - BADGE_GAP_PX
            var x = CENTER_X - rowWidth / 2f
            val centerY = layout.badgesStartYPx + rowIndex * layout.badgeRowHeightPx
            row.forEach { (badge, labelWidth) ->
                paint.color = badge.color
                canvas.drawCircle(x + layout.badgeDotRadiusPx, centerY, layout.badgeDotRadiusPx, paint)
                paint.color = palette.onBackground
                paint.alpha = BADGE_LABEL_ALPHA
                val metrics = paint.fontMetrics
                val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
                canvas.drawText(badge.label, x + layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX, baseline, paint)
                paint.alpha = ALPHA_OPAQUE
                x += layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX + labelWidth + BADGE_GAP_PX
            }
        }
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    /** Greedy row packing: badges flow left-to-right (visually centered) and wrap when full. */
    private fun packRows(
        measured: List<Pair<ShareBadgeLabel, Float>>,
        layout: Layout,
    ): List<List<Pair<ShareBadgeLabel, Float>>> {
        val rows = mutableListOf<MutableList<Pair<ShareBadgeLabel, Float>>>()
        var row = mutableListOf<Pair<ShareBadgeLabel, Float>>()
        var rowWidth = 0f
        measured.forEach { item ->
            val itemWidth = layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX + item.second
            val added = if (row.isEmpty()) itemWidth else rowWidth + BADGE_GAP_PX + itemWidth
            if (added > MAX_TEXT_WIDTH_PX && row.isNotEmpty()) {
                rows += row
                row = mutableListOf(item)
                rowWidth = itemWidth
            } else {
                row += item
                rowWidth = added
            }
        }
        if (row.isNotEmpty()) rows += row
        return rows
    }

    private fun layoutFor(variant: ShareCardVariant): Layout = when (variant) {
        ShareCardVariant.SQUARE -> Layout(
            heightPx = SQUARE_HEIGHT_PX,
            avatarCenterYPx = 320f,
            avatarRadiusPx = 130f,
            nameBaselinePx = 560f,
            nameSizePx = 76f,
            levelBaselinePx = 640f,
            levelSizePx = 46f,
            statsBaselinePx = 725f,
            statsSizePx = 42f,
            badgesStartYPx = 835f,
            badgeDotRadiusPx = 24f,
            badgeTextSizePx = 36f,
            badgeRowHeightPx = 84f,
            footerBaselinePx = 1000f,
            footerSizePx = 34f,
        )
        ShareCardVariant.STORY -> Layout(
            heightPx = STORY_HEIGHT_PX,
            avatarCenterYPx = 560f,
            avatarRadiusPx = 170f,
            nameBaselinePx = 920f,
            nameSizePx = 88f,
            levelBaselinePx = 1020f,
            levelSizePx = 52f,
            statsBaselinePx = 1115f,
            statsSizePx = 48f,
            badgesStartYPx = 1300f,
            badgeDotRadiusPx = 28f,
            badgeTextSizePx = 42f,
            badgeRowHeightPx = 100f,
            footerBaselinePx = 1800f,
            footerSizePx = 40f,
        )
    }

    private data class Layout(
        val heightPx: Int,
        val avatarCenterYPx: Float,
        val avatarRadiusPx: Float,
        val nameBaselinePx: Float,
        val nameSizePx: Float,
        val levelBaselinePx: Float,
        val levelSizePx: Float,
        val statsBaselinePx: Float,
        val statsSizePx: Float,
        val badgesStartYPx: Float,
        val badgeDotRadiusPx: Float,
        val badgeTextSizePx: Float,
        val badgeRowHeightPx: Float,
        val footerBaselinePx: Float,
        val footerSizePx: Float,
    )

    private const val IMAGE_WIDTH_PX = 1080
    private const val SQUARE_HEIGHT_PX = 1080
    private const val STORY_HEIGHT_PX = 1920
    private const val CENTER_X = IMAGE_WIDTH_PX / 2f
    private const val MAX_TEXT_WIDTH_PX = 920f
    private const val MIN_NAME_SIZE_PX = 40f
    private const val NAME_SHRINK_STEP_PX = 4f
    private const val ELLIPSIS = "…"
    private const val HEAD_LIFT = 0.32f
    private const val HEAD_RADIUS = 0.36f
    private const val BODY_HALF_WIDTH = 0.62f
    private const val BODY_TOP = 0.18f
    private const val BADGE_GAP_PX = 22f
    private const val FOOTER_ALPHA = 170
    private const val BADGE_LABEL_ALPHA = 220
    private const val ALPHA_OPAQUE = 255
}
