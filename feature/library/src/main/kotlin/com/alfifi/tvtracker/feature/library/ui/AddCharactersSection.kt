package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.ListItemImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.AddCharactersUiState
import com.alfifi.tvtracker.feature.library.CharacterMessage
import com.alfifi.tvtracker.feature.library.CharacterOption
import com.alfifi.tvtracker.feature.library.CharacterPickerStep
import com.alfifi.tvtracker.feature.library.CharacterWorkOption
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay

/**
 * The «شخصيات» section of the add sheet.
 *
 * Characters cannot be found by a bare search — the answer is always scoped to a work — so the flow
 * is a short drill-down with a labelled back button: pick a movie/series, then multi-select its
 * roles. The portraits are TVmaze's pictures of the characters, with the actor's TMDB profile as
 * the fallback when TVmaze has no picture for the role (or for a movie, which TVmaze does not cover).
 */
@Composable
internal fun AddCharactersSection(
    state: AddCharactersUiState,
    onQueryChange: (String) -> Unit,
    onRetrySearch: () -> Unit,
    onPickWork: (CharacterWorkOption) -> Unit,
    onToggle: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        state.message?.let { message ->
            val text = when (message) {
                is CharacterMessage.Added -> pluralStringResource(
                    R.plurals.library_characters_added,
                    message.count,
                    message.count,
                )

                CharacterMessage.Failed -> stringResource(R.string.library_episodes_add_failed)
            }
            val dismiss = rememberUpdatedState(onDismissMessage)
            LaunchedEffect(message) {
                delay(MESSAGE_VISIBLE_MS)
                dismiss.value()
            }
            MessageBanner(text = text, failed = message == CharacterMessage.Failed)
        }
        when (state.step) {
            CharacterPickerStep.WORKS -> WorkPickerStep(
                state = state,
                onQueryChange = onQueryChange,
                onRetrySearch = onRetrySearch,
                onPickWork = onPickWork,
            )

            CharacterPickerStep.CAST -> CharacterPickerStep(
                state = state,
                onBack = onBack,
                onToggle = onToggle,
                onSelectAll = onSelectAll,
                onRetry = onRetry,
            )
        }
    }
}

@Composable
private fun WorkPickerStep(
    state: AddCharactersUiState,
    onQueryChange: (String) -> Unit,
    onRetrySearch: () -> Unit,
    onPickWork: (CharacterWorkOption) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            label = { Text(text = stringResource(R.string.library_characters_search_work)) },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = ImeAction.Search,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
        )
        if (state.searching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvSpacing.md),
            )
        }
        val query = state.query.trim()
        val worksInList = state.inListWorks.takeIf { query.isEmpty() }.orEmpty()
        when {
            query.length < MIN_SEARCH && worksInList.isEmpty() -> HintText(
                title = stringResource(R.string.library_characters_idle_title),
                description = stringResource(R.string.library_characters_idle_desc),
            )

            query.length >= MIN_SEARCH && state.searchFailed && !state.searching -> SearchFailedRow(
                title = stringResource(R.string.library_add_items_search_failed),
                description = stringResource(R.string.library_add_items_search_failed_desc),
                onRetry = onRetrySearch,
            )

            query.length >= MIN_SEARCH && state.results.isEmpty() && !state.searching -> HintText(
                title = stringResource(R.string.library_add_items_empty),
                description = stringResource(R.string.library_characters_empty_desc),
            )

            else -> LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = LIST_MAX_HEIGHT)) {
                if (worksInList.isNotEmpty()) {
                    item(key = "in-list-label") {
                        SectionLabel(text = stringResource(R.string.library_characters_works_title))
                    }
                    items(worksInList, key = { "in-list-${it.mediaId}-${it.isMovie}" }) { work ->
                        WorkRow(work = work, onClick = { onPickWork(work) })
                    }
                    if (state.results.isNotEmpty()) {
                        item(key = "results-label") {
                            SectionLabel(text = stringResource(R.string.library_episodes_search_results))
                        }
                    }
                }
                items(state.results, key = { "result-${it.mediaId}-${it.isMovie}" }) { work ->
                    WorkRow(work = work, onClick = { onPickWork(work) })
                }
            }
        }
    }
}

@Composable
private fun CharacterPickerStep(
    state: AddCharactersUiState,
    onBack: () -> Unit,
    onToggle: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PickerHeader(
            backLabel = stringResource(R.string.library_characters_back_works),
            title = state.work?.title.orEmpty(),
            subtitle = stringResource(
                R.string.library_characters_count,
                state.characters.size.toString(),
            ),
            posterPath = state.work?.posterPath,
            onBack = onBack,
        )
        when {
            state.loading -> PickerListSkeleton()
            state.error -> ErrorRow(onRetry = onRetry)
            state.characters.isEmpty() -> HintText(
                title = stringResource(R.string.library_characters_empty_cast),
                description = stringResource(R.string.library_characters_empty_cast_desc),
            )

            else -> {
                if (state.selectable.isNotEmpty()) {
                    PickerSelectAllRow(
                        checked = state.allSelected,
                        label = stringResource(R.string.library_characters_select_all),
                        selectedCount = state.selected.size,
                        onToggle = onSelectAll,
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = LIST_MAX_HEIGHT)) {
                    items(state.characters, key = { it.personId }) { character ->
                        CharacterRow(
                            character = character,
                            selected = character.personId in state.selected,
                            onToggle = { onToggle(character.personId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkRow(work: CharacterWorkOption, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs)
            .heightIn(min = MIN_ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ListItemImage(
            path = work.posterPath,
            contentDescription = null,
            modifier = Modifier
                .width(POSTER_WIDTH)
                .height(POSTER_HEIGHT)
                .clip(RoundedCornerShape(POSTER_CORNER)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = work.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            work.year?.takeIf { it.isNotBlank() }?.let { year ->
                Text(
                    text = year,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CharacterRow(
    character: CharacterOption,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !character.added, onClick = onToggle)
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs)
            .heightIn(min = MIN_ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ListItemImage(
            path = character.imagePath,
            contentDescription = character.characterName,
            modifier = Modifier
                .width(POSTER_WIDTH)
                .height(POSTER_HEIGHT)
                .clip(RoundedCornerShape(POSTER_CORNER)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = character.characterName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = character.actorName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (character.added) {
            Text(
                text = stringResource(R.string.library_episodes_added_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
        }
    }
}

private val LIST_MAX_HEIGHT = 360.dp
private val MIN_ROW_HEIGHT = 64.dp
private val POSTER_WIDTH = 44.dp
private val POSTER_HEIGHT = 66.dp
private val POSTER_CORNER = 6.dp
private const val MESSAGE_VISIBLE_MS = 3200L
private const val MIN_SEARCH = 2
