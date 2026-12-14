@file:Suppress("TooManyFunctions", "MatchingDeclarationName") // one cohesive read-only shared-link kit.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R

/** One stat tile of a shared profile, in display order. */
internal data class SharedStatItem(
    val icon: ImageVector,
    val value: Int,
    val label: String,
)

/**
 * The frame both shared-profile screens share: the same title, the same way back.
 * The library's shared-list screen keeps its own frame — its title comes from an
 * untrusted payload and its state is an import's, not a profile's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedProfileScaffold(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.shared_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.badges_back),
                        )
                    }
                },
            )
        },
        content = content,
    )
}

/**
 * The trust note under the top bar. The snapshot card and the live cloud profile carry
 * different texts — frozen on a date vs. changing with the owner — but the note itself
 * is one surface, drawn once here.
 */
@Composable
internal fun SharedLinkNote(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(TvSpacing.sm),
        )
    }
}

/**
 * Whose profile this is: the owner's initial in the primary-ringed avatar the account
 * tab uses (a shared link carries no picture), the name, and one subtitle line — the
 * snapshot's level and points, or nothing for the cloud profile, which has neither.
 * The name takes one line and yields: a long Arabic name must not push the back
 * button off screen.
 */
@Composable
internal fun SharedProfileHero(
    name: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .size(AVATAR_SIZE)
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .padding(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.firstCodePointOrPlaceholder(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The counters as balanced rows of at most three tiles that share the width equally.
 * The old horizontal strip hid whole tiles past the edge of a 360dp phone (5 tiles ×
 * 108dp), so the recipient never learned they existed; here every counter is on
 * screen, and splitting 4 as 2+2 keeps the last row from stretching the width of two.
 */
@Composable
internal fun SharedStatsStrip(stats: List<SharedStatItem>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        statRows(stats).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                row.forEach { stat ->
                    TvStatCard(
                        icon = stat.icon,
                        value = stat.value,
                        label = stat.label,
                        modifier = Modifier.weight(1f),
                        width = null,
                    )
                }
            }
        }
    }
}

/** Balanced rows of at most [STATS_PER_ROW]: 5 → 3+2, 4 → 2+2, 3 → 3. */
private fun statRows(stats: List<SharedStatItem>): List<List<SharedStatItem>> {
    if (stats.size <= STATS_PER_ROW) return listOf(stats)
    val rows = (stats.size + STATS_PER_ROW - 1) / STATS_PER_ROW
    val base = stats.size / rows
    val extra = stats.size % rows
    val result = mutableListOf<List<SharedStatItem>>()
    var index = 0
    repeat(rows) { row ->
        val count = base + if (row < extra) 1 else 0
        result += stats.subList(index, index + count)
        index += count
    }
    return result
}

private val AVATAR_SIZE = 64.dp
private const val STATS_PER_ROW = 3
