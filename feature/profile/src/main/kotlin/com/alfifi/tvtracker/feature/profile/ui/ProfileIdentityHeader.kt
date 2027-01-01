package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R

/**
 * The single entry point to the cloud account. It states whether an account is linked, because a
 * user who never opened the screen otherwise has no way to know their lists only live on the phone.
 */
@Composable
@Suppress("LongMethod")
internal fun CloudAccountCard(
    linked: Boolean,
    accountLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    TvCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = !loading, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            if (loading) {
                ShimmerBox(modifier = Modifier.size(24.dp).clip(CircleShape))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.48f)
                            .height(titleLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.66f)
                            .height(bodyLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
                ShimmerBox(modifier = Modifier.size(20.dp).clip(CircleShape))
            } else {
                Icon(
                    imageVector = if (linked) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.profile_cloud_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (linked) {
                            accountLabel?.takeIf { it.isNotBlank() }?.let { name ->
                                stringResource(R.string.profile_cloud_linked, name)
                            } ?: stringResource(R.string.profile_cloud_linked_google)
                        } else {
                            stringResource(R.string.profile_cloud_unlinked)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The identity row's loading twin: avatar, name line and the two action targets. */
@Composable
internal fun ProfileTopBarSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        ShimmerBox(modifier = Modifier.size(54.dp).clip(CircleShape))
        ShimmerBox(
            modifier = Modifier
                .width(128.dp)
                .height(titleLine)
                .clip(MaterialTheme.shapes.small),
        )
        Spacer(modifier = Modifier.weight(1f))
        repeat(2) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                ShimmerBox(modifier = Modifier.size(24.dp).clip(CircleShape))
            }
        }
    }
}

@Composable
internal fun ProfileTopBar(
    profile: UserProfile,
    displayName: String,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        ProfileAvatar(profile = profile, displayName = displayName, onEdit = onEdit)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profileName(displayName),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onSettings) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = stringResource(R.string.profile_settings),
            )
        }
        IconButton(onClick = onShare) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = stringResource(R.string.profile_share),
            )
        }
    }
}

@Composable
internal fun ProfileAvatar(
    profile: UserProfile,
    displayName: String,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = profile.imageUrl
    val editLabel = stringResource(R.string.profile_edit)
    Box(
        modifier = modifier
            .size(AVATAR_SIZE)
            .clickable(onClickLabel = editLabel, onClick = onEdit)
            .semantics { contentDescription = editLabel },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .padding(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (!image.isNullOrBlank()) {
                TvRemoteImage(
                    url = image,
                    contentDescription = stringResource(R.string.profile_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = profileName(displayName).firstCodePointOrPlaceholder(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        // Visible affordance: the avatar is the edit target, and this pencil says so without
        // relying on the click label TalkBack alone receives.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(TvSpacing.xxs)
                .size(EDIT_BADGE_SIZE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(EDIT_ICON_SIZE),
            )
        }
    }
}

private val AVATAR_SIZE = 54.dp
private val EDIT_BADGE_SIZE = 18.dp
private val EDIT_ICON_SIZE = 11.dp
