package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.ui.badge.color

/**
 * The share-card preview: the exact bitmap the image share will send, shown scaled down.
 * What the sender sees is what the recipient gets — one renderer, no capture step.
 */
@Composable
internal fun ShareProfileCard(bitmap: Bitmap, modifier: Modifier = Modifier) {
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = modifier
            .width(CARD_PREVIEW_WIDTH)
            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
            .clip(RoundedCornerShape(CARD_CORNER_RADIUS)),
    )
}

/** Names and colors for the card's badge highlights: the three highest-value unlocked badges. */
@Composable
internal fun rememberShareBadgeLabels(unlockedIds: Set<String>): List<ShareBadgeLabel> {
    val highlights = remember(unlockedIds) {
        BadgesCatalog.all
            .filter { it.id in unlockedIds }
            .sortedByDescending { it.points }
            .take(HIGHLIGHT_COUNT)
    }
    return highlights.map { badge ->
        ShareBadgeLabel(label = stringResource(badge.titleRes), color = badge.tier.color().toArgb())
    }
}

private val CARD_PREVIEW_WIDTH = 320.dp
private val CARD_CORNER_RADIUS = 20.dp
private const val HIGHLIGHT_COUNT = 3
