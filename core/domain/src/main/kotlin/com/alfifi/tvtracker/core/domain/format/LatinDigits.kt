package com.alfifi.tvtracker.core.domain.format

import java.util.Locale

/**
 * The same language with Western digits.
 *
 * Arabic locales format numbers with Arabic-Indic digits (٠١٢…) by default, which the app never
 * wants: every number it shows is Western. Formatting with this locale keeps Arabic month and day
 * names while forcing `0-9`.
 */
fun Locale.withWesternDigits(): Locale =
    Locale.Builder().setLocale(this).setUnicodeLocaleKeyword("nu", "latn").build()

/**
 * The same *text* with Western digits.
 *
 * The app draws every number in Western digits, but an Arabic keyboard produces `٠١٢…`. Those are
 * `Char.isDigit()`, so a field that filters digits keeps them, while `String.toIntOrNull()` only
 * reads `0-9` — the user typed a valid number and the form answered that it could not read it.
 * Both Arabic-Indic (`U+0660`-`U+0669`) and the Persian forms (`U+06F0`-`U+06F9`) map to `0-9`;
 * the Arabic decimal separator `٫` becomes `.`, since it is the same character to a number.
 *
 * The locale-level twin above is for *formatting*; this one is for text that arrived from a
 * keyboard.
 */
fun String.withWesternDigits(): String = buildString(length) {
    this@withWesternDigits.forEach { char ->
        append(
            when (char) {
                in ARABIC_INDIC_ZERO..ARABIC_INDIC_NINE -> '0' + (char - ARABIC_INDIC_ZERO)
                in PERSIAN_ZERO..PERSIAN_NINE -> '0' + (char - PERSIAN_ZERO)
                ARABIC_DECIMAL_SEPARATOR -> '.'
                else -> char
            },
        )
    }
}

private const val ARABIC_INDIC_ZERO = '\u0660'
private const val ARABIC_INDIC_NINE = '\u0669'
private const val PERSIAN_ZERO = '\u06F0'
private const val PERSIAN_NINE = '\u06F9'
private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
