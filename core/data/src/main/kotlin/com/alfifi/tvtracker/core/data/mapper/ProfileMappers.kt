package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge

/** `badges` row → unlocked-badge domain entry (tier name is stored, so it survives catalog edits). */
internal fun BadgeEntity.toUnlockedBadge(): UnlockedBadge = UnlockedBadge(
    badgeId = badgeId,
    tier = BadgeTier.fromRaw(tier),
    unlockedAt = unlockedAt,
)
