package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.feature.library.AddCharactersViewModel
import com.alfifi.tvtracker.feature.library.AddEpisodesViewModel
import com.alfifi.tvtracker.feature.library.AddItemOption
import com.alfifi.tvtracker.feature.library.AddItemsUiState
import com.alfifi.tvtracker.feature.library.AddItemsViewModel
import com.alfifi.tvtracker.feature.library.CharacterPickerStep
import com.alfifi.tvtracker.feature.library.EpisodePickerStep
import com.alfifi.tvtracker.feature.library.R
import java.util.Locale

/** The three things the add sheet can do — a visible switch instead of a hidden menu entry. */
private enum class AddSheetSection { ITEMS, EPISODES, CHARACTERS }

/**
 * Unified "add items" sheet: free search, a paste box, and the «حلقات ومواسم» picker.
 *
 * Seasons and episodes used to hide behind a per-item «توسيع» action that silently turned this
 * search sheet into a second, back-less mode. They now sit behind a labelled switch at the top, so
 * both tasks are discoverable before the first tap and each keeps its own back affordance.
 *
 * The three empty states are distinct — nothing searched yet, still searching, no matches — because
 * "لا نتائج" shown before the first keystroke taught users their search was broken. The primary
 * action is a filled button pinned to the bottom, and the sheet can always be dismissed explicitly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddItemsSheet(
    listId: Long,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddItemsViewModel = hiltViewModel(),
    episodesViewModel: AddEpisodesViewModel = hiltViewModel(),
    charactersViewModel: AddCharactersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val episodesState by episodesViewModel.uiState.collectAsStateWithLifecycle()
    val charactersState by charactersViewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var section by rememberSaveable { mutableStateOf(AddSheetSection.ITEMS) }

    LaunchedEffect(listId) {
        viewModel.bind(listId)
        episodesViewModel.bind(listId)
        charactersViewModel.bind(listId)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = SHEET_MAX_HEIGHT)
                .padding(bottom = LibrarySpacing.Item),
        ) {
            AddItemsHeader(section = section, onDismiss = onDismiss)
            AddSectionSwitch(section = section, onSelect = { section = it })

            when (section) {
                AddSheetSection.ITEMS -> {
                    AddItemsSearchFields(
                        query = state.query,
                        paste = state.paste,
                        error = state.error,
                        onQueryChange = viewModel::onQueryChange,
                        onPasteChange = viewModel::onPasteChange,
                        onPasteSubmit = viewModel::onPasteSubmit,
                    )

                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        AddItemsOptionList(
                            state = state,
                            onSelectAll = viewModel::onSelectAll,
                            onToggle = viewModel::onToggle,
                            onRetrySearch = viewModel::onRetrySearch,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = LibrarySpacing.Item))
                    AddItemsConfirmRow(
                        selected = state.selected.size,
                        canConfirm = state.canConfirm,
                        onDismiss = onDismiss,
                        onConfirm = viewModel::onConfirm,
                    )
                }

                AddSheetSection.EPISODES -> {
                    AddEpisodesSection(
                        state = episodesState,
                        onQueryChange = episodesViewModel::onQueryChange,
                        onRetrySearch = episodesViewModel::onRetrySearch,
                        onPickShow = episodesViewModel::onPickShow,
                        onPickSeason = episodesViewModel::onPickSeason,
                        onAddSeason = episodesViewModel::onAddSeason,
                        onToggleEpisode = episodesViewModel::onToggleEpisode,
                        onSelectAll = episodesViewModel::onSelectAll,
                        onBack = episodesViewModel::onBack,
                        onRetry = episodesViewModel::onRetry,
                        onDismissMessage = episodesViewModel::onMessageShown,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (episodesState.step == EpisodePickerStep.EPISODES) {
                        PickerConfirmBar(
                            selected = episodesState.selected.size,
                            canConfirm = episodesState.canConfirm,
                            onDismiss = onDismiss,
                            onConfirm = episodesViewModel::onConfirm,
                        )
                    }
                }

                AddSheetSection.CHARACTERS -> {
                    AddCharactersSection(
                        state = charactersState,
                        onQueryChange = charactersViewModel::onQueryChange,
                        onRetrySearch = charactersViewModel::onRetrySearch,
                        onPickWork = charactersViewModel::onPickWork,
                        onToggle = charactersViewModel::onToggle,
                        onSelectAll = charactersViewModel::onSelectAll,
                        onBack = charactersViewModel::onBack,
                        onRetry = charactersViewModel::onRetry,
                        onDismissMessage = charactersViewModel::onMessageShown,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (charactersState.step == CharacterPickerStep.CAST) {
                        PickerConfirmBar(
                            selected = charactersState.selected.size,
                            canConfirm = charactersState.canConfirm,
                            onDismiss = onDismiss,
                            onConfirm = charactersViewModel::onConfirm,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The visible switch between "add a title" and "add seasons/episodes". Two equally weighted buttons
 * keep both tasks one tap from the sheet, and the selected state is drawn with the theme's
 * container colours only.
 */
