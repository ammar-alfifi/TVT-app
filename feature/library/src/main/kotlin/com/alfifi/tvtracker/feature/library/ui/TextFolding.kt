package com.alfifi.tvtracker.feature.library.ui

import java.text.Collator
import java.text.Normalizer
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

/**
 * Folds a name so a search ignores case, diacritics and the hamza the Arabic keyboard adds, which
 * is what makes «أفلام» find «افلام».
 */
internal fun String.foldForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()

/** True when this text contains [query] once both are folded. */
internal fun String.matchesSearch(query: String): Boolean {
    val needle = query.trim().foldForSearch()
    return needle.isEmpty() || foldForSearch().contains(needle)
}

/** The combining marks NFD splits off a letter; they carry no meaning for a search. */
private val DIACRITICS = Regex("\\p{Mn}+")
