package com.ammar.tvtracker.core.ui.util

import android.util.Log
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.BuildConfig
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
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
    SubcomposeLayout(
        modifier = modifier.verticalScroll(rememberScrollState())
    ) { constraints ->
        val hGapPx = horizontalSpacing.roundToPx()
        val vGapPx = verticalSpacing.roundToPx()
        val padL = contentPadding.calculateLeftPadding(layoutDirection).roundToPx()
        val padR = contentPadding.calculateRightPadding(layoutDirection).roundToPx()
        val padT = contentPadding.calculateTopPadding().roundToPx()
        val padB = contentPadding.calculateBottomPadding().roundToPx()
        val availW = (constraints.maxWidth - padL - padR).coerceAtLeast(0)
        val colW = if (columns > 1) (availW - (columns - 1) * hGapPx) / columns else availW

        val probe = subcompose("probe") {
            items.forEachIndexed { index, item ->
                itemContent(index, item)
            }
        }

        var hMax = 0
        probe.forEach { m ->
            val p = m.measure(Constraints(
                minWidth = colW,
                maxWidth = colW,
                minHeight = 0,
                maxHeight = Constraints.Infinity,
            ))
            if (p.height > hMax) hMax = p.height
        }

        val real = subcompose("real") {
            items.forEachIndexed { index, item ->
                itemContent(index, item)
            }
        }

        val rows = mutableListOf<androidx.compose.ui.layout.Placeable>()
        real.forEach { m ->
            val p = m.measure(Constraints(
                minWidth = colW,
                maxWidth = colW,
                minHeight = hMax,
                maxHeight = hMax,
            ))
            rows.add(p)
        }

        val rowCount = (items.size + columns - 1) / columns
        val totalH = padT + rowCount * hMax + (rowCount - 1).coerceAtLeast(0) * vGapPx + padB
        val totalW = constraints.maxWidth.coerceIn(constraints.minWidth, constraints.maxWidth)

        layout(totalW, totalH) {
            var y = padT
            rows.chunked(columns).forEach { row ->
                var x = padL
                row.forEach { p ->
                    p.place(x, y)
                    x += colW + hGapPx
                }
                y += hMax + vGapPx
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
    SubcomposeLayout(
        modifier = modifier.verticalScroll(rememberScrollState())
    ) { constraints ->
        val vGapPx = verticalSpacing.roundToPx()
        val padL = contentPadding.calculateLeftPadding(layoutDirection).roundToPx()
        val padR = contentPadding.calculateRightPadding(layoutDirection).roundToPx()
        val padT = contentPadding.calculateTopPadding().roundToPx()
        val padB = contentPadding.calculateBottomPadding().roundToPx()
        val availW = (constraints.maxWidth - padL - padR).coerceAtLeast(0)

        val probe = subcompose("probe") {
            items.forEachIndexed { index, item ->
                itemContent(index, item)
            }
        }

        var hMax = 0
        probe.forEach { m ->
            val p = m.measure(Constraints(
                minWidth = availW,
                maxWidth = availW,
                minHeight = 0,
                maxHeight = Constraints.Infinity,
            ))
            if (p.height > hMax) hMax = p.height
        }

        val real = subcompose("real") {
            items.forEachIndexed { index, item ->
                itemContent(index, item)
            }
        }

        val placeables = real.map { m ->
            m.measure(Constraints(
                minWidth = availW,
                maxWidth = availW,
                minHeight = hMax,
                maxHeight = hMax,
            ))
        }

        val totalH = padT + placeables.sumOf { it.height } +
                (placeables.size - 1).coerceAtLeast(0) * vGapPx + padB
        val totalW = constraints.maxWidth.coerceIn(constraints.minWidth, constraints.maxWidth)

        layout(totalW, totalH) {
            var y = padT
            placeables.forEach { p ->
                p.place(padL, y)
                y += p.height + vGapPx
            }
        }
    }
}