@Composable
private fun AddSectionSwitch(section: AddSheetSection, onSelect: (AddSheetSection) -> Unit) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
    ) {
        AddSheetSection.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = section == entry,
                onClick = { onSelect(entry) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = AddSheetSection.entries.size),
                icon = {},
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(
                    text = stringResource(
                        when (entry) {
                            AddSheetSection.ITEMS -> R.string.library_add_items_section_items
                            AddSheetSection.EPISODES -> R.string.library_add_items_section_episodes
                            AddSheetSection.CHARACTERS -> R.string.library_add_items_section_characters
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AddItemsHeader(section: AddSheetSection, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = LibrarySpacing.Screen, end = LibrarySpacing.Tight),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.library_add_items_title),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    when (section) {
                        AddSheetSection.EPISODES -> R.string.library_add_items_episodes_desc
                        AddSheetSection.CHARACTERS -> R.string.library_add_items_characters_desc
                        AddSheetSection.ITEMS -> R.string.library_add_items_desc
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.library_add_items_close),
            )
        }
    }
}

@Composable
private fun AddItemsSearchFields(
    query: String,
    paste: String,
    error: Boolean,
    onQueryChange: (String) -> Unit,
    onPasteChange: (String) -> Unit,
    onPasteSubmit: () -> Unit,
) {
    // One input at a time: two always-visible fields read as two competing ways to add a title,
    // and the paste box took the space the results needed. The link/key path is one tap away.
    var pasteOpen by rememberSaveable { mutableStateOf(paste.isNotBlank() || error) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = LibrarySpacing.Item),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            label = { Text(text = stringResource(R.string.library_add_items_search)) },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = ImeAction.Search,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
        )
        TextButton(
            onClick = { pasteOpen = !pasteOpen },
            modifier = Modifier
                .padding(horizontal = LibrarySpacing.Screen - LibrarySpacing.Tight)
                .heightIn(min = MinTouchTarget),
        ) {
            Text(
                text = stringResource(
                    if (pasteOpen) {
                        R.string.library_add_items_paste_hide
                    } else {
                        R.string.library_add_items_paste_toggle
                    },
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (pasteOpen) {
            PasteField(
                paste = paste,
                error = error,
                onPasteChange = onPasteChange,
                onPasteSubmit = onPasteSubmit,
            )
        }
        if (error) {
            Text(
                text = stringResource(R.string.library_add_items_error),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = LibrarySpacing.Screen),
            )
        }
    }
}

/** The link/key input: a title id or a TMDB URL, added with its real name and poster. */
@Composable
private fun PasteField(
    paste: String,
    error: Boolean,
    onPasteChange: (String) -> Unit,
    onPasteSubmit: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        OutlinedTextField(
            value = paste,
            onValueChange = onPasteChange,
            label = { Text(text = stringResource(R.string.library_add_items_paste)) },
            isError = error,
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onPasteSubmit,
            enabled = paste.isNotBlank(),
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) { Text(text = stringResource(R.string.library_add_items_paste_add)) }
    }
}

@Composable
private fun AddItemsOptionList(
    state: AddItemsUiState,
    onSelectAll: () -> Unit,
    onToggle: (String) -> Unit,
    onRetrySearch: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val query = state.query.trim()
        val showIdle = state.options.isEmpty() && !state.loading &&
            (query.isEmpty() || query.length < MIN_SEARCH) && state.paste.isBlank()
        when {
            state.loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LibrarySpacing.Section * 2),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            showIdle -> SheetMessage(
                title = stringResource(
                    if (query.isEmpty()) {
                        R.string.library_add_items_idle_title
                    } else {
                        R.string.library_add_items_min_chars
                    },
                ),
                description = stringResource(R.string.library_add_items_idle_desc),
            )

            state.options.isEmpty() && state.searchFailed -> SearchFailedRow(
                title = stringResource(R.string.library_add_items_search_failed),
                description = stringResource(R.string.library_add_items_search_failed_desc),
                onRetry = onRetrySearch,
            )

            state.options.isEmpty() -> SheetMessage(
                title = stringResource(R.string.library_add_items_empty),
                description = stringResource(R.string.library_add_items_empty_desc),
            )

            else -> AddItemsOptions(
                state = state,
                onSelectAll = onSelectAll,
                onToggle = onToggle,
            )
        }
    }
}

