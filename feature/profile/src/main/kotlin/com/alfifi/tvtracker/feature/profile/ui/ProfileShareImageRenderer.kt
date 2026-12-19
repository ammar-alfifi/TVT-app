package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder

/**
 * Draws the share card image directly on a 1080px-wide canvas — square or story-tall — with
 * native text measurement, so the exported PNG is born at handing-out resolution instead of
 * being an upscaled screen capture. Arabic shaping and centering are the platform text
 * stack's job (Paint), which is exactly what a messaging app's own renderer would do.
 *
 * The card is the dark cinema poster rival trackers (Letterboxd, Trakt, TV Time) hand out,
 * judged at thumbnail size in a chat: the owner's poster art runs full-bleed across the top
 * (one row on the square, a 2×2 grid on the story) and dissolves into a deep gradient, the
 * avatar straddles that dissolve, then one huge name and one human sentence built from the
 * owner's real counts — nothing else competes with them: no counters, no badges, no zeros.
 * The brand signs the bottom in two lines, lifted clear of the story reply box. A profile
 * with nothing rated yet has no poster band; ghost poster tiles carry the same stack over
 * the gradient. This is an original implementation of
 * that shared shape with no copied code or assets. Rows follow reading order: in RTL the
 * first poster sits at the right edge.
 */
@Suppress("TooManyFunctions", "LargeClass") // one canvas pipeline: each section is one draw step.
internal object ProfileShareImageRenderer {

    fun render(
        name: String,
        sentence: String,
        footer: String,
        brand: String,
        posters: List<Bitmap>,
        avatar: Bitmap?,
        variant: ShareCardVariant,
        rtl: Boolean,
        accent: Int,
    ): Bitmap {
        val layout = layoutFor(variant)
        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH_PX, layout.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        // The light theme's primary is a deep navy that would vanish on the dark card; the
        // avatar ring flips to white whenever the accent is too dark to read against it.
        val highlight = if (isLightColor(accent)) accent else HIGHLIGHT_FALLBACK
        drawBackground(canvas, layout)
        if (posters.isNotEmpty()) {
            drawPosterBand(canvas, paint, posters, layout, rtl)
        }
        val avatarRadius = if (posters.isNotEmpty()) layout.avatarRadiusPx else layout.avatarRadiusNoPostersPx
        val avatarTop = if (posters.isNotEmpty()) {
            layout.bandHeightPx - avatarRadius
        } else {
            startY(layout)
        }
        drawAvatar(canvas, paint, name, avatar, avatarTop, avatarRadius, layout, highlight)
        var y = drawName(canvas, paint, name, avatarTop + avatarRadius * 2 + layout.nameGapPx, layout)
        y = drawSentence(canvas, paint, sentence, y + layout.smallGapPx, layout)
        if (posters.isEmpty()) {
            drawGhostPosters(canvas, paint, y + layout.ghostGapTopPx, layout, rtl)
        }
        drawSignature(canvas, paint, brand, footer, layout)
        return bitmap
    }

    /** With no poster band the stack floats centered between the top pad and the signature. */
    private fun startY(layout: Layout): Float {
        val content = layout.avatarDiameterNoPostersPx + layout.nameGapPx + layout.nameBlockPx +
            layout.smallGapPx + layout.sentenceBlockPx + layout.ghostGapTopPx + layout.ghostTileHeightPx
        val available = layout.heightPx - layout.footerReservePx - layout.topPadPx
        return layout.topPadPx + ((available - content) / 2f).coerceAtLeast(0f)
    }

