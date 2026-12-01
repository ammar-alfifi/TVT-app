package com.alfifi.tvtracker.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The colours the product owns outside the Material roles: badge tiers and the ratings matrix.
 *
 * They live here and not in the screens because they are a promise, not a preference:
 *
 * - **Badge tiers** are the web's `TIER_COLORS` verbatim. A badge is the same metal on the web and
 *   in the app, and a profile backed up in one and restored in the other must not change colour.
 * - **Rating bands** are the reference app's seven vivid solids, from «رديء» to «تحفة». They are
 *   deliberately outside the palette: the matrix is a chart, and a chart that follows the theme
 *   stops comparing bands at a glance.
 *
 * Exported share images are the third exception: they are fixed-colour PNGs by design (a shared
 * card must not look different from the person who shared it), and their palette stays next to the
 * painter as `MediaShareChart`/`MediaShareDialog` constants.
 */
object MediaPalette {

    /** A rating band's solid fill and the text colour that reads on top of it. */
    data class Band(val fill: Color, val content: Color)

    // Badge tiers — the web's TIER_COLORS.
    val badgeBronze = Color(0xFFCD7F32)
    val badgeSilver = Color(0xFFC0C0C0)
    val badgeGold = Color(0xFFFFD700)
    val badgePlatinum = Color(0xFFE5E4E2)

    // Rating bands, low to high.
    val bandPoor = Band(fill = Color(0xFF7C4DFF), content = Color.White)
    val bandWeak = Band(fill = Color(0xFFEF5350), content = Color.White)
    val bandFair = Band(fill = Color(0xFFF5A524), content = Color(0xFF1A1A1A))
    val bandGood = Band(fill = Color(0xFFF2C94C), content = Color(0xFF1A1A1A))
    val bandGreat = Band(fill = Color(0xFF2FA84F), content = Color(0xFF10240F))
    val bandExcellent = Band(fill = Color(0xFF127A3E), content = Color.White)
    val bandMasterpiece = Band(fill = Color(0xFF29B6F6), content = Color.White)
}
