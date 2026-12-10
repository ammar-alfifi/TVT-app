package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API payload cache backed by Room (`api_cache`) — counterpart of the web's IndexedDB
 * apiCache store with a 6-hour TTL on live data sources (same as the web app).
 */
@Singleton
class ApiCacheStore @Inject constructor(
    private val dao: ApiCacheDao,
) {

    suspend fun getFresh(key: String): ApiCacheEntity? {
        val entity = dao.get(key) ?: return null
        return if (entity.expiresAt > now()) {
            entity
        } else {
            null
        }
    }

    suspend fun put(key: String, payload: String, ttlMillis: Long = DEFAULT_TTL) {
        val now = now()
        // Expired rows are swept on the way in: without a caller for purgeExpired() the
        // table only grew (one row per parents-guide title, forever).
        dao.purgeExpired(now)
        dao.put(
            ApiCacheEntity(
                cacheKey = key,
                payload = payload,
                fetchedAt = now,
                expiresAt = now + ttlMillis,
            ),
        )
    }

    suspend fun purgeExpired(): Int = dao.purgeExpired(now())

    suspend fun clear() = dao.clear()

    private fun now(): Long = System.currentTimeMillis()

    companion object {
        const val DEFAULT_TTL: Long = 6L * 60 * 60 * 1000 // 6h parity with the web client

        /** Deterministic, stable cache key for arbitrary endpoint parameters. */
        fun keyFor(vararg parts: Any): String =
            parts.joinToString("|") { part -> part.toString().trim().lowercase(java.util.Locale.ROOT) }
    }
}
