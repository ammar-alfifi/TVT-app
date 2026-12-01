package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.alfifi.tvtracker.core.ui.share.ShareImageWriter
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareImage
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.launch

/**
 * Share sheet entry point: previews the card, then offers the rendered image (captured from the
 * Compose graphics layer) or the self-contained link.
 */
@Composable
internal fun ShareProfileDialog(
    state: ProfileUiState,
    link: String?,
    onDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    onShareFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.share_title)) },
        text = { SharePreview(state = state, link = link, graphicsLayer = graphicsLayer) },
        confirmButton = {
            TextButton(
                onClick = {
                    scope.launch {
                        val bitmap = runCatching {
                            graphicsLayer.toImageBitmap().asAndroidBitmap()
                        }.getOrNull()
                        val uri = bitmap?.let { ShareImageWriter.write(context, it) }
                        if (uri == null) {
                            onShareFailure()
                        } else {
                            shareImage(context, uri, link.orEmpty())
                        }
                    }
                },
            ) {
                Text(text = stringResource(R.string.share_image))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { link?.let { value -> shareText(context, value) } },
                ) {
                    Text(text = stringResource(R.string.share_link))
                }
                TextButton(
                    onClick = {
                        val value = link ?: return@TextButton
                        copyToClipboard(context, "TVTracker", value)
                        onCopySuccess()
                    },
                ) {
                    Text(text = stringResource(R.string.share_copy_link))
                }
            }
        },
    )
}

/** The captured region: the card plus the note explaining what the link does. */
@Composable
private fun SharePreview(
    state: ProfileUiState,
    link: String?,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.drawWithContent {
                graphicsLayer.record { this@drawWithContent.drawContent() }
                drawLayer(graphicsLayer)
            },
        ) {
            ShareProfileCard(state = state)
        }
        Text(
            text = stringResource(
                if (link?.contains(CLOUD_QUERY) == true) R.string.share_note_cloud else R.string.share_note,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Marks the web's whole-document share link, which carries the account name instead of a card. */
private const val CLOUD_QUERY = "cloudProfile="
