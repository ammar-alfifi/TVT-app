package com.alfifi.tvtracker.feature.library.ui

import java.text.Collator
import java.util.Locale

/**
 * The one Arabic collator of the lists feature.
 *
 * «أ» and «ا» are one letter to a reader, so a name order never splits a word across two places.
 * It is created once: a collator is a table of rules, not a value, and building one per comparison
 * made every sort of a list allocate a fresh rule table.
 */
internal val arabicCollator: Collator by lazy {
    Collator.getInstance(Locale.forLanguageTag("ar")).apply {
        strength = Collator.PRIMARY
    }
}
