package com.ammar.tvtracker.core.ui.util

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.BuildConfig
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import kotlin.math.roundToInt

fun Modifier.symmetricPadding(
    horizontal: Dp = CinematiqueSpacing.lg,
    vertical: Dp = CinematiqueSpacing.sm,
): Modifier = this.padding(
    start = horizontal,
    end = horizontal,
    top = vertical,
    bottom = vertical,
)

fun Modifier.uniformPadding(
    all: Dp = CinematiqueSpacing.md,
): Modifier = this.padding(all = all)

fun Modifier.posterRatio(): Modifier = this.aspectRatio(2f / 3f)

fun Modifier.heroRatio(): Modifier = this.aspectRatio(16f / 9f)

fun Modifier.thumbnailRatio(): Modifier = this
    .widthIn(min = 80.dp)
    .aspectRatio(2f / 3f)

fun Modifier.uniformHeight(
    height: Dp,
    fallbackWidthRatio: Float = 2f / 3f,
): Modifier = this
    .height(height)
    .aspectRatio(fallbackWidthRatio)

fun Modifier.assertSymmetric(): Modifier {
    if (BuildConfig.DEBUG) {
        return this.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val tightlyConstrained = constraints.maxWidth == constraints.minWidth &&
                    constraints.maxHeight == constraints.minHeight

            if (tightlyConstrained) {
                val msg = "SymmetryViolation: Fixed dimensions detected " +
                        "${placeable.width}x${placeable.height}. " +
                        "Use posterRatio()/heroRatio()/thumbnailRatio() or uniformHeight() instead."
                Log.w("SymmetryEnforcer", msg)
                if (BuildConfig.DEBUG) {
                    throw IllegalStateException(msg)
                }
            }
            layout(placeable.width, placeable.height) {
                placeable.place(0, 0)
            }
        }
    }
    return this
}

fun Modifier.matchRowHeight(): Modifier = this.fillMaxHeight()

@Composable
fun EqualHeightRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.height(IntrinsicSize.Min),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
        content = content,
    )
}

@Composable
fun <T> LazyEqualRow(
    items: List<T>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(CinematiqueSpacing.md),
    itemContent: @Composable (T) -> Unit,
) {
    var maxHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    LazyRow(
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = horizontalArrangement,
    ) {
        items(items) { item ->
            Box(
                modifier = Modifier
                    .onSizeChanged { size ->
                        val h = with(density) { size.height.toDp() }
                        if (h > maxHeight) maxHeight = h
                    }
                    .then(if (maxHeight > 0.dp) Modifier.height(maxHeight) else Modifier),
            ) {
                itemContent(item)
            }
        }
    }
}

@Composable
fun SubcomposeRowHeight(
    content: @Composable () -> Unit,
): Dp {
    var height by remember { mutableStateOf(0.dp) }

    SubcomposeLayout(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(0f),
    ) { constraints ->
        val placeable = subcompose("content") {
            content()
        }.first().measure(constraints.copy(
            minHeight = 0,
            maxHeight = Constraints.Infinity,
        ))

        height = placeable.height.toDp()

        layout(0, 0) {}
    }

    return height
}

@Composable
fun <T> LazyEqualVerticalGrid(
    columns: Int,
    items: List<T>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalSpacing: Dp = CinematiqueSpacing.sm,
    verticalSpacing: Dp = CinematiqueSpacing.md,
    userScrollEnabled: Boolean = false,
    itemContent: @Composable (Int, T) -> Unit,
) {
    val rows = remember(items, columns) { items.chunked(columns) }

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        userScrollEnabled = userScrollEnabled,
    ) {
        itemsIndexed(rows) { rowIndex, row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            ) {
                row.forEachIndexed { colIndex, item ->
                    val globalIndex = rowIndex * columns + colIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        itemContent(globalIndex, item)
                    }
                }
            }
        }
    }
}

@Composable
fun <T> LazyEqualColumn(
    items: List<T>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalSpacing: Dp = CinematiqueSpacing.sm,
    itemContent: @Composable (Int, T) -> Unit,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    ) {
        itemsIndexed(items) { index, item ->
            itemContent(index, item)
        }
    }
}
