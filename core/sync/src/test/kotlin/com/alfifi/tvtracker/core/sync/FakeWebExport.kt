package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.repository.WebExportRepository

/** The payload the export path would build from the database. */
class FakeWebExport(var payload: String?) : WebExportRepository {

    override suspend fun exportBackup(): String? = payload

    override suspend fun exportList(listId: Long): String? = payload
}