@Composable
private fun AddItemsOptions(
    state: AddItemsUiState,
    onSelectAll: () -> Unit,
    onToggle: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onSelectAll,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(
                    text = stringResource(
                        if (state.allSelected) {
                            R.string.library_add_items_clear_selection
                        } else {
                            R.string.library_add_items_select_all
                        },
                    ),
                )
            }
            Text(
                text = stringResource(
                    R.string.library_add_items_selected,
                    state.selected.size.toString(),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = OPTIONS_MAX_HEIGHT)) {
            items(state.options, key = { it.ref.itemKey }) { option ->
                OptionRow(
                    option = option,
                    selected = option.ref.itemKey in state.selected,
                    onToggle = { onToggle(option.ref.itemKey) },
                )
            }
        }
    }
}

@Composable
private fun SheetMessage(title: String, description: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen * 2, vertical = LibrarySpacing.Screen),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun AddItemsConfirmRow(
    selected: Int,
    canConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen),
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) { Text(text = stringResource(R.string.library_add_items_close)) }
        Box(modifier = Modifier.weight(1f))
        Button(
            onClick = onConfirm,
            enabled = canConfirm,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) {
            Text(
                text = if (selected > 0) {
                    stringResource(R.string.library_add_items_confirm) + " ($selected)"
                } else {
                    stringResource(R.string.library_add_items_confirm)
                },
            )
        }
    }
}

/** Year · kind · score, so same-named works are distinguishable before adding them. */
@Composable
private fun optionDescriptor(option: AddItemOption): String {
    val kind = stringResource(
        when (option.ref) {
            is ListItemRef.Movie -> R.string.library_add_items_kind_movie
            is ListItemRef.Series -> R.string.library_add_items_kind_series
            is ListItemRef.Season -> R.string.library_add_items_kind_season
            is ListItemRef.Episode -> R.string.library_add_items_kind_episode
            is ListItemRef.Character, is ListItemRef.Person ->
                R.string.library_add_items_kind_person
        },
    )
    val score = option.snapshot.meta?.let { meta ->
        meta.rating?.takeIf { it > 0 }?.let { String.format(Locale.US, "★ %.1f", it) }
    }
    return listOfNotNull(option.snapshot.subtitle?.takeIf { it.isNotBlank() }, kind, score)
        .joinToString(SEPARATOR)
}

private const val SEPARATOR = " · "
private val OPTION_POSTER_WIDTH = 34.dp
private val OPTION_POSTER_HEIGHT = 50.dp

@Composable
private fun OptionRow(
    option: AddItemOption,
    selected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        headlineContent = {
            Text(text = option.snapshot.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        // Two works can share a name; the poster, the year and the kind are what tells them apart.
        supportingContent = {
            Text(
                text = optionDescriptor(option),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
            ) {
                ListItemImage(
                    path = option.snapshot.imagePath,
                    contentDescription = option.snapshot.title,
                    modifier = Modifier
                        .width(OPTION_POSTER_WIDTH)
                        .height(OPTION_POSTER_HEIGHT)
                        .clip(MaterialTheme.shapes.small),
                )
                Checkbox(
                    checked = option.alreadyAdded || selected,
                    onCheckedChange = { if (!option.alreadyAdded) onToggle() },
                    enabled = !option.alreadyAdded,
                )
            }
        },
        trailingContent = if (option.alreadyAdded) {
            {
                Text(
                    text = stringResource(R.string.library_add_items_added),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            null
        },
        modifier = modifier.clickable(enabled = !option.alreadyAdded, onClick = onToggle),
    )
}

private val SHEET_MAX_HEIGHT = 640.dp
private val OPTIONS_MAX_HEIGHT = 360.dp

/** Matches `AddItemsViewModel.MIN_QUERY`: below it the sheet explains itself instead of "no results". */
private const val MIN_SEARCH = 2
