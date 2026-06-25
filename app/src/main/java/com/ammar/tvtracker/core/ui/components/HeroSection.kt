package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

@Composable
fun HeroSection(
    backdropUrl: String?,
    posterUrl: String?,
    title: String,
    genres: String,
    overview: String,
    onBack: () -> Unit,
    onChangePoster: () -> Unit = {},
    onWatchTrailer: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (backdropUrl != null) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(CinematiqueColors.ElevatedSlate),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, CinematiqueColors.CosmicBlack),
                            startY = 150f,
                        ),
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(horizontal = CinematiqueSpacing.lg)
                    .padding(bottom = CinematiqueSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.lg),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.3f)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(CinematiqueShapes.posterRadius))
                        .background(CinematiqueColors.ElevatedSlate),
                ) {
                    if (posterUrl != null) {
                        AsyncImage(
                            model = posterUrl,
                            contentDescription = title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displayMedium,
                        color = CinematiqueColors.ActiveAccent,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (genres.isNotEmpty()) {
                        Spacer(Modifier.height(CinematiqueSpacing.sm))
                        Text(
                            text = genres,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinematiqueColors.SlateSilver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (overview.isNotBlank()) {
                        Spacer(Modifier.height(CinematiqueSpacing.md))
                        Text(
                            text = overview,
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinematiqueColors.SlateSilver,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onWatchTrailer != null) {
                        Spacer(Modifier.height(CinematiqueSpacing.lg))
                        CinematiqueButton(
                            text = "\u25B6  WATCH TRAILER",
                            onClick = onWatchTrailer,
                            modifier = Modifier.width(200.dp),
                        )
                    }
                }
            }
        }
    }
}
