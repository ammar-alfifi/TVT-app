package com.alfifi.tvtracker.feature.profile.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/**
 * Avatar editor: pick from the device, preview the circular crop, remove the picture, or keep a URL
 * as the fallback. Picked bytes stay in app storage while their `data:` form travels in the cloud
 * backup, so the same choice works offline and on another device.
 */
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod") // one editor owns picking, preview, cleanup and save exits.
internal fun ProfileEditDialog(
    profile: UserProfile,
    displayName: String,
    initialCloudImage: String?,
    cloudLinked: Boolean,
    saving: Boolean,
    saveFailed: Boolean,
    onDismiss: () -> Unit,
    onSave: (localImage: String?, cloudImage: String?, displayName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val filesDir = context.filesDir
    val scope = rememberCoroutineScope()
    var localImage by rememberSaveable { mutableStateOf(profile.imageUrl.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(displayName) }
    var cloudImage by remember { mutableStateOf(initialCloudImage ?: profile.imageUrl.orEmpty()) }
    var imageUrl by rememberSaveable {
        mutableStateOf(if (profile.imageUrl?.startsWith("file://") == true) "" else profile.imageUrl.orEmpty())
    }
    var createdPath by rememberSaveable { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    var copyFailure by remember { mutableStateOf<ProfileImageFailure?>(null) }
    val preview = imageUrl.trim().ifBlank { localImage }
    val hasImage = preview.isNotBlank()
    val busy = copying || preparing || saving

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            copying = true
            copyFailure = null
            scope.launch {
                try {
                    val result = runCatching { copyPickedImage(uri, filesDir, context.contentResolver) }
                        .getOrElse { error ->
                            if (error is CancellationException) throw error
                            ProfileImageStoreResult.Failed
                        }
                    when (result) {
                        is ProfileImageStoreResult.Ok -> {
                            deleteProfileImage(filesDir, createdPath)
                            createdPath = result.image.localUri
                            localImage = result.image.localUri
                            cloudImage = result.image.cloudDataUri
                            imageUrl = ""
                        }
                        ProfileImageStoreResult.Failed -> copyFailure = ProfileImageFailure.Failed
                        ProfileImageStoreResult.TooLarge -> copyFailure = ProfileImageFailure.TooLarge
                    }
                } finally {
                    copying = false
                }
            }
        }
    }

    val discard: () -> Unit = {
        if (!busy) {
            deleteProfileImage(filesDir, createdPath)
            onDismiss()
        }
    }
    val save: () -> Unit = {
        if (!busy) {
            scope.launch {
                preparing = true
                try {
                    when (val outcome = resolveProfileSave(filesDir, imageUrl, localImage, cloudImage, createdPath)) {
                        is ProfileSaveOutcome.Url -> {
                            // The picked file was already deleted by the resolver; forget it.
                            createdPath = null
                            localImage = ""
                            cloudImage = ""
                            onSave(outcome.url, outcome.url, name.trim())
                        }
                        is ProfileSaveOutcome.Local -> onSave(outcome.local, outcome.cloud, name.trim())
                        ProfileSaveOutcome.Failed -> copyFailure = ProfileImageFailure.Failed
                    }
                } finally {
                    preparing = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = discard,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.profile_edit_title)) },
        text = {
            ProfileEditorBody(
                displayName = displayName,
                name = name,
                onNameChange = { name = it },
                preview = preview,
                hasImage = hasImage,
                busy = busy,
                copying = copying,
                saving = saving,
                saveFailed = saveFailed,
                copyFailure = copyFailure,
                cloudLinked = cloudLinked,
                imageUrl = imageUrl,
                onImageUrlChange = { imageUrl = it },
                onPick = { if (!busy) picker.launch("image/*") },
                onRemove = {
                    deleteProfileImage(filesDir, createdPath)
                    createdPath = null
                    localImage = ""
                    cloudImage = ""
                    imageUrl = ""
                    copyFailure = null
                },
            )
        },
        confirmButton = {
            TextButton(onClick = save, enabled = !busy && name.isNotBlank()) {
                Text(
                    text = stringResource(
                        if (saving || preparing) R.string.profile_edit_saving else R.string.profile_edit_save,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = discard, enabled = !busy) {
                Text(text = stringResource(R.string.profile_edit_cancel))
            }
        },
    )
}

private suspend fun copyPickedImage(
    uri: Uri,
    filesDir: File,
    resolver: ContentResolver,
): ProfileImageStoreResult = try {
    val stream = resolver.openInputStream(uri)
    stream?.use { storeProfileImage(filesDir, it, resolver.getType(uri)) }
        ?: ProfileImageStoreResult.Failed
} catch (error: CancellationException) {
    throw error
} catch (error: IOException) {
    ProfileImageStoreResult.Failed
} catch (error: SecurityException) {
    ProfileImageStoreResult.Failed
}

@Composable
@Suppress("LongMethod", "LongParameterList") // one scrollable editor body; splitting adds indirection.
private fun ProfileEditorBody(
    displayName: String,
    name: String,
    onNameChange: (String) -> Unit,
    preview: String,
    hasImage: Boolean,
    busy: Boolean,
    copying: Boolean,
    saving: Boolean,
    saveFailed: Boolean,
    copyFailure: ProfileImageFailure?,
    cloudLinked: Boolean,
    imageUrl: String,
    onImageUrlChange: (String) -> Unit,
    onPick: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProfileImagePreview(
            displayName = name.ifBlank { displayName },
            image = preview,
            busy = busy,
            onPick = onPick,
        )
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            enabled = !busy,
            label = { Text(text = stringResource(R.string.profile_edit_name)) },
            supportingText = { Text(text = stringResource(R.string.profile_edit_name_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.profile_edit_local_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onPick, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            if (copying) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(imageVector = Icons.Filled.PhotoCamera, contentDescription = null)
            }
            Text(
                text = stringResource(
                    if (copying) R.string.profile_edit_copying else R.string.profile_edit_pick_image,
                ),
                modifier = Modifier.padding(start = TvSpacing.xs),
            )
        }
        if (hasImage) {
            OutlinedButton(onClick = onRemove, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.profile_edit_remove_image))
            }
        }
        OutlinedTextField(
            value = imageUrl,
            onValueChange = onImageUrlChange,
            enabled = !busy,
            label = { Text(text = stringResource(R.string.profile_edit_image)) },
            placeholder = { Text(text = stringResource(R.string.profile_edit_image_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(
                if (cloudLinked) R.string.profile_edit_cloud_linked else R.string.profile_edit_cloud_local,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        copyFailure?.let { failure ->
            Text(
                text = stringResource(
                    if (failure == ProfileImageFailure.TooLarge) {
                        R.string.profile_edit_image_too_large
                    } else {
                        R.string.profile_edit_image_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (saveFailed) {
            Text(
                text = stringResource(R.string.profile_edit_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (saving) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun ProfileImagePreview(
    displayName: String,
    image: String,
    busy: Boolean,
    onPick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(112.dp)
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            .padding(3.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(
                enabled = !busy,
                onClickLabel = stringResource(R.string.profile_edit_pick_image),
                onClick = onPick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (image.isNotBlank()) {
            TvRemoteImage(
                url = image,
                contentDescription = stringResource(R.string.profile_avatar),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = displayName.firstCodePointOrPlaceholder(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        }
    }
}

private enum class ProfileImageFailure { Failed, TooLarge }
