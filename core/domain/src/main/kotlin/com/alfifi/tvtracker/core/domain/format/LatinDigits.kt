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
