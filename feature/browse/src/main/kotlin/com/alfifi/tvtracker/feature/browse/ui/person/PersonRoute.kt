package com.alfifi.tvtracker.feature.browse.ui.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.format.formatIsoDate
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCardSkeleton
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.browse.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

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
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    LaunchedEffect(personId) { viewModel.load(personId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    // The hero repeats the name; the bar only takes it back once the hero has scrolled away.
    val showTitle by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            PersonTopBar(
                name = when {
                    state.detail == null -> stringResource(R.string.person_title)
                    showTitle -> state.detail?.person?.name.orEmpty()
                    else -> ""
                },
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
                state.loading -> PersonLoadingSkeleton(loadingDescription = loadingDescription)

                state.error || detail == null -> TvErrorSection(
                    message = stringResource(R.string.person_error),
                    onRetry = { viewModel.load(personId, force = true) },
                )

                else -> PersonContent(
                    detail = detail,
                    onMediaClick = onMediaClick,
                    gridState = gridState,
                )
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
            val followState = stringResource(
                if (isFavorite) {
                    R.string.person_follow_state_following
                } else {
                    R.string.person_follow_state_not_following
                },
            )
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.semantics { stateDescription = followState },
            ) {
                Icon(
                    imageVector = if (isFavorite) {
                        Icons.Filled.CheckCircle
                    } else {
                        Icons.Filled.PersonAdd
                    },
                    contentDescription = stringResource(
                        if (isFavorite) {
                            R.string.person_follow_remove
                        } else {
                            R.string.person_follow_add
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

/** The person screen while its detail request is in flight: identity and poster grid shapes. */
@Composable
@Suppress("LongMethod")
private fun PersonLoadingSkeleton(
    loadingDescription: String,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.headlineSmall.lineHeight.toDp() }
    val labelLine = with(density) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    ShimmerSweepProvider {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = COLUMN_MIN_WIDTH),
            contentPadding = PaddingValues(bottom = TvSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            modifier = modifier
                .fillMaxSize()
                .semantics { contentDescription = loadingDescription },
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(TvSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.md),
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .size(AVATAR_SIZE)
                                .clip(CircleShape),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                        ) {
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .height(titleLine)
                                    .clip(MaterialTheme.shapes.small),
                            )
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.38f)
                                    .height(labelLine)
                                    .clip(MaterialTheme.shapes.small),
                            )
                        }
                    }
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(bodyLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(bodyLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bodyLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .height(bodyLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.person_known_for),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
                )
            }
            items(count = PERSON_SKELETON_CREDITS) {
                TvMediaPosterCardSkeleton(modifier = Modifier.padding(horizontal = TvSpacing.xs))
            }
        }
    }
}

@Composable
private fun PersonContent(
    detail: PersonDetail,
    onMediaClick: (MediaSummary) -> Unit,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = COLUMN_MIN_WIDTH),
        state = gridState,
        contentPadding = PaddingValues(bottom = TvSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PersonHeader(detail = detail)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.person_known_for),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
            )
        }
        // Credits are deduped by mediaType + id, so a movie and a series that share one TMDB id
        // both reach this grid; a bare id would duplicate a key and kill the list.
        items(items = detail.credits, key = { credit -> "${credit.mediaType}-${credit.mediaId}" }) { credit ->
            TvMediaPosterCard(
                media = credit,
                onClick = { onMediaClick(credit) },
                modifier = Modifier.padding(horizontal = TvSpacing.xs),
            )
        }
    }
}

@Suppress("LongMethod") // one identity header: avatar, name, dates, biography and its toggle.
@Composable
private fun PersonHeader(detail: PersonDetail, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales.let {
        if (it.size() > 0) {
            it.get(
                0
            )
        } else {
            java.util.Locale.getDefault()
        }
    }
    var biographyExpanded by rememberSaveable { mutableStateOf(false) }
    val biography = remember(detail.biography) { detail.biography?.let(::cleanBiography) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.md),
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
                        text = departmentLabel(department),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        detail.birthday?.let { birthday ->
            Text(
                text = stringResource(
                    R.string.person_birthday,
                    formatIsoDate(birthday, locale) ?: birthday,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        detail.placeOfBirth?.let { place ->
            Text(
                text = stringResource(R.string.person_place_of_birth, place),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!biography.isNullOrBlank()) {
            Text(
                text = biography,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (biographyExpanded) Int.MAX_VALUE else BIO_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )
            TextButton(onClick = { biographyExpanded = !biographyExpanded }) {
                Text(
                    text = stringResource(
                        if (biographyExpanded) {
                            R.string.person_bio_less
                        } else {
                            R.string.person_bio_more
                        },
                    ),
                )
            }
        }
    }
}

/** TMDB department names are English keys; show the app's own wording. */
@Composable
private fun departmentLabel(department: String): String = when (department.trim().lowercase()) {
    "acting" -> stringResource(R.string.person_department_acting)
    "directing" -> stringResource(R.string.person_department_directing)
    "writing" -> stringResource(R.string.person_department_writing)
    "production" -> stringResource(R.string.person_department_production)
    "sound" -> stringResource(R.string.person_department_sound)
    "camera" -> stringResource(R.string.person_department_camera)
    "editing" -> stringResource(R.string.person_department_editing)
    "art" -> stringResource(R.string.person_department_art)
    "visual effects" -> stringResource(R.string.person_department_visual_effects)
    else -> department
}

/**
 * TMDB biographies carry Wikipedia-style citations (`[3]`) and a space before the punctuation
 * after a source merge; both are artefacts of the source, not of the person.
 */
internal fun cleanBiography(raw: String): String = raw
    .replace(CITATION_MARKER, "")
    .replace(SPACE_BEFORE_PUNCTUATION, "$1")
    .withWesternDigits()
    .trim()

/**
 * TMDB's Arabic biographies carry Arabic-Indic digits («من مواليد ١٨ ديسمبر ١٩٦٣») while every
 * date the app formats itself uses Western ones, so one screen showed two number systems. The
 * biography is external text, so the digits are normalized where it is cleaned — one place.
 */
internal fun String.withWesternDigits(): String = buildString(length) {
    this@withWesternDigits.forEach { char ->
        append(
            when (char) {
                in ARABIC_INDIC_ZERO..ARABIC_INDIC_NINE -> '0' + (char - ARABIC_INDIC_ZERO)
                in EXTENDED_ARABIC_INDIC_ZERO..EXTENDED_ARABIC_INDIC_NINE ->
                    '0' + (char - EXTENDED_ARABIC_INDIC_ZERO)

                else -> char
            },
        )
    }
}

private const val ARABIC_INDIC_ZERO = '\u0660'
private const val ARABIC_INDIC_NINE = '\u0669'
private const val EXTENDED_ARABIC_INDIC_ZERO = '\u06F0'
private const val EXTENDED_ARABIC_INDIC_NINE = '\u06F9'

private val CITATION_MARKER = Regex("\\[\\d+]")
private val SPACE_BEFORE_PUNCTUATION = Regex("[ \\t]+([،,.!?؛:])")

private const val BIO_COLLAPSED_LINES = 6

private val AVATAR_SIZE = 96.dp
private val COLUMN_MIN_WIDTH = 110.dp
private const val PERSON_SKELETON_CREDITS = 6
