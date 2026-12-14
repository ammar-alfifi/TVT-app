package com.alfifi.tvtracker.core.ui.theme

import androidx.compose.ui.unit.dp

/**
 * The app's one spacing scale: 4 / 8 / 12 / 16 / 24 / 32.
 *
 * The names are sizes, not slots, on purpose: the same 16dp is the screen's side padding on one
 * screen and a card's inner padding on another, and a semantic name would either lie or multiply
 * into `CardPadding`/`SheetPadding`/`ScreenPadding` aliases that all mean 16dp. Pick the smallest
 * step that expresses the relationship, and see `docs/DESIGN_SYSTEM.md` for the guidance.
 *
 * Enforced: `DesignTokensTest` fails the build when a spacing position above uses one of these six
 * values as a raw literal instead of the token.
 */
object TvSpacing {
    /** Inside one glyph group: icon to its label, a badge to its edge. */
    val xxs = 4.dp

    /** Between siblings: chips in a row, a poster and its caption. */
    val xs = 8.dp

    /** Between blocks that belong to the same section. */
    val sm = 12.dp

    /** The screen's side padding, a card's inner padding, the gap under a section title. */
    val md = 16.dp

    /** Between one section and the next, and the bottom inset that clears the navigation bar. */
    val lg = 24.dp

    /** The outer rhythm: the first block under a top bar, the last one above a FAB. */
    val xl = 32.dp

    /** Smallest interactive target that stays comfortably tappable (48dp a11y floor). */
    val touchTarget = 48.dp

    /**
     * Bottom content inset for a screen that has a floating action button: the last row must be able
     * to scroll fully above the button, otherwise its own actions sit under it.
     */
    val FabClearance = 96.dp
}
