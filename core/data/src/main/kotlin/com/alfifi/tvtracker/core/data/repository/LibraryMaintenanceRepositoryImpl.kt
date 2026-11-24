package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.TvDatabase
import com.alfifi.tvtracker.core.domain.repository.LibraryMaintenanceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class LibraryMaintenanceRepositoryImpl @Inject constructor(
    private val database: TvDatabase,
) : LibraryMaintenanceRepository {
    override suspend fun clearAll() = withContext(Dispatchers.IO) { database.clearAllTables() }
}
