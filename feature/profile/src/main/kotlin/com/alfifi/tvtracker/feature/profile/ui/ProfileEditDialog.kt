package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.feature.profile.R

/**
 * Avatar editor.
 *
 * The web uploads the avatar to ImgBB; the shipped proxy has no upload route (and the app carries
 * no keys), so the field takes an image URL — the same call as custom-list covers in Stage 4. The
 * display name is the account username and is not editable here.
 */
@Composable
internal fun ProfileEditDialog(
    profile: UserProfile,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var imageUrl by rememberSaveable { mutableStateOf(profile.imageUrl.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.profile_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = imageUrl,
                    onValueChange = { imageUrl = it },
                    label = { Text(text = stringResource(R.string.profile_edit_image)) },
                    placeholder = { Text(text = stringResource(R.string.profile_edit_image_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(imageUrl) }) {
                Text(text = stringResource(R.string.profile_edit_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.profile_edit_cancel))
            }
        },
    )
}
