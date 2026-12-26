package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/**
 * Trakt's "Details" sheet: real TMDB metadata and outbound links, never invented counters.
 * Parental guidance stays in its own expandable block on the screen (both entry points remain).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
fun DetailsInfoSheet(
    details: MediaDetails,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val links = buildLinks(details)
    val people = DetailsInsights.headlinePeople(details)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = TvSpacing.md, end = TvSpacing.md, bottom = TvSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            item {
                Text(
                    text = stringResource(R.string.details_info),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            details.releaseDate?.takeIf { it.isNotBlank() }?.let { date ->
                item {
                    InfoRow(
                        label = stringResource(R.string.details_info_premiered),
                        value = rememberIsoDate(date) ?: date,
                    )
                }
            }
            details.status?.takeIf { it.isNotBlank() }?.let { status ->
                item {
                    InfoRow(
                        label = stringResource(R.string.details_status),
                        value = statusLabel(status) ?: status,
                    )
                }
            }
            details.runtime?.takeIf { it > 0 }?.let { runtime ->
                item {
                    InfoRow(
                        label = stringResource(
                            if (details.isSeries) {
                                R.string.details_info_runtime_episode
                            } else {
                                R.string.details_info_runtime
                            },
                        ),
                        value = formatDuration(runtime),
                    )
                }
            }
            if (details.isSeries) {
                details.regularEpisodeTotal().takeIf { it > 0 }?.let { episodes ->
                    item {
                        // The label already names the concept: the value is the number alone,
                        // never «الحلقات: 73» repeating it in the same row.
                        InfoRow(
                            label = stringResource(R.string.details_info_episodes),
                            value = episodes.toString(),
                        )
                    }
                }
            }
            if (people.isNotEmpty()) {
                item {
                    InfoRow(
                        label = stringResource(
                            if (details.isSeries) {
                                R.string.details_info_creator
                            } else {
                                R.string.details_info_director
                            },
                        ),
                        value = people.joinToString(stringResource(R.string.details_list_separator)) { it.name },
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                    DetailRow(R.string.details_info_network, details.networks.map(WatchProvider::name))
                    DetailRow(
                        R.string.details_info_country,
                        details.countries.map { localizedPlaceName(it, country = true) },
                    )
                    DetailRow(
                        R.string.details_info_language,
                        details.languages.map { localizedPlaceName(it, country = false) },
                    )
                    DetailRow(R.string.details_info_studio, details.studios.map(WatchProvider::name))
                    DetailRow(R.string.details_info_genres, details.genres.map { genreLabel(it.id, it.name) })
                }
            }

            if (links.isNotEmpty()) {
                item {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = stringResource(R.string.details_info_links),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = TvSpacing.sm),
                    )
                }
                item {
                    LinkChips(links = links, onOpenUrl = onOpenUrl)
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun localizedPlaceName(raw: String, country: Boolean): String {
    val language = LocalConfiguration.current.locales[0].language
    if (language != "ar" || raw.isBlank()) return raw
    return remember(raw, country) {
        val english = Locale.ENGLISH
        val arabic = Locale.forLanguageTag("ar")
        val match = Locale.getAvailableLocales().firstOrNull { locale ->
            val display = if (country) {
                locale.getDisplayCountry(english)
            } else {
                locale.getDisplayLanguage(english)
            }
            display.isNotBlank() && display.equals(raw, ignoreCase = true)
        }
        val translated = match?.let { locale ->
            if (country) locale.getDisplayCountry(arabic) else locale.getDisplayLanguage(arabic)
        }
        translated?.takeIf { it.isNotBlank() } ?: raw
    }
}

@Composable
private fun DetailRow(labelRes: Int, values: List<String>) {
    if (values.isEmpty()) return
    InfoRow(
        label = stringResource(labelRes),
        value = values.distinct().joinToString(stringResource(R.string.details_list_separator)),
    )
}

@Composable
private fun LinkChips(links: List<Pair<Int, String>>, onOpenUrl: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        links.forEach { (labelRes, url) ->
            AssistChip(
                onClick = { onOpenUrl(url) },
                label = { Text(text = stringResource(labelRes)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.padding(2.dp),
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    labelColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    }
}

private fun buildLinks(details: MediaDetails): List<Pair<Int, String>> = buildList {
    details.homepage?.takeIf { it.startsWith("http") }?.let {
        add(R.string.details_info_homepage to it)
    }
    details.externalIds?.imdbId?.takeIf { it.isNotBlank() }?.let {
        add(R.string.details_info_imdb to "https://www.imdb.com/title/$it/")
    }
    details.externalIds?.facebookId?.takeIf { it.isNotBlank() }?.let {
        add(R.string.details_info_facebook to "https://www.facebook.com/$it")
    }
    details.externalIds?.instagramId?.takeIf { it.isNotBlank() }?.let {
        add(R.string.details_info_instagram to "https://www.instagram.com/$it")
    }
    details.externalIds?.twitterId?.takeIf { it.isNotBlank() }?.let {
        add(R.string.details_info_twitter to "https://x.com/$it")
    }
}
