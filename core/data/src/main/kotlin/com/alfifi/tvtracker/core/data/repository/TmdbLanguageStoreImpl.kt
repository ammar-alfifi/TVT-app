package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.repository.TmdbLanguageStore
import com.alfifi.tvtracker.core.network.TmdbLanguage
import javax.inject.Inject

class TmdbLanguageStoreImpl @Inject constructor() : TmdbLanguageStore {
    override fun update(titleLanguage: String, posterLanguage: String) =
        TmdbLanguage.update(titleLanguage, posterLanguage)
}