    private fun drawBackground(canvas: Canvas, layout: Layout) {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                layout.heightPx.toFloat(),
                BACKGROUND_TOP,
                BACKGROUND_BOTTOM,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, IMAGE_WIDTH_PX.toFloat(), layout.heightPx.toFloat(), paint)
    }

    /**
     * The owner's art full-bleed across the top edge — one row on the square, a 2×2 grid on
     * the story — dissolving into the ground so the avatar can straddle the seam. A top
     * scrim keeps the brand legible over bright posters.
     */
    private fun drawPosterBand(
        canvas: Canvas,
        paint: Paint,
        posters: List<Bitmap>,
        layout: Layout,
        rtl: Boolean,
    ) {
        val shown = posters.take(MAX_POSTERS)
        // The 2×2 story grid only when the collage is full; fewer posters keep one proud row.
        val grid = layout.storyGrid && shown.size == MAX_POSTERS
        val columns = if (grid) STORY_GRID_COLUMNS else shown.size
        val rows = if (grid) STORY_GRID_ROWS else 1
        val cellWidth = IMAGE_WIDTH_PX / columns.toFloat()
        val cellHeight = layout.bandHeightPx / rows
        shown.forEachIndexed { index, poster ->
            val row = index / columns
            val column = index % columns
            val x = if (rtl) (columns - 1 - column) * cellWidth else column * cellWidth
            val bounds = RectF(x, row * cellHeight, x + cellWidth, (row + 1) * cellHeight)
            paint.color = AVATAR_PLACEHOLDER_BG
            canvas.drawRect(bounds, paint)
            drawCenterCrop(canvas, paint, poster, bounds)
        }
        val fadePaint = Paint().apply {
            shader = LinearGradient(
                0f,
                layout.bandHeightPx - layout.bandFadePx,
                0f,
                layout.bandHeightPx,
                TRANSPARENT,
                backgroundAt(layout, layout.bandHeightPx),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(
            0f,
            layout.bandHeightPx - layout.bandFadePx,
            IMAGE_WIDTH_PX.toFloat(),
            layout.bandHeightPx,
            fadePaint,
        )
        val scrimPaint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                TOP_SCRIM_HEIGHT_PX,
                SCRIM_COLOR,
                TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, IMAGE_WIDTH_PX.toFloat(), TOP_SCRIM_HEIGHT_PX, scrimPaint)
    }

    /**
     * Empty poster slots under the sentence of a poster-less profile: three quiet tiles with
     * a film glyph each, saying «your posters go here» without printing a single zero.
     */
    private fun drawGhostPosters(canvas: Canvas, paint: Paint, topPx: Float, layout: Layout, rtl: Boolean) {
        val stripWidth = GHOST_COUNT * layout.ghostTileWidthPx + (GHOST_COUNT - 1) * layout.ghostGapPx
        val tileStep = layout.ghostTileWidthPx + layout.ghostGapPx
        val step = if (rtl) -tileStep else tileStep
        var x = if (rtl) CENTER_X + stripWidth / 2f - layout.ghostTileWidthPx else CENTER_X - stripWidth / 2f
        GHOST_ICONS_ORDER.forEachIndexed { index, _ ->
            val bounds = RectF(x, topPx, x + layout.ghostTileWidthPx, topPx + layout.ghostTileHeightPx)
            paint.style = Paint.Style.FILL
            paint.color = TEXT_COLOR
            paint.alpha = GHOST_FILL_ALPHA
            drawRoundRect(canvas, paint, bounds, layout.ghostCornerPx)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = GHOST_STROKE_PX
            paint.alpha = GHOST_STROKE_ALPHA
            drawRoundRect(canvas, paint, bounds, layout.ghostCornerPx)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = GHOST_ICON_STROKE_PX
            paint.alpha = GHOST_GLYPH_ALPHA
            drawGhostIcon(canvas, paint, bounds, index)
            paint.alpha = ALPHA_OPAQUE
            x += step
        }
    }

    /** Three quiet Material-style pictograms (play, screen, film frame) — never emoji. */
    private fun drawGhostIcon(canvas: Canvas, paint: Paint, bounds: RectF, index: Int) {
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val unit = bounds.width() * GHOST_ICON_SCALE
        when (index) {
            0 -> {
                val play = Path().apply {
                    moveTo(cx - unit * 0.30f, cy - unit * 0.40f)
                    lineTo(cx + unit * 0.36f, cy)
                    lineTo(cx - unit * 0.30f, cy + unit * 0.40f)
                    close()
                }
                canvas.drawPath(play, paint)
            }
            1 -> {
                val screen = RectF(cx - unit * 0.46f, cy - unit * 0.32f, cx + unit * 0.46f, cy + unit * 0.24f)
                drawRoundRect(canvas, paint, screen, unit * 0.10f)
                canvas.drawLine(cx - unit * 0.20f, cy + unit * 0.42f, cx + unit * 0.20f, cy + unit * 0.42f, paint)
            }
            else -> {
                val frame = RectF(cx - unit * 0.44f, cy - unit * 0.36f, cx + unit * 0.44f, cy + unit * 0.36f)
                drawRoundRect(canvas, paint, frame, unit * 0.08f)
                canvas.drawLine(cx, frame.top, cx, frame.bottom, paint)
                canvas.drawLine(frame.left, cy, frame.right, cy, paint)
            }
        }
    }

    private fun drawAvatar(
        canvas: Canvas,
        paint: Paint,
        name: String,
        avatar: Bitmap?,
        topPx: Float,
        radius: Float,
        layout: Layout,
        highlight: Int,
    ) {
        val centerY = topPx + radius
        // A ground-colored halo seats the avatar on the poster dissolve like a cut-out sticker.
        paint.color = backgroundAt(layout, centerY)
        canvas.drawCircle(CENTER_X, centerY, radius + layout.avatarHaloPx, paint)
        val bounds = RectF(CENTER_X - radius, topPx, CENTER_X + radius, topPx + radius * 2)
        paint.color = AVATAR_PLACEHOLDER_BG
        canvas.drawCircle(CENTER_X, centerY, radius, paint)
        if (avatar != null) {
            drawCenterCrop(canvas, paint, avatar, bounds)
        } else {
            paint.color = TEXT_COLOR
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            paint.textSize = radius * INITIAL_TEXT_SCALE
            val metrics = paint.fontMetrics
            val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(name.firstCodePointOrPlaceholder(), CENTER_X, baseline, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = AVATAR_RING_WIDTH_PX
        paint.color = highlight
        canvas.drawCircle(CENTER_X, centerY, radius, paint)
        paint.style = Paint.Style.FILL
    }

    /** The name under the avatar: shrunk and ellipsized to the card width, never overflowing. */
    private fun drawName(
        canvas: Canvas,
        paint: Paint,
        name: String,
        topPx: Float,
        layout: Layout,
    ): Float {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.color = TEXT_COLOR
        val baseline = topPx + layout.nameSizePx
        drawFittedText(canvas, paint, name, layout.nameSizePx, baseline, MAX_TEXT_WIDTH_PX)
        return baseline + layout.nameSizePx * DESCENDER_FRACTION
    }

    /** The one human sentence under the name: what this profile actually did, in words. */
    private fun drawSentence(
        canvas: Canvas,
        paint: Paint,
        sentence: String,
        topPx: Float,
        layout: Layout,
    ): Float {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val baseline = topPx + layout.sentenceSizePx
        drawFittedText(
            canvas,
            paint,
            sentence,
            layout.sentenceSizePx,
            baseline,
            MAX_TEXT_WIDTH_PX,
            color = SENTENCE_COLOR,
        )
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        return baseline + layout.sentenceSizePx * DESCENDER_FRACTION
    }

    /** The brand signature at the foot: wordmark over its web home, clear of the story reply box. */
    private fun drawSignature(canvas: Canvas, paint: Paint, brand: String, footer: String, layout: Layout) {
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.letterSpacing = if (hasArabic(brand)) 0f else BRAND_LETTER_SPACING
        paint.color = TEXT_COLOR
        paint.alpha = BRAND_ALPHA
        paint.textSize = layout.footerBrandSizePx
        val urlBaseline = layout.heightPx - layout.footerBottomPadPx
        val brandBaseline = urlBaseline - layout.footerUrlSizePx - FOOTER_LINE_GAP_PX
        canvas.drawText(brand, CENTER_X, brandBaseline, paint)
        paint.letterSpacing = 0f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.color = MUTED_COLOR
        paint.alpha = ALPHA_OPAQUE
        paint.textSize = layout.footerUrlSizePx
        canvas.drawText(footer, CENTER_X, urlBaseline, paint)
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    /** Draws a bitmap center-cropped into [bounds], always clipped to it (oval for avatars). */
    private fun drawCenterCrop(canvas: Canvas, paint: Paint, bitmap: Bitmap, bounds: RectF) {
        canvas.save()
        if (bounds.width() == bounds.height()) {
            val clip = Path().apply { addOval(bounds, Path.Direction.CW) }
            canvas.clipPath(clip)
        } else {
            canvas.clipRect(bounds)
        }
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
        baselinePx: Float,
        maxWidthPx: Float,
        centerXPx: Float = CENTER_X,
        color: Int? = null,
    ) {
        if (color != null) paint.color = color
        var size = targetSizePx
        paint.textSize = size
        while (size > MIN_TEXT_SIZE_PX && paint.measureText(text) > maxWidthPx) {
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

    private fun layoutFor(variant: ShareCardVariant): Layout = when (variant) {
        ShareCardVariant.SQUARE -> squareLayout()
        ShareCardVariant.STORY -> storyLayout()
    }

    private fun squareLayout(): Layout =
        Layout(
            heightPx = SQUARE_HEIGHT_PX,
            topPadPx = 110f,
            bandHeightPx = 500f,
            bandFadePx = 220f,
            storyGrid = false,
            avatarRadiusPx = 88f,
            avatarRadiusNoPostersPx = 100f,
            avatarHaloPx = 10f,
            nameGapPx = 26f,
            nameSizePx = 92f,
            smallGapPx = 22f,
            sentenceSizePx = 48f,
            ghostTileWidthPx = 170f,
            ghostTileHeightPx = 255f,
            ghostGapPx = 24f,
            ghostGapTopPx = 40f,
            ghostCornerPx = 18f,
            footerBrandSizePx = 40f,
            footerUrlSizePx = 28f,
            footerBottomPadPx = 48f,
        )

    private fun storyLayout(): Layout =
        Layout(
            heightPx = STORY_HEIGHT_PX,
            topPadPx = 210f,
            bandHeightPx = 1050f,
            bandFadePx = 340f,
            storyGrid = true,
            avatarRadiusPx = 112f,
            avatarRadiusNoPostersPx = 132f,
            avatarHaloPx = 12f,
            nameGapPx = 34f,
            nameSizePx = 118f,
            smallGapPx = 28f,
            sentenceSizePx = 56f,
            ghostTileWidthPx = 220f,
            ghostTileHeightPx = 330f,
            ghostGapPx = 28f,
            ghostGapTopPx = 52f,
            ghostCornerPx = 22f,
            footerBrandSizePx = 48f,
            footerUrlSizePx = 32f,
            // The story reply box owns the bottom ~13%; the signature sits above it.
            footerBottomPadPx = 290f,
        )

    private data class Layout(
        val heightPx: Int,
        val topPadPx: Float,
        val bandHeightPx: Float,
        val bandFadePx: Float,
        val storyGrid: Boolean,
        val avatarRadiusPx: Float,
        val avatarRadiusNoPostersPx: Float,
        val avatarHaloPx: Float,
        val nameGapPx: Float,
        val nameSizePx: Float,
        val smallGapPx: Float,
        val sentenceSizePx: Float,
        val ghostTileWidthPx: Float,
        val ghostTileHeightPx: Float,
        val ghostGapPx: Float,
        val ghostGapTopPx: Float,
        val ghostCornerPx: Float,
        val footerBrandSizePx: Float,
        val footerUrlSizePx: Float,
        val footerBottomPadPx: Float,
    ) {
        val avatarDiameterNoPostersPx: Float get() = avatarRadiusNoPostersPx * 2
        val nameBlockPx: Float get() = nameSizePx * NAME_BLOCK_SCALE
        val sentenceBlockPx: Float get() = sentenceSizePx * NAME_BLOCK_SCALE
        val footerReservePx: Float
            get() = footerBottomPadPx + footerUrlSizePx + FOOTER_LINE_GAP_PX + footerBrandSizePx
    }

    private fun backgroundAt(layout: Layout, yPx: Float): Int {
        val fraction = (yPx / layout.heightPx).coerceIn(0f, 1f)
        return lerpColor(BACKGROUND_TOP, BACKGROUND_BOTTOM, fraction)
    }

    private fun lerpColor(from: Int, to: Int, fraction: Float): Int {
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * fraction).toInt()
        }
        val alpha = channel(24)
        val red = channel(16)
        val green = channel(8)
        val blue = channel(0)
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun hasArabic(text: String): Boolean =
        text.any { char -> char.code in ARABIC_BLOCK_START..ARABIC_BLOCK_END }

    /** WCAG-style relative luminance: the light theme's navy primary must not blend in. */
    private fun isLightColor(color: Int): Boolean {
        fun linear(shift: Int): Double {
            val channel = ((color shr shift) and 0xFF) / 255.0
            return if (channel <= 0.03928) channel / 12.92 else Math.pow((channel + 0.055) / 1.055, 2.4)
        }
        val luminance = 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
        return luminance > LIGHT_LUMINANCE_THRESHOLD
    }

    private const val IMAGE_WIDTH_PX = 1080
    private const val SQUARE_HEIGHT_PX = 1080
    private const val STORY_HEIGHT_PX = 1920
    private const val CENTER_X = IMAGE_WIDTH_PX / 2f
    private const val MAX_TEXT_WIDTH_PX = 920f
    private const val MAX_POSTERS = 4
    private const val STORY_GRID_COLUMNS = 2
    private const val STORY_GRID_ROWS = 2
    private const val GHOST_COUNT = 3
    private const val MIN_TEXT_SIZE_PX = 26f
    private const val NAME_SHRINK_STEP_PX = 4f
    private const val ELLIPSIS = "…"
    private const val TOP_SCRIM_HEIGHT_PX = 140f

    // The exported card is always this dark cinema ground, whatever the app theme is doing.
    private const val BACKGROUND_TOP = 0xFF1B2334.toInt()
    private const val BACKGROUND_BOTTOM = 0xFF0C0F16.toInt()
    private const val TEXT_COLOR = 0xFFF7F9FC.toInt()
    private const val MUTED_COLOR = 0xFFA8B2C2.toInt()
    private const val SENTENCE_COLOR = 0xFFE8EDF4.toInt()
    private const val AVATAR_PLACEHOLDER_BG = 0xFF2A3347.toInt()
    private const val HIGHLIGHT_FALLBACK = 0xFFF7F9FC.toInt()
    private const val SCRIM_COLOR = 0xB3000000.toInt()
    private const val TRANSPARENT = 0x00000000

    private val GHOST_ICONS_ORDER = listOf(0, 1, 2)

    private const val ALPHA_OPAQUE = 255
    private const val BRAND_ALPHA = 240
    private const val GHOST_FILL_ALPHA = 14
    private const val GHOST_STROKE_ALPHA = 52
    private const val GHOST_GLYPH_ALPHA = 190
    private const val AVATAR_RING_WIDTH_PX = 5f
    private const val GHOST_STROKE_PX = 3f
    private const val FOOTER_LINE_GAP_PX = 14f
    private const val INITIAL_TEXT_SCALE = 1.05f
    private const val GHOST_ICON_SCALE = 0.46f
    private const val GHOST_ICON_STROKE_PX = 5f
    private const val DESCENDER_FRACTION = 0.22f
    private const val NAME_BLOCK_SCALE = 1.22f
    private const val BRAND_LETTER_SPACING = 0.18f
    private const val LIGHT_LUMINANCE_THRESHOLD = 0.32
    private const val ARABIC_BLOCK_START = 0x0600
    private const val ARABIC_BLOCK_END = 0x06FF
}
