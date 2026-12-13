package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder

/** Theme colors the share image is drawn with, resolved from the app theme by the caller. */
internal data class ShareImagePalette(
    val background: Int,
    val onBackground: Int,
    val primary: Int,
    val onPrimary: Int,
    val avatarBackground: Int,
    val avatarForeground: Int,
    val tileBackground: Int,
)

/** One badge highlight as the image draws it: its localized name and tier color. */
internal data class ShareBadgeLabel(
    val label: String,
    val color: Int,
)

/** One competitor-style stat tile: the big number over its small caption. */
internal data class ShareStatTile(
    val value: String,
    val label: String,
)

/**
 * Draws the share card image directly on a 1080px-wide canvas — square or story-tall — with
 * native text measurement, so the exported PNG is born at handing-out resolution instead of
 * being an upscaled screen capture. Arabic shaping and centering are the platform text
 * stack's job (Paint), which is exactly what a messaging app's own renderer would do.
 *
 * The layout follows the shape rival trackers (Trakt, Letterboxd, Simkl) hand out: a strip of
 * the owner's own poster art across the top, then the identity (real avatar or its initial),
 * the level as a pill, and the lifetime counters as boxed tiles — the media itself and the
 * numbers carry the card, not a decorative silhouette. This is an original implementation of
 * that shared shape with no copied code or assets, the same stance as the profile screen.
 * An owner with nothing rated yet simply has no strip; the identity and tiles still fill the
 * card, centered over the footer. Rows are laid out in reading order: in an RTL locale the
 * first tile/poster/badge sits at the right edge and badge labels trail their dot.
 */
@Suppress("TooManyFunctions") // one canvas pipeline: each section of the card is one draw step.
internal object ProfileShareImageRenderer {

    fun render(
        name: String,
        levelLine: String,
        stats: List<ShareStatTile>,
        footer: String,
        badges: List<ShareBadgeLabel>,
        posters: List<Bitmap>,
        avatar: Bitmap?,
        variant: ShareCardVariant,
        palette: ShareImagePalette,
        rtl: Boolean = false,
    ): Bitmap {
        val layout = layoutFor(variant)
        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH_PX, layout.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawColor(palette.background)
        val badgeRows = badgeRows(paint, badges, layout)
        var y = startY(layout, posters.isNotEmpty(), badgeRows.size, stats.isNotEmpty())
        if (posters.isNotEmpty()) {
            y = drawPosters(canvas, paint, posters, y, layout, palette, rtl) + layout.sectionGapPx
        }
        y = drawAvatar(canvas, paint, name, avatar, y, layout, palette) + layout.sectionGapPx
        y = drawName(canvas, paint, name, y, layout, palette) + layout.smallGapPx
        y = drawLevelPill(canvas, paint, levelLine, y, layout, palette)
        if (badgeRows.isNotEmpty()) {
            y = drawBadgeRows(canvas, paint, badgeRows, y + layout.sectionGapPx, layout, palette, rtl)
        }
        if (stats.isNotEmpty()) {
            drawStatTiles(canvas, paint, stats, y + layout.sectionGapPx, layout, palette, rtl)
        }
        drawFooter(canvas, paint, footer, layout, palette)
        return bitmap
    }

    /** Where the flow starts so it sits centered between the top pad and the pinned footer. */
    private fun startY(layout: Layout, hasPosters: Boolean, badgeRowCount: Int, hasStats: Boolean): Float {
        var content = layout.avatarDiameterPx + layout.nameBlockPx + layout.pillHeightPx
        if (hasPosters) content += layout.posterCellHeightPx + layout.sectionGapPx
        content += layout.sectionGapPx // avatar to name
        content += layout.smallGapPx // name to pill
        if (badgeRowCount > 0) {
            content += layout.sectionGapPx + layout.badgeTextSizePx + badgeRowCount * layout.badgeRowHeightPx
        }
        if (hasStats) content += layout.sectionGapPx + layout.statTileHeightPx
        val available = layout.heightPx - layout.footerReservePx - layout.topPadPx
        return layout.topPadPx + ((available - content) / 2f).coerceAtLeast(0f)
    }

