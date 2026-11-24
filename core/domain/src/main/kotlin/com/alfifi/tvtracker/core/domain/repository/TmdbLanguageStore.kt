package com.alfifi.tvtracker.core.domain.repository

/** Publishes the chosen title and poster languages to the request layer. */
interface TmdbLanguageStore {
    fun update(titleLanguage: String, posterLanguage: String)
}
