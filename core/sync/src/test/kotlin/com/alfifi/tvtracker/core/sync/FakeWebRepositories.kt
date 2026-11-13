package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import kotlinx.coroutines.CompletableDeferred

/** The payload the export path would build from the database. */
class FakeWebExport(var payload: String?) : WebExportRepository {

    override suspend fun exportBackup(): String? = payload

    override suspend fun exportList(listId: Long): String? = payload
    override suspend fun shareLinkPayload(listId: Long): String? = null
}

/** Records what a restore applied, and can hold the call open to prove the backup is blocked. */
class FakeWebImport : WebImportRepository {

    val imported = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null
    var failing = false

    override suspend fun inspect(payload: String): com.alfifi.tvtracker.core.domain.model.WebImportPreview? = null

    override suspend fun import(
        payload: String,
        source: WebImportSource,
        mode: WebImportMode,
    ): WebImportReport? {
        gate?.await()
        if (failing) return null
        imported += payload
        return WebImportReport(
            source = source,
            foldersCreated = 1,
            listsCreated = 1,
            listsMerged = 0,
            itemsImported = 2,
            itemsSkipped = 0,
            ratingsImported = 1,
            imagesImported = 0,
            imagesFailed = 0,
            titlesImported = 3,
            titlesEnriched = 0,
            titlesUnresolved = 3,
            favoritePeopleImported = 0,
            subscriptionsImported = 0,
            pendingEnrichment = 2,
        )
    }
}
