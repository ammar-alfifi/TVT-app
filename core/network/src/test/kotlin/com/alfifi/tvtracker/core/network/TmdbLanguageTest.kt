package com.alfifi.tvtracker.core.network

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The image-language list must stay a valid TMDB value: one language, then the fallbacks. */
class TmdbLanguageTest {

    @Test
    fun `poster language adds english and a null fallback`() {
        TmdbLanguage.update(titleLanguage = "ar", posterLanguage = "ar")
        assertThat(TmdbLanguage.title).isEqualTo("ar")
        assertThat(TmdbLanguage.images).isEqualTo("ar,en,null")
    }

    @Test
    fun `an empty poster language falls back to the untranslated posters only`() {
        TmdbLanguage.update(titleLanguage = "en", posterLanguage = "")
        assertThat(TmdbLanguage.title).isEqualTo("en")
        assertThat(TmdbLanguage.images).isEqualTo("null")
    }
}
