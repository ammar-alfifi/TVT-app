package com.ammar.tvtracker.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueEffects
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

@Composable
fun MoviePosterCard(
    posterUrl: String?,
    title: String,
    ratingText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    posterWidth: Dp = 120.dp,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val scale by animateFloatAsState(
        targetValue = if (isHovered) CinematiqueEffects.hoverScale else 1f,
        animationSpec = tween(durationMillis = 300),
        label = "posterScale",
    )

    val borderColor by animateFloatAsState(
        targetValue = if (isHovered) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "borderAlpha",
    )

    Column(
        modifier = modifier
            .width(posterWidth)
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(
                    elevation = if (isHovered) CinematiqueEffects.hoverShadowElevation else 0.dp,
                    shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
                    ambientColor = CinematiqueEffects.hoverShadow,
                    spotColor = CinematiqueEffects.hoverShadow,
                )
                .clip(RoundedCornerShape(CinematiqueShapes.posterRadius))
                .background(CinematiqueColors.ElevatedSlate)
                .then(
                    if (isHovered) Modifier.border(
                        width = 1.dp,
                        color = CinematiqueColors.ActiveAccent,
                        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
                    ) else Modifier.border(
                        width = 1.dp,
                        color = CinematiqueColors.GlassBorder,
                        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
                    )
                ),
        ) {
            if (posterUrl != null) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.85f),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(CinematiqueSpacing.sm),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = CinematiqueColors.ActiveAccent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (ratingText != null) {
                        Spacer(Modifier.height(CinematiqueSpacing.xs))
                        Text(
                            text = ratingText,
                            style = MaterialTheme.typography.labelLarge,
                            color = CinematiqueColors.ActiveAccent,
                        )
                    }
                }
            }
        }
    }
}
