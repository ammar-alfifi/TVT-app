package com.alfifi.tvtracker.core.domain.format

import java.text.Collator
import java.util.Locale

/**
 * The one Arabic collator of the app.
 *
 * «أ» and «ا» are one letter to a reader, so a name order never splits a word across two places.
 * Created once: a collator is a table of rules, not a value, and building one per comparison made
 * every sort allocate a fresh rule table.
 *
 * It lives in the domain because two readers must agree on it: the list screens sort rows in
 * memory, and a smart list's refresh sorts its materialised rows with this very comparator — if
 * they disagreed, the same titles would read in two different orders.
 */
val arabicCollator: Collator by lazy {
    Collator.getInstance(Locale.forLanguageTag("ar")).apply {
        strength = Collator.PRIMARY
    }
}
