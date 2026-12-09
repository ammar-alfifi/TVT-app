package com.alfifi.tvtracker.core.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * Unified empty/error state (solves the web's unified `.empty-state` gap, P0-1/P1-6).
 *
 * [icon] is decorative (the title already names the state) and never replaces the required action
 * that [actionLabel]/[onAction] provide for an empty screen.
 */
@Composable
fun TvStateSection(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(TvSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrEmpty()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        val label = actionLabel
        if (label != null && onAction != null) {
            Button(onClick = onAction) {
                Text(text = label)
            }
        }
    }
}

/** Arabic-first retry affordance for network failures. */
@Composable
fun TvErrorSection(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    @StringRes retryLabelRes: Int = R.string.state_retry,
) {
    TvStateSection(
        title = stringResource(R.string.state_error_title),
        modifier = modifier,
        description = message.ifBlank { stringResource(R.string.state_error_fallback) },
        actionLabel = stringResource(retryLabelRes),
        onAction = onRetry,
    )
}

@Preview(showBackground = true)
@Composable
private fun TvStateSectionPreview() {
    BaseTheme(darkTheme = false) {
        TvStateSection(
            title = stringResource(R.string.state_error_title),
            description = stringResource(R.string.state_error_fallback),
            actionLabel = stringResource(R.string.state_retry),
            onAction = {},
        )
    }
}
