package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes

@Composable
fun GlassmorphicSurface(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(CinematiqueShapes.cardRadius),
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick ?: {},
        modifier = modifier
            .then(
                if (onClick != null) Modifier
                else Modifier
            ),
        shape = shape,
        color = CinematiqueColors.SmokedGlass,
        tonalElevation = 0.dp,
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .border(
                    width = 1.dp,
                    color = CinematiqueColors.GlassBorder,
                    shape = shape,
                ),
        ) {
            content()
        }
    }
}
