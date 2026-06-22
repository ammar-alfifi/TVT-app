package com.ammar.tvtracker.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.model.MediaType
import com.ammar.tvtracker.core.util.TVTrackerLogger
import com.ammar.tvtracker.navigation.PersonSearchData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onMediaClick: (MediaItem) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        val (personId, personName) = PersonSearchData.consume()
        if (personId != null) {
            viewModel.setPersonSearch(personId, personName)
        } else if (personName.isNotBlank()) {
            viewModel.setInitialQuery(personName)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(start = 16.dp, top = 16.dp, end = 16.dp),
    ) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = uiState.query,
                    onQueryChange = viewModel::onQuery,
                    onSearch = { viewModel.onQuery(uiState.query) },
                    expanded = false,
                    onExpandedChange = {},
                    placeholder = { Text("ابحث عن فيلم أو مسلسل...") },
                    trailingIcon = {
                        if (uiState.query.isNotEmpty()) {
                            IconButton(onClick = viewModel::clear) {
                                Icon(Icons.Filled.Clear, contentDescription = "مسح")
                            }
                        }
                    },
                )
            },
            expanded = false,
            onExpandedChange = {},
            modifier = Modifier.fillMaxWidth(),
        ) {}

        Spacer(Modifier.height(8.dp))

        when {
            uiState.isSearching && uiState.results.isEmpty() && !uiState.isError -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (uiState.personName.isNotEmpty()) "جاري تحميل الأعمال..."
                            else "جاري البحث...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            uiState.isError && uiState.results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("تعذر إكمال البحث", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Text("يرجى التحقق من اتصالك وحاول مجدداً", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            uiState.query.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("ابحث عن أفلام ومسلسلات", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> SearchResults(uiState, viewModel::loadMore, onMediaClick)
        }
    }
}

@Composable
private fun SearchResults(
    uiState: SearchUiState,
    onLoadMore: () -> Unit,
    onMediaClick: (MediaItem) -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, uiState.isLoadingMore) {
        if (nearEnd && !uiState.isLoadingMore && uiState.results.isNotEmpty()) {
            TVTrackerLogger.d("SearchResults: nearEnd triggered, calling onLoadMore")
            onLoadMore()
        }
    }

    if (uiState.results.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("لا توجد نتائج", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "search_count") {
            val header = if (uiState.personName.isNotEmpty()) {
                "أعمال ${uiState.personName}: ${uiState.results.count()}"
            } else if (uiState.query.isNotEmpty()) {
                "نتائج البحث عن \"${uiState.query}\": ${uiState.results.count()}"
            } else {
                "${uiState.results.count()} نتيجة"
            }
            Text(
                text = header,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        items(uiState.results) { item ->
            MediaSearchRow(item, onClick = { onMediaClick(item) })
        }
        if (uiState.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun MediaSearchRow(
    item: MediaItem,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.posterPath,
            contentDescription = item.title,
            modifier = Modifier.width(60.dp).height(90.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text = item.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
            if (!item.overview.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(text = item.overview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = item.releaseDate?.take(4) ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text = if (item.mediaType == MediaType.MOVIE) "فيلم" else "مسلسل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
