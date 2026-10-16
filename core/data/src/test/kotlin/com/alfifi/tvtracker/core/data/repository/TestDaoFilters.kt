package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity

/**
 * Mirrors the Room `(:mediaType IS NULL OR mediaType = :mediaType)` counter filters so the in-memory
 * DAO doubles keep the same narrowing semantics as the real queries.
 */
internal fun UserMediaEntity.matches(mediaType: String?): Boolean =
    mediaType == null || this.mediaType == mediaType

internal fun EpisodeEntity.matches(mediaType: String?): Boolean =
    mediaType == null || this.mediaType == mediaType
