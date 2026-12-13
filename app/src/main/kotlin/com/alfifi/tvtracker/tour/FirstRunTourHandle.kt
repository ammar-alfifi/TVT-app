package com.alfifi.tvtracker.tour

import ly.com.tahaben.showcase_layout_compose.model.ShowcaseMsgScope

/**
 * The [ShowcaseMsgScope] of the card currently on screen, so code outside the overlay (the shell's
 * back handler) can end the tour through `skip()` — the layout itself never handles Back.
 */
internal class FirstRunTourHandle {
    var scope: ShowcaseMsgScope? = null
}
