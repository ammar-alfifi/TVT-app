package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.TvDatabase
import com.alfifi.tvtracker.core.domain.repository.LibraryChangeTracker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomLibraryChangeTracker @Inject constructor(
    private val database: TvDatabase,
) : LibraryChangeTracker {
    override fun watchedTablesFlow(vararg tables: String): Flow<Unit> =
        database.invalidationTracker.createFlow(*tables).map { }
}
