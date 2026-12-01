package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.format.formatShortDate
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.badge.color
import com.alfifi.tvtracker.core.ui.badge.vector
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * One achievement tile: tier-ringed icon, title, criterion and either the unlock date or the
 * points it is worth — the Android counterpart of the web's `renderGrid()` card.
 */
@Composable
fun TvBadgeCard(
    badge: BadgeDefinition,
    unlockedAt: Long?,
    modifier: Modifier = Modifier,
    unlocked: Boolean = unlockedAt != null,
) {
    val accent = if (unlocked) badge.tier.color() else MaterialTheme.colorScheme.outline

    Surface(
        color = if (unlocked) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (unlocked) 1f else LOCKED_ALPHA),
    ) {
        Column(
            modifier = Modifier.padding(TvSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BadgeRing(badge = badge, accent = accent)
            Text(
                text = stringResource(badge.titleRes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                // Arabic criterion text needs a fourth line far more often than it fits three; the
                // default Clip cut the glyphs mid-word with no sign that something was missing.
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(badge.descriptionRes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    unlockedAt != null -> stringResource(R.string.badge_unlocked_on, formatUnlockDate(unlockedAt))
                    unlocked -> stringResource(R.string.badge_unlocked)
                    else -> stringResource(R.string.badge_points, badge.points)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (unlocked) {
                    // The web uses the theme accent here (not the tier colour), which also keeps
                    // the platinum label readable on a light surface.
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = if (unlocked) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Tier-ringed icon of a badge. */
@Composable
private fun BadgeRing(badge: BadgeDefinition, accent: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(RING_SIZE)
            .background(Color.Black.copy(alpha = RING_SCRIM_ALPHA), CircleShape)
            .border(RING_STROKE, accent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = badge.icon.vector(),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(ICON_SIZE),
        )
    }
}

/** The app's short date (`30/10/2026`) in the Gregorian calendar. */
internal fun formatUnlockDate(millis: Long): String =
    formatShortDate(millis).orEmpty()

@Preview(showBackground = true)
@Composable
private fun TvBadgeCardPreview() {
    BaseTheme(darkTheme = false) {
        Column(modifier = Modifier.padding(TvSpacing.sm)) {
            TvBadgeCard(badge = BadgesCatalog.all.first(), unlockedAt = 1_700_000_000_000L)
        }
    }
}

private val RING_SIZE = 52.dp
private val RING_STROKE = 2.dp
private val ICON_SIZE = 24.dp
private const val RING_SCRIM_ALPHA = 0.2f
private const val LOCKED_ALPHA = 0.45f
