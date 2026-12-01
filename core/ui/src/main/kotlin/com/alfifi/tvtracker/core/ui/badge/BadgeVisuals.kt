package com.alfifi.tvtracker.core.ui.badge

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarHalf
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.alfifi.tvtracker.core.domain.model.BadgeIcon
import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.alfifi.tvtracker.core.ui.theme.MediaPalette

/** Maps a catalog [BadgeIcon] slot to a Material icon (the web used Font Awesome classes). */
@Suppress("CyclomaticComplexMethod") // a flat lookup table, not branching logic.
fun BadgeIcon.vector(): ImageVector = when (this) {
    BadgeIcon.FILM -> Icons.Filled.Movie
    BadgeIcon.VIDEO -> Icons.Filled.Videocam
    BadgeIcon.TICKET -> Icons.Filled.ConfirmationNumber
    BadgeIcon.TV -> Icons.Filled.Tv
    BadgeIcon.COUCH -> Icons.Filled.Weekend
    BadgeIcon.STAR -> Icons.Filled.Star
    BadgeIcon.STAR_HALF -> Icons.Filled.StarHalf
    BadgeIcon.MEGAPHONE -> Icons.Filled.Campaign
    BadgeIcon.PEPPER -> Icons.Filled.LocalFireDepartment
    BadgeIcon.HEART -> Icons.Filled.Favorite
    BadgeIcon.HEARTBEAT -> Icons.Filled.MonitorHeart
    BadgeIcon.LIST -> Icons.Filled.FormatListBulleted
    BadgeIcon.LAYERS -> Icons.Filled.Layers
    BadgeIcon.CLOUD -> Icons.Filled.CloudUpload
    BadgeIcon.BELL -> Icons.Filled.Notifications
}

/** Tier accent colours — the web's `TIER_COLORS`, owned by [MediaPalette]. */
fun BadgeTier.color(): Color = when (this) {
    BadgeTier.BRONZE -> MediaPalette.badgeBronze
    BadgeTier.SILVER -> MediaPalette.badgeSilver
    BadgeTier.GOLD -> MediaPalette.badgeGold
    BadgeTier.PLATINUM -> MediaPalette.badgePlatinum
}
