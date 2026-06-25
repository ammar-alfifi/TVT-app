package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

@Composable
fun RatingBadge(
    rating: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(
                color = CinematiqueColors.ActiveAccent.copy(alpha = 0.05f),
                shape = RoundedCornerShape(CinematiqueShapes.badgeRadius),
            )
            .border(
                width = 1.dp,
                color = CinematiqueColors.ActiveAccent.copy(alpha = 0.2f),
                shape = RoundedCornerShape(CinematiqueShapes.badgeRadius),
            )
            .padding(horizontal = CinematiqueSpacing.sm, vertical = CinematiqueSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "\u2605",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = CinematiqueColors.ActiveAccent,
        )
        Spacer(Modifier.width(CinematiqueSpacing.xs))
        Text(
            text = rating,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = CinematiqueColors.ActiveAccent,
        )
    }
}