    private fun drawPosters(
        canvas: Canvas,
        paint: Paint,
        posters: List<Bitmap>,
        topPx: Float,
        layout: Layout,
        palette: ShareImagePalette,
        rtl: Boolean,
    ): Float {
        val shown = posters.take(MAX_POSTERS)
        val stripWidth = shown.size * layout.posterCellWidthPx + (shown.size - 1) * layout.posterGapPx
        val cellStep = layout.posterCellWidthPx + layout.posterGapPx
        val step = if (rtl) -cellStep else cellStep
        var x = if (rtl) CENTER_X + stripWidth / 2f - layout.posterCellWidthPx else CENTER_X - stripWidth / 2f
        shown.forEach { poster ->
            val bounds = RectF(x, topPx, x + layout.posterCellWidthPx, topPx + layout.posterCellHeightPx)
            paint.color = palette.tileBackground
            drawRoundRect(canvas, paint, bounds, layout.posterCornerPx)
            drawCenterCrop(canvas, paint, poster, bounds, layout.posterCornerPx)
            x += step
        }
        return topPx + layout.posterCellHeightPx
    }

    private fun drawAvatar(
        canvas: Canvas,
        paint: Paint,
        name: String,
        avatar: Bitmap?,
        topPx: Float,
        layout: Layout,
        palette: ShareImagePalette,
    ): Float {
        val radius = layout.avatarRadiusPx
        val centerY = topPx + radius
        val bounds = RectF(CENTER_X - radius, topPx, CENTER_X + radius, topPx + radius * 2)
        paint.color = palette.avatarBackground
        canvas.drawCircle(CENTER_X, centerY, radius, paint)
        if (avatar != null) {
            drawCenterCrop(canvas, paint, avatar, bounds, cornerRadius = radius)
        } else {
            paint.color = palette.avatarForeground
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            paint.textSize = radius * INITIAL_TEXT_SCALE
            val metrics = paint.fontMetrics
            val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(name.firstCodePointOrPlaceholder(), CENTER_X, baseline, paint)
        }
        // The app's own avatar ring (ProfileIdentityHeader), at export scale.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = AVATAR_RING_WIDTH_PX
        paint.color = palette.primary
        canvas.drawCircle(CENTER_X, centerY, radius, paint)
        paint.style = Paint.Style.FILL
        return topPx + radius * 2
    }

    /** The name under the avatar: shrunk and ellipsized to the card width, never overflowing. */
    private fun drawName(
        canvas: Canvas,
        paint: Paint,
        name: String,
        topPx: Float,
        layout: Layout,
        palette: ShareImagePalette,
    ): Float {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val baseline = topPx + layout.nameSizePx
        drawFittedText(canvas, paint, name, layout.nameSizePx, palette.onBackground, baseline, MAX_TEXT_WIDTH_PX)
        return baseline + layout.nameSizePx * DESCENDER_FRACTION
    }

    /** The level line as a filled pill under the name — the rival cards' level chip, at scale. */
    private fun drawLevelPill(
        canvas: Canvas,
        paint: Paint,
        levelLine: String,
        topPx: Float,
        layout: Layout,
        palette: ShareImagePalette,
    ): Float {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        var textSize = layout.levelSizePx
        paint.textSize = textSize
        val maxTextWidth = MAX_TEXT_WIDTH_PX - layout.pillPaddingPx * 2
        while (textSize > MIN_BADGE_TEXT_SIZE_PX && paint.measureText(levelLine) > maxTextWidth) {
            textSize -= NAME_SHRINK_STEP_PX
            paint.textSize = textSize
        }
        val fitted = ellipsize(paint, levelLine, maxTextWidth)
        val textWidth = paint.measureText(fitted)
        val pillWidth = textWidth + layout.pillPaddingPx * 2
        val bounds = RectF(
            CENTER_X - pillWidth / 2f,
            topPx,
            CENTER_X + pillWidth / 2f,
            topPx + layout.pillHeightPx,
        )
        paint.color = palette.primary
        drawRoundRect(canvas, paint, bounds, layout.pillHeightPx / 2f)
        paint.color = palette.onPrimary
        val metrics = paint.fontMetrics
        val baseline = topPx + layout.pillHeightPx / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(fitted, CENTER_X, baseline, paint)
        return topPx + layout.pillHeightPx
    }

