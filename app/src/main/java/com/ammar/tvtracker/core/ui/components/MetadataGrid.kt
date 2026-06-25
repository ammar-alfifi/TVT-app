package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

data class MetricItem(
    val label: String,
    val value: String,
)

@Composable
fun MetadataGrid(
    metrics: List<MetricItem>,
    modifier: Modifier = Modifier,
    columns: Int = 4,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CinematiqueSpacing.lg),
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
        userScrollEnabled = false,
    ) {
        items(metrics) { metric ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = CinematiqueColors.MetricCardBg,
                        shape = RoundedCornerShape(CinematiqueShapes.metricRadius),
                    )
                    .border(
                        width = 1.dp,
                        color = CinematiqueColors.MetricCardBorder,
                        shape = RoundedCornerShape(CinematiqueShapes.metricRadius),
                    )
                    .padding(CinematiqueSpacing.md),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
            ) {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinematiqueColors.SlateSilver,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metric.value,
                    style = MaterialTheme.typography.titleLarge,
                    color = CinematiqueColors.ActiveAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
