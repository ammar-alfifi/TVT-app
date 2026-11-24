package com.alfifi.tvtracker.core.domain.repository

/** Removes every local row after the user confirms a wipe. The database stays behind the data layer. */
interface LibraryMaintenanceRepository {
    suspend fun clearAll()
}