    /** The lifetime counters as equal boxed tiles: big value over a small caption, Trakt-style. */
    private fun drawStatTiles(
        canvas: Canvas,
        paint: Paint,
        stats: List<ShareStatTile>,
        topPx: Float,
        layout: Layout,
        palette: ShareImagePalette,
        rtl: Boolean,
    ) {
        val tileWidth = (MAX_TEXT_WIDTH_PX - (stats.size - 1) * layout.statTileGapPx) / stats.size
        val step = if (rtl) -(tileWidth + layout.statTileGapPx) else tileWidth + layout.statTileGapPx
        var x = if (rtl) CENTER_X + MAX_TEXT_WIDTH_PX / 2f - tileWidth else CENTER_X - MAX_TEXT_WIDTH_PX / 2f
        stats.forEach { stat ->
            val bounds = RectF(x, topPx, x + tileWidth, topPx + layout.statTileHeightPx)
            paint.color = palette.tileBackground
            drawRoundRect(canvas, paint, bounds, layout.statTileCornerPx)
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val valueBaseline = topPx + layout.statTileHeightPx * STAT_VALUE_BASELINE_FRACTION
            drawFittedText(
                canvas = canvas,
                paint = paint,
                text = stat.value,
                targetSizePx = layout.statValueSizePx,
                color = palette.onBackground,
                baselinePx = valueBaseline,
                maxWidthPx = tileWidth - layout.statTilePaddingPx * 2,
                centerXPx = x + tileWidth / 2f,
            )
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            paint.color = palette.onBackground
            paint.alpha = LABEL_ALPHA
            paint.textSize = layout.statLabelSizePx
            val label = ellipsize(paint, stat.label, tileWidth - layout.statTilePaddingPx * 2)
            val labelBaseline = valueBaseline + layout.statLabelSizePx * LABEL_BASELINE_GAP
            canvas.drawText(label, x + tileWidth / 2f, labelBaseline, paint)
            paint.alpha = ALPHA_OPAQUE
            x += step
        }
    }

    private fun drawFooter(canvas: Canvas, paint: Paint, footer: String, layout: Layout, palette: ShareImagePalette) {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.color = palette.onBackground
        paint.alpha = FOOTER_ALPHA
        paint.textSize = layout.footerSizePx
        canvas.drawText(footer, CENTER_X, layout.heightPx - layout.footerBottomPadPx, paint)
        paint.alpha = ALPHA_OPAQUE
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    /** Draws a bitmap center-cropped into [bounds], clipped to a rounded rect (or oval). */
    private fun drawCenterCrop(
        canvas: Canvas,
        paint: Paint,
        bitmap: Bitmap,
        bounds: RectF,
        cornerRadius: Float,
    ) {
        canvas.save()
        val clip = Path()
        if (cornerRadius >= bounds.width() / 2f) {
            clip.addOval(bounds, Path.Direction.CW)
        } else {
            clip.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(clip)
        val scale = maxOf(bounds.width() / bitmap.width, bounds.height() / bitmap.height)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(
                bounds.left - (bitmap.width * scale - bounds.width()) / 2f,
                bounds.top - (bitmap.height * scale - bounds.height()) / 2f,
            )
        }
        paint.isFilterBitmap = true
        canvas.drawBitmap(bitmap, matrix, paint)
        paint.isFilterBitmap = false
        canvas.restore()
    }

    private fun drawRoundRect(canvas: Canvas, paint: Paint, bounds: RectF, cornerRadius: Float) {
        val path = Path().apply { addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW) }
        canvas.drawPath(path, paint)
    }

    /** Shrinks the text to fit [maxWidthPx], then ellipsizes — a label never overflows its box. */
    private fun drawFittedText(
        canvas: Canvas,
        paint: Paint,
        text: String,
        targetSizePx: Float,
        color: Int,
        baselinePx: Float,
        maxWidthPx: Float,
        centerXPx: Float = CENTER_X,
    ) {
        paint.color = color
        var size = targetSizePx
        paint.textSize = size
        while (size > MIN_NAME_SIZE_PX && paint.measureText(text) > maxWidthPx) {
            size -= NAME_SHRINK_STEP_PX
            paint.textSize = size
        }
        val fitted = if (paint.measureText(text) > maxWidthPx) ellipsize(paint, text, maxWidthPx) else text
        canvas.drawText(fitted, centerXPx, baselinePx, paint)
    }

