package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.CrewMember
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.R

/** The three people groups Trakt exposes on the full cast screen. */
private enum class PeopleTab { MainCast, SupportingCast, Crew }

/**
 * Full-screen People browser (main cast / supporting cast / crew) with instant search. Kept inside
 * the details feature so opening it never changes navigation state; person taps still use the app's
 * existing `onPersonClick` route.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
fun PeopleDialog(
    details: MediaDetails,
    onPersonClick: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableStateOf(PeopleTab.MainCast) }
    var query by rememberSaveable { mutableStateOf("") }

    val cast = details.cast
    val mainCast = DetailsInsights.mainCast(cast)
    val supportingCast = DetailsInsights.supportingCast(cast)
    val crew = details.crew

    val people: List<PersonRow> = when (tab) {
        PeopleTab.MainCast -> mainCast.map { it.toRow() }
        PeopleTab.SupportingCast -> supportingCast.map { it.toRow() }
        PeopleTab.Crew -> crew.map { it.toRow() }
    }.filter { row ->
        query.isBlank() ||
            row.name.contains(query, ignoreCase = true) ||
            row.subtitle?.contains(query, ignoreCase = true) == true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    title = {
                        Column {
                            Text(text = stringResource(R.string.details_people))
                            Text(
                                text = details.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.details_close),
                            )
                        }
                    },
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md),
                ) {
                    PeopleTab.entries.forEachIndexed { index, entry ->
                        SegmentedButton(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = PeopleTab.entries.size,
                            ),
                            label = { Text(text = stringResource(entry.labelRes())) },
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                    singleLine = true,
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                    },
                    placeholder = { Text(text = stringResource(R.string.details_search_people)) },
                )
                if (people.isEmpty()) {
                    Text(
                        text = stringResource(R.string.details_people_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(TvSpacing.lg),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(items = people, key = { it.personId }) { person ->
                            Column {
                                PersonListItem(person = person, onClick = {
                                    onPersonClick(person.personId)
                                    onDismiss()
                                })
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun PeopleTab.labelRes(): Int = when (this) {
    PeopleTab.MainCast -> R.string.details_cast_main
    PeopleTab.SupportingCast -> R.string.details_cast_supporting
    PeopleTab.Crew -> R.string.details_crew
}

@Composable
private fun PersonListItem(person: PersonRow, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text = person.name) },
        supportingContent = person.subtitle?.let { subtitle -> { Text(text = subtitle) } },
        leadingContent = {
            TvRemoteImage(
                url = TmdbImages.profile(person.profilePath),
                contentDescription = person.name,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape),
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    )
}

private data class PersonRow(
    val personId: Long,
    val name: String,
    val subtitle: String?,
    val profilePath: String?,
)

private fun CastMember.toRow(): PersonRow = PersonRow(
    personId = personId,
    name = name,
    subtitle = character,
    profilePath = profilePath,
)

private fun CrewMember.toRow(): PersonRow = PersonRow(
    personId = personId,
    name = name,
    subtitle = job ?: department,
    profilePath = profilePath,
)
