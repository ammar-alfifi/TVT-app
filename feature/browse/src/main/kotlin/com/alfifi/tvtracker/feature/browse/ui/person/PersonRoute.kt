package com.alfifi.tvtracker.feature.browse.ui.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.browse.R

/** Person screen: identity header, biography, favorites toggle and a "known for" credits grid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonRoute(
    personId: Long,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PersonViewModel = hiltViewModel(),
) {
    LaunchedEffect(personId) { viewModel.load(personId) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            PersonTopBar(
                name = state.detail?.person?.name.orEmpty(),
                isFavorite = state.isFavorite,
                onBack = onBack,
                onToggleFavorite = viewModel::onToggleFavorite,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            val detail = state.detail
            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }

                state.error || detail == null -> TvErrorSection(
                    message = stringResource(R.string.person_error),
                    onRetry = { viewModel.load(personId, force = true) },
                )

                else -> PersonContent(detail = detail, onMediaClick = onMediaClick)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonTopBar(
    name: String,
    isFavorite: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        title = { Text(text = name) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.person_back),
                )
            }
        },
        actions = {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Filled.FavoriteBorder
                    },
                    contentDescription = stringResource(
                        if (isFavorite) {
                            R.string.person_favorite_remove
                        } else {
                            R.string.person_favorite_add
                        },
                    ),
                    tint = if (isFavorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        LocalContentColor.current
                    },
                )
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun PersonContent(
    detail: PersonDetail,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = COLUMN_MIN_WIDTH),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PersonHeader(detail = detail)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.person_known_for),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        items(items = detail.credits, key = { credit -> credit.mediaId }) { credit ->
            TvMediaPosterCard(
                media = credit,
                onClick = { onMediaClick(credit) },
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun PersonHeader(detail: PersonDetail, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TvRemoteImage(
                url = TmdbImages.profile(detail.person.profilePath),
                contentDescription = detail.person.name,
                modifier = Modifier
                    .size(AVATAR_SIZE)
                    .clip(CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.person.name,
                    style = MaterialTheme.typography.headlineSmall,
                )
                detail.person.knownForDepartment?.let { department ->
                    Text(
                        text = department,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        detail.birthday?.let { birthday ->
            Text(
                text = stringResource(R.string.person_birthday, birthday),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        detail.placeOfBirth?.let { place ->
            Text(
                text = stringResource(R.string.person_place_of_birth, place),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        detail.biography?.let { biography ->
            Text(
                text = biography,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val AVATAR_SIZE = 96.dp
private val COLUMN_MIN_WIDTH = 110.dp
