package com.alfifi.tvtracker.core.ui.extension

import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import com.google.accompanist.placeholder.PlaceholderHighlight
import com.google.accompanist.placeholder.material3.fade
import com.google.accompanist.placeholder.material3.placeholder
import com.google.accompanist.placeholder.material3.shimmer

fun Modifier.fade(visible: Boolean) = composed {
    this.placeholder(
        highlight = PlaceholderHighlight.fade(),
        visible = visible,
    )
}

fun Modifier.shimmer(visible: Boolean) = composed {
    this.placeholder(
        highlight = PlaceholderHighlight.shimmer(),
        visible = visible,
    )
}
