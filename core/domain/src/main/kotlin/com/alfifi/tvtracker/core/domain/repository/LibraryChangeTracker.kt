package com.alfifi.tvtracker.core.domain.repository

import kotlinx.coroutines.flow.Flow

/** Emits once when writes to the watched tables go quiet; the data layer owns the invalidation source. */
interface LibraryChangeTracker {
    fun watchedTablesFlow(vararg tables: String): Flow<Unit>
}
