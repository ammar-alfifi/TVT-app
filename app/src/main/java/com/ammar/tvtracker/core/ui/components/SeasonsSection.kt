package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.model.Season
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import com.ammar.tvtracker.core.ui.util.posterRatio
import com.ammar.tvtracker.core.ui.util.uniformPadding

@Composable
fun SeasonsSection(
    seasons: List<Season>,
    onSeasonClick: (Season) -> Unit,
) {
    if (seasons.isEmpty()) return
    Column {
        Text(
            text = "\u0627\u0644\u0645\u0648\u0627\u0633\u0645",
            style = MaterialTheme.typography.headlineMedium,
            color = CinematiqueColors.ActiveAccent,
            modifier = Modifier.padding(
                horizontal = CinematiqueSpacing.lg,
                vertical = CinematiqueSpacing.sm,
            ),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.md),
        ) {
            items(seasons) { season ->
                SeasonCard(season, onClick = { onSeasonClick(season) })
            }
        }
    }
}

@Composable
private fun SeasonCard(season: Season, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(120.dp).clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .posterRatio()
                .clip(RoundedCornerShape(12.dp))
                .background(CinematiqueColors.ElevatedSlate),
        ) {
            if (season.posterPath != null) {
                AsyncImage(
                    model = season.posterPath,
                    contentDescription = season.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.height(CinematiqueSpacing.xs))
        Text(
            text = season.name ?: "\u0627\u0644\u0645\u0648\u0633\u0645 ${season.seasonNumber}",
            style = MaterialTheme.typography.titleLarge,
            color = CinematiqueColors.ActiveAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${season.episodeCount} \u062D\u0644\u0642\u0629",
                style = MaterialTheme.typography.labelMedium,
                color = CinematiqueColors.SlateSilver,
            )
            season.airDate?.take(4)?.let { year ->
                Text(
                    text = year,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinematiqueColors.SlateSilver,
                )
            }
        }
    }
}
