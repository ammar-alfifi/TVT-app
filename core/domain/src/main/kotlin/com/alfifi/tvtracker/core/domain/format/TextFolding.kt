package com.alfifi.tvtracker.core.domain.format

import java.text.Normalizer
import java.util.Locale

/**
 * The one text fold of the app: case, diacritics and the hamza the Arabic keyboard adds.
 *
 * «أفلام» finds «افلام», and the same fold is what the search index column stores, so a list that
 * is searched on screen and a list that is searched in SQL agree word for word.
 */
fun String.foldForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase(Locale.ROOT)

/** True when this text contains [query] once both are folded. */
fun String.matchesSearch(query: String): Boolean {
    val needle = query.trim().foldForSearch()
    return needle.isEmpty() || foldForSearch().contains(needle)
}

/** The combining marks NFD splits off a letter; they carry no meaning for a search. */
private val DIACRITICS = Regex("\\p{Mn}+")