    private fun ellipsize(paint: Paint, text: String, maxWidthPx: Float): String {
        if (paint.measureText(text) <= maxWidthPx) return text
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ELLIPSIS) > maxWidthPx) {
            end--
        }
        return text.substring(0, end) + ELLIPSIS
    }

    /** Measures and packs the badge rows once; drawing and centering share the same packing. */
    private fun badgeRows(
        paint: Paint,
        badges: List<ShareBadgeLabel>,
        layout: Layout,
    ): List<List<Pair<ShareBadgeLabel, Float>>> {
        if (badges.isEmpty()) return emptyList()
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.textSize = layout.badgeTextSizePx
        paint.textAlign = Paint.Align.LEFT
        val measured = badges.map { badge -> badge to paint.measureText(badge.label) }
        val rows = packRows(measured, layout)
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        return rows
    }

    private fun drawBadgeRows(
        canvas: Canvas,
        paint: Paint,
        rows: List<List<Pair<ShareBadgeLabel, Float>>>,
        topPx: Float,
        layout: Layout,
        palette: ShareImagePalette,
        rtl: Boolean,
    ): Float {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.textSize = layout.badgeTextSizePx
        rows.forEachIndexed { rowIndex, row ->
            val centerY = topPx + layout.badgeTextSizePx + rowIndex * layout.badgeRowHeightPx
            if (rtl) {
                drawBadgeRowRtl(canvas, paint, row, centerY, layout, palette)
            } else {
                drawBadgeRowLtr(canvas, paint, row, centerY, layout, palette)
            }
        }
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        return topPx + layout.badgeTextSizePx + rows.size * layout.badgeRowHeightPx
    }

    private fun drawBadgeRowLtr(
        canvas: Canvas,
        paint: Paint,
        row: List<Pair<ShareBadgeLabel, Float>>,
        centerY: Float,
        layout: Layout,
        palette: ShareImagePalette,
    ) {
        paint.textAlign = Paint.Align.LEFT
        val rowWidth = rowWidth(row, layout)
        var x = CENTER_X - rowWidth / 2f
        row.forEach { (badge, labelWidth) ->
            paint.color = badge.color
            canvas.drawCircle(x + layout.badgeDotRadiusPx, centerY, layout.badgeDotRadiusPx, paint)
            drawBadgeLabel(canvas, paint, badge.label, x + layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX, centerY, palette)
            x += layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX + labelWidth + BADGE_GAP_PX
        }
    }

    /** Mirror reading order: the first badge starts at the right and its label trails the dot. */
    private fun drawBadgeRowRtl(
        canvas: Canvas,
        paint: Paint,
        row: List<Pair<ShareBadgeLabel, Float>>,
        centerY: Float,
        layout: Layout,
        palette: ShareImagePalette,
    ) {
        paint.textAlign = Paint.Align.RIGHT
        var rightX = CENTER_X + rowWidth(row, layout) / 2f
        row.forEach { (badge, labelWidth) ->
            paint.color = badge.color
            canvas.drawCircle(rightX - layout.badgeDotRadiusPx, centerY, layout.badgeDotRadiusPx, paint)
            val textEndX = rightX - layout.badgeDotRadiusPx * 2 - BADGE_GAP_PX
            drawBadgeLabel(canvas, paint, badge.label, textEndX, centerY, palette)
            rightX = textEndX - labelWidth - BADGE_GAP_PX
        }
    }

    private fun rowWidth(row: List<Pair<ShareBadgeLabel, Float>>, layout: Layout): Float =
        row.fold(0f) { total, (_, labelWidth) ->
            total + layout.badgeDotRadiusPx * 2 + BADGE_GAP_PX + labelWidth
        } - BADGE_GAP_PX

    private fun drawBadgeLabel(
        canvas: Canvas,
        paint: Paint,
        label: String,
        xPx: Float,
        centerY: Float,
        palette: ShareImagePalette,
    ) {
        paint.color = palette.onBackground
        paint.alpha = BADGE_LABEL_ALPHA
        val metrics = paint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(label, xPx, baseline, paint)
        paint.alpha = ALPHA_OPAQUE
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
            topPadPx = 40f,
            posterCellWidthPx = 184f,
            posterCellHeightPx = 276f,
            posterGapPx = 20f,
            posterCornerPx = 18f,
            sectionGapPx = 30f,
            smallGapPx = 14f,
            avatarRadiusPx = 60f,
            nameSizePx = 60f,
            levelSizePx = 34f,
            pillHeightPx = 56f,
            pillPaddingPx = 36f,
            statTileHeightPx = 134f,
            statTileGapPx = 20f,
            statTileCornerPx = 24f,
            statTilePaddingPx = 16f,
            statValueSizePx = 58f,
            statLabelSizePx = 32f,
            badgeDotRadiusPx = 22f,
            badgeTextSizePx = 34f,
            badgeRowHeightPx = 72f,
            footerSizePx = 32f,
            footerBottomPadPx = 52f,
        )
        ShareCardVariant.STORY -> Layout(
            heightPx = STORY_HEIGHT_PX,
            topPadPx = 72f,
            posterCellWidthPx = 235f,
            posterCellHeightPx = 352f,
            posterGapPx = 24f,
            posterCornerPx = 22f,
            sectionGapPx = 48f,
            smallGapPx = 22f,
            avatarRadiusPx = 84f,
            nameSizePx = 78f,
            levelSizePx = 40f,
            pillHeightPx = 68f,
            pillPaddingPx = 44f,
            statTileHeightPx = 168f,
            statTileGapPx = 24f,
            statTileCornerPx = 28f,
            statTilePaddingPx = 20f,
            statValueSizePx = 72f,
            statLabelSizePx = 38f,
            badgeDotRadiusPx = 26f,
            badgeTextSizePx = 40f,
            badgeRowHeightPx = 92f,
            footerSizePx = 38f,
            footerBottomPadPx = 84f,
        )
    }

    private data class Layout(
        val heightPx: Int,
        val topPadPx: Float,
        val posterCellWidthPx: Float,
        val posterCellHeightPx: Float,
        val posterGapPx: Float,
        val posterCornerPx: Float,
        val sectionGapPx: Float,
        val smallGapPx: Float,
        val avatarRadiusPx: Float,
        val nameSizePx: Float,
        val levelSizePx: Float,
        val pillHeightPx: Float,
        val pillPaddingPx: Float,
        val statTileHeightPx: Float,
        val statTileGapPx: Float,
        val statTileCornerPx: Float,
        val statTilePaddingPx: Float,
        val statValueSizePx: Float,
        val statLabelSizePx: Float,
        val badgeDotRadiusPx: Float,
        val badgeTextSizePx: Float,
        val badgeRowHeightPx: Float,
        val footerSizePx: Float,
        val footerBottomPadPx: Float,
    ) {
        val avatarDiameterPx: Float get() = avatarRadiusPx * 2
        val nameBlockPx: Float get() = nameSizePx * NAME_BLOCK_SCALE
        val footerReservePx: Float get() = footerBottomPadPx + footerSizePx
    }

    private const val IMAGE_WIDTH_PX = 1080
    private const val SQUARE_HEIGHT_PX = 1080
    private const val STORY_HEIGHT_PX = 1920
    private const val CENTER_X = IMAGE_WIDTH_PX / 2f
    private const val MAX_TEXT_WIDTH_PX = 920f
    private const val MAX_POSTERS = 4
    private const val MIN_NAME_SIZE_PX = 40f
    private const val MIN_BADGE_TEXT_SIZE_PX = 26f
    private const val NAME_SHRINK_STEP_PX = 4f
    private const val ELLIPSIS = "…"
    private const val BADGE_GAP_PX = 22f
    private const val FOOTER_ALPHA = 170
    private const val BADGE_LABEL_ALPHA = 220
    private const val LABEL_ALPHA = 200
    private const val ALPHA_OPAQUE = 255
    private const val AVATAR_RING_WIDTH_PX = 6f
    private const val INITIAL_TEXT_SCALE = 1.15f
    private const val DESCENDER_FRACTION = 0.22f
    private const val NAME_BLOCK_SCALE = 1.22f
    private const val STAT_VALUE_BASELINE_FRACTION = 0.52f
    private const val LABEL_BASELINE_GAP = 1.35f
}
