package com.alfifi.tvtracker.core.data.repository

import androidx.room.withTransaction
import com.alfifi.tvtracker.core.database.TvDatabase
import javax.inject.Inject

/**
 * Thin seam over `RoomDatabase.withTransaction` so paging mediators can be unit-tested without a
 * real (or Robolectric) database instance.
 */
fun interface TransactionRunner {
    suspend fun run(block: suspend () -> Unit)
}

class RoomTransactionRunner @Inject constructor(
    private val database: TvDatabase,
) : TransactionRunner {

    override suspend fun run(block: suspend () -> Unit) {
        database.withTransaction { block() }
    }
}
