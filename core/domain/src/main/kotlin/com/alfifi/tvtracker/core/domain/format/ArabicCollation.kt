package com.alfifi.tvtracker.core.domain.format

import java.text.Collator
import java.util.Locale

/**
 * The one Arabic collator of the app.
 *
 * «أ» and «ا» are one letter to a reader, so a name order never splits a word across two places.
 * A collator is a table of rules, not a value, and building one per comparison made every sort
 * allocate a fresh rule table — but `java.text.Collator` is explicitly not thread-safe, and the
 * same comparator serves background smart-list sorts and main-thread list screens, so the shared
 * instance is one collator *per thread*, created once each.
 *
 * It lives in the domain because two readers must agree on it: the list screens sort rows in
 * memory, and a smart list's refresh sorts its materialised rows with this very comparator — if
 * they disagreed, the same titles would read in two different orders.
 */
val arabicCollator: Comparator<String> = Comparator { left, right ->
    collatorForThread().compare(left, right)
}

private val collatorByThread = ThreadLocal.withInitial {
    Collator.getInstance(Locale.forLanguageTag("ar")).apply {
        strength = Collator.PRIMARY
    }
}

private fun collatorForThread(): Collator = collatorByThread.get()
