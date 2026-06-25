package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes

@Composable
fun CinematiqueButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(
                color = if (enabled) CinematiqueColors.ActiveAccent else CinematiqueColors.InteractiveGray,
                shape = RoundedCornerShape(CinematiqueShapes.pillRadius),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = if (enabled) CinematiqueColors.CosmicBlack else CinematiqueColors.SlateSilver,
            textAlign = TextAlign.Center,
        )
    }
}
