package com.ammar.tvtracker.listdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import androidx.hilt.navigation.compose.hiltViewModel

import coil3.compose.AsyncImage
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.ammar.tvtracker.core.database.entity.ItemKey
import com.ammar.tvtracker.core.ui.theme.StarIcon
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import com.ammar.tvtracker.listdetail.ListDetailRepository.PickerItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListDetailScreen(
    listId: String,
    onBack: () -> Unit = {},
    viewModel: ListDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDetailsEditor by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var deleteConfirm by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(listId) {
        viewModel.loadList(listId)
    }

    LaunchedEffect(Unit) {
        viewModel.renameSuccess.collect { showRenameDialog = false }
    }

    // Rename dialog
    if (showRenameDialog) {
        val errorMessage = state.errorMessage
        AlertDialog(
            onDismissRequest = {
                showRenameDialog = false
                viewModel.clearError()
            },
            title = { Text("ط¥ط¹ط§ط¯ط© طھط³ظ…ظٹط© ط§ظ„ظ‚ط§ط¦ظ…ط©") },
            text = {
                Column {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text("ط§ظ„ط§ط³ظ…") },
                        singleLine = true,
                        isError = errorMessage != null,
                    )
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameText.isNotBlank()) {
                        viewModel.renameList(renameText.trim())
                    }
                }) { Text("ط­ظپط¸") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRenameDialog = false
                    viewModel.clearError()
                }) { Text("ط¥ظ„ط؛ط§ط،") }
            },
        )
    }

    // Details editor dialog
    if (showDetailsEditor) {
        DetailsEditorDialog(
            currentJson = state.list?.detailsJson ?: "{}",
            contentType = state.list?.contentType ?: "series",
            onDismiss = { showDetailsEditor = false },
            onSave = { json ->
                viewModel.updateDetails(json)
                showDetailsEditor = false
            },
        )
    }

    // Delete confirmation
    if (deleteConfirm != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirm = null },
            title = { Text("ط­ط°ظپ ط§ظ„ط¹ظ†طµط±") },
            text = { Text("ظ‡ظ„ ط£ظ†طھ ظ…طھط£ظƒط¯ ظ…ظ† ط­ط°ظپ ظ‡ط°ط§ ط§ظ„ط¹ظ†طµط±طں") },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirm?.toIntOrNull()?.let { viewModel.removeItem(it) }
                    deleteConfirm = null
                }) { Text("ط­ط°ظپ", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = null }) { Text("ط¥ظ„ط؛ط§ط،") }
            },
        )
    }

    // Rating dialog
    val ratingState by viewModel.ratingState.collectAsState()
    ratingState?.let { rs ->
        FavoritePopup(
            currentRating = rs.currentRating,
            isLiked = rs.isLiked,
            currentReview = rs.currentReview,
            watchedDate = rs.watchedDate,
            onDismiss = { viewModel.closeRating() },
            onSave = { rating, liked, review, date ->
                viewModel.saveRating(rating, liked, review, date)
            },
            onDelete = { viewModel.deleteRating() },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = state.list?.name ?: "ط§ظ„ظ‚ط§ط¦ظ…ط©",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (state.list != null) {
                            val count = state.items.size
                            Text(
                                text = "${state.list!!.viewType} â€” ${state.list!!.contentType} â€” $count ط¹ظ†طµط±",
                                style = MaterialTheme.typography.bodyLarge,
                                color = CinematiqueColors.SlateSilver,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ط¹ظˆط¯ط©")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        renameText = state.list?.name ?: ""
                        showRenameDialog = true
                    }) { Icon(Icons.Default.Edit, contentDescription = "ط¥ط¹ط§ط¯ط© طھط³ظ…ظٹط©") }
                    IconButton(onClick = { showDetailsEditor = true }) {
                        Icon(Icons.Default.Tune, contentDescription = "طھط¹ط¯ظٹظ„ ط§ظ„طھظپط§طµظٹظ„")
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "ط¥ط¶ط§ظپط© ط¹ظ†طµط±")
                    }
                },
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                state.isLoading -> {
                    ListDetailSkeleton(viewType = state.list?.viewType ?: "cards")
                }
                state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "ظ„ط§ طھظˆط¬ط¯ ط¹ظ†ط§طµط± ظپظٹ ظ‡ط°ظ‡ ط§ظ„ظ‚ط§ط¦ظ…ط©",
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinematiqueColors.SlateSilver,
                        )
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(onClick = { showAddDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ط¥ط¶ط§ظپط© ط¹ظ†ط§طµط±")
                        }
                    }
                }
                else -> {
                    val viewType = state.list?.viewType ?: "cards"
                    val config = DetailsConfig.fromJson(state.list?.detailsJson ?: "{}")

                    if (viewType == "list") {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(state.items, key = { index, _ -> index }) { index, item ->
                                val ratingData = state.personalRatings[item.key.encode()]
                                ListItemRow(
                                    item = item,
                                    config = config,
                                    index = index,
                                    ratingData = ratingData,
                                    onClick = { if (config.personalRating) viewModel.openRating(item) },
                                    onDelete = { deleteConfirm = index.toString() },
                                    onMoveUp = if (index > 0) {{ viewModel.moveItem(index, index - 1) }} else null,
                                    onMoveDown = if (index < state.items.lastIndex) {{ viewModel.moveItem(index, index + 1) }} else null,
                                    onChangePoster = { viewModel.loadAlternativePosters(item) },
                                    onChangeSecondaryPoster = if (item.mediaType == "episode") {{ viewModel.loadAlternativeSecondaryPosters(item) }} else null,
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(state.items, key = { index, _ -> index }) { index, item ->
                                val ratingData = state.personalRatings[item.key.encode()]
                                ListItemCard(
                                    item = item,
                                    config = config,
                                    index = index,
                                    ratingData = ratingData,
                                    onClick = { if (config.personalRating) viewModel.openRating(item) },
                                    onDelete = { deleteConfirm = index.toString() },
                                    onMoveUp = if (index > 0) {{ viewModel.moveItem(index, index - 1) }} else null,
                                    onMoveDown = if (index < state.items.lastIndex) {{ viewModel.moveItem(index, index + 1) }} else null,
                                    onChangePoster = { viewModel.loadAlternativePosters(item) },
                                    onChangeSecondaryPoster = if (item.mediaType == "episode") {{ viewModel.loadAlternativeSecondaryPosters(item) }} else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Poster picker dialog
    val posterPicker by viewModel.posterPickerState.collectAsState()
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.uploadAndSetCustomPoster(it) }
    }
    posterPicker?.let { pp ->
        PosterPickerDialog(
            posters = pp.posters,
            isLoading = pp.isLoading,
            showWorkPostersLink = pp.showWorkPostersLink && !pp.workPostersLoaded,
            isCustom = pp.isCustomPoster,
            onSelect = { viewModel.setCustomPoster(it) },
            onRemove = if (pp.isCustomPoster) {{ viewModel.removeCustomPoster() }} else null,
            onLoadWorkPosters = { viewModel.loadWorkPosters() },
            onUploadImage = { uploadLauncher.launch("image/*") },
            onDismiss = { viewModel.closePosterPicker() },
            currentPoster = pp.currentPosterUrl,
        )
    }

    // Secondary poster picker dialog
    val secondaryPosterPicker by viewModel.secondaryPosterPickerState.collectAsState()
    secondaryPosterPicker?.let { sp ->
        SecondaryPosterPickerDialog(
            posters = sp.posters,
            isLoading = sp.isLoading,
            hasCurrent = sp.hasCurrentSecondary,
            currentSecondaryUrl = sp.currentSecondaryUrl,
            onSelect = { url ->
                if (url == sp.currentSecondaryUrl) {
                    viewModel.removeCustomSecondaryPoster()
                } else {
                    viewModel.setCustomSecondaryPoster(url)
                }
            },
            onRemove = if (sp.hasCurrentSecondary) {{ viewModel.removeCustomSecondaryPoster() }} else null,
            onDismiss = { viewModel.closeSecondaryPosterPicker() },
        )
    }

    // Add items bottom sheet
    if (showAddDialog) {
        AddItemSheet(
            contentType = state.list?.contentType ?: "series",
            onDismiss = { showAddDialog = false },
            onAdd = { key ->
                viewModel.addItem(key)
                showAddDialog = false
            },
        )
    }
}

// â”€â”€ Rating Dialog â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun FavoritePopup(
    currentRating: Float?,
    isLiked: Boolean,
    currentReview: String?,
    watchedDate: String?,
    onDismiss: () -> Unit,
    onSave: (rating: Float, liked: Boolean, review: String?, date: String?) -> Unit,
    onDelete: () -> Unit,
) {
    var reviewed by remember { mutableStateOf(currentRating != null) }
    var liked by remember { mutableStateOf(isLiked) }
    var rating by remember { mutableFloatStateOf(currentRating ?: 0f) }
    var reviewText by remember { mutableStateOf(currentReview ?: "") }
    var dateText by remember { mutableStateOf(watchedDate ?: "") }
    val dateFormat = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CinematiqueColors.ElevatedSlate),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "ط¥ط؛ظ„ط§ظ‚", modifier = Modifier.size(20.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    ToggleButton(selected = reviewed, icon = Icons.Default.CheckCircle, label = "ط´ط§ظ‡ط¯طھظ‡") { reviewed = !reviewed; if (!reviewed) dateText = "" }
                    ToggleButton(selected = liked, icon = Icons.Default.Favorite, label = "ط£ط¹ط¬ط¨ظ†ظٹ") { liked = !liked }
                }

                Spacer(Modifier.height(12.dp))

                if (reviewed) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.DateRange, contentDescription = null, tint = CinematiqueColors.SlateSilver, modifier = Modifier.size(16.dp))
                        Text("طھط§ط±ظٹط® ط§ظ„ظ…ط´ط§ظ‡ط¯ط©", style = MaterialTheme.typography.bodyLarge, color = CinematiqueColors.SlateSilver)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val now = java.util.Date()
                            dateText = dateFormat.format(now)
                        }) {
                            Text(dateText.ifEmpty { "ط§ظ„ظٹظˆظ…" }, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Text("طھظ‚ظٹظٹظ…ظƒ", style = MaterialTheme.typography.bodyLarge, color = CinematiqueColors.SlateSilver)
                Spacer(Modifier.height(4.dp))

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: continue
                                    if (change.pressed) {
                                        val w = size.width.toFloat()
                                        val slotW = w / 5f
                                        val posFromLeft = (change.position.x / slotW).toInt().coerceIn(0, 4)
                                        val localX = change.position.x - posFromLeft * slotW
                                        val fraction = (localX / slotW).coerceIn(0f, 1f)
                                        val raw = (5 - posFromLeft) * 2f - fraction * 2f
                                        rating = ((raw / 0.5f).roundToInt() * 0.5f).coerceIn(0f, 10f)
                                        change.consume()
                                    }
                                }
                            }
                        },
                    ) {
                        val starsVal = rating / 2f
                        repeat(5) { i ->
                            val remaining = starsVal - i
                            StarIcon(fillFraction = remaining.coerceIn(0f, 1f), size = 40.dp)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${String.format(java.util.Locale.US, "%.1f", rating)} / 10",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinematiqueColors.ActiveAccent,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = reviewText,
                    onValueChange = { reviewText = it },
                    label = { Text("ط§ظƒطھط¨ ظ…ط±ط§ط¬ط¹طھظƒ ظ‡ظ†ط§ (ط§ط®طھظٹط§ط±ظٹ)...") },
                    modifier = Modifier.fillMaxWidth().height(100.dp),
                    shape = RoundedCornerShape(12.dp),
                )

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    if (currentRating != null || reviewed || reviewText.isNotBlank() || liked) {
                        OutlinedButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ط­ط°ظپ")
                        }
                    }
                    Button(onClick = { onSave(rating, liked, reviewText.ifBlank { null }, dateText.ifBlank { null }) }) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ط­ظپط¸ ط§ظ„طھط؛ظٹظٹط±ط§طھ")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleButton(selected: Boolean, icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) CinematiqueColors.ActiveAccent.copy(alpha = 0.15f) else CinematiqueColors.InteractiveGray,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}



// â”€â”€ Card View â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun ListItemCard(
    item: ListItemData,
    config: DetailsConfig,
    index: Int,
    ratingData: PersonalRatingData?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onChangePoster: (() -> Unit)? = null,
    onChangeSecondaryPoster: (() -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = CinematiqueColors.SmokedGlass,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column {
            val hasInfo = hasCardInfo(item, config, ratingData)

            // Poster
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (item.mediaType == "episode" && item.secondaryPosterUrl == null) 2.3f / 3f else 2f / 3f)
                    .clip(RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (hasInfo) 0.dp else 14.dp,
                        bottomEnd = if (hasInfo) 0.dp else 14.dp,
                    )),
            ) {
                if (item.mediaType == "episode" && item.posterUrl != null && item.secondaryPosterUrl != null) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxWidth().weight(0.6f),
                            contentScale = ContentScale.Crop,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.4f)
                                .background(Color.Black.copy(alpha = 0.06f)),
                        ) {
                            AsyncImage(
                                model = item.secondaryPosterUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                } else if (item.posterUrl != null) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CinematiqueColors.InteractiveGray),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (item.mediaType == "character") Icons.Default.Person else Icons.Default.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = CinematiqueColors.SlateSilver.copy(alpha = 0.4f),
                        )
                    }
                }

                // Actions menu overlay
                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "ط®ظٹط§ط±ط§طھ", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (onMoveUp != null) {
                            DropdownMenuItem(
                                text = { Text("ظ†ظ‚ظ„ ظ„ظ„ط£ط¹ظ„ظ‰") },
                                onClick = { showMenu = false; onMoveUp() },
                                leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null) },
                            )
                        }
                        if (onMoveDown != null) {
                            DropdownMenuItem(
                                text = { Text("ظ†ظ‚ظ„ ظ„ظ„ط£ط³ظپظ„") },
                                onClick = { showMenu = false; onMoveDown() },
                                leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                            )
                        }
                        if (onChangePoster != null) {
                            DropdownMenuItem(
                                text = { Text("طھط؛ظٹظٹط± ط§ظ„ط¨ظˆط³طھط±") },
                                onClick = { showMenu = false; onChangePoster() },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            )
                        }
                        if (onChangeSecondaryPoster != null) {
                            DropdownMenuItem(
                                text = { Text("طھط؛ظٹظٹط± ط§ظ„ط¨ظˆط³طھط± ط§ظ„ط¥ط¶ط§ظپظٹ") },
                                onClick = { showMenu = false; onChangeSecondaryPoster() },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            )
                        }
                        if (onMoveUp != null || onMoveDown != null || onChangePoster != null || onChangeSecondaryPoster != null) {
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("ط­ط°ظپ", color = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; onDelete() },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        )
                    }
                }
            }

            // Info (only if there's anything to show)
            if (hasInfo) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                // Series name (for episodes)
                if (config.showSeriesName && item.seriesName != null && item.mediaType == "episode") {
                    Text(
                        text = item.seriesName,
                        style = MaterialTheme.typography.labelSmall,
                        color = CinematiqueColors.ActiveAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Character items (title logic matches website)
                if (item.mediaType == "character") {
                    val hasCharName = config.characterName && item.characterName != null
                    val hasActorName = config.actorName && item.actorName != null
                    val hasWorkName = config.characterWorkName && item.workName != null

                    val charTitle = when {
                        hasCharName -> item.characterName
                        hasActorName -> item.actorName
                        else -> ""
                    }

                    if (charTitle.isNotEmpty()) {
                        Text(
                            text = charTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hasWorkName) {
                        Text(
                            text = "ظپظٹ ${item.workName}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinematiqueColors.SlateSilver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hasActorName && hasCharName) {
                        Text(
                            text = item.actorName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = CinematiqueColors.ActiveAccent,
                        )
                    }
                } else if (config.title && item.title.isNotEmpty()) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Genres as chips under title
                if (config.genres && item.genres.isNotEmpty()) {
                    GenresChips(genres = item.genres)
                }

                // Season / Episode numbers
                if (item.mediaType == "episode" && (config.seasonNumber || config.episodeNumber)) {
                    val epLabel = buildString {
                        if (config.seasonNumber && item.seasonNumber != null) append("S${"%02d".format(item.seasonNumber)}")
                        if (config.seasonNumber && config.episodeNumber && item.seasonNumber != null && item.episodeNumber != null) append(" ")
                        if (config.episodeNumber && item.episodeNumber != null) append("E${"%02d".format(item.episodeNumber)}")
                    }
                    if (epLabel.isNotEmpty()) {
                        Text(
                            text = epLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = CinematiqueColors.SlateSilver,
                        )
                    }
                }

                // Season number only
                if (item.mediaType == "season" && config.seasonNumber && item.seasonNumber != null) {
                    Text(
                        text = "ط§ظ„ظ…ظˆط³ظ… ${item.seasonNumber}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CinematiqueColors.SlateSilver,
                    )
                }

                // Web-style personal rating badge
                if (config.personalRating && ratingData != null && ratingData.rating > 0f) {
                    PersonalRatingBadge(
                        rating = ratingData.rating,
                        isLiked = ratingData.isLiked,
                        review = ratingData.review,
                    )
                }

                // Summary
                if (config.summary && !item.overview.isNullOrEmpty()) {
                    Text(
                        text = item.overview.take(100) + if (item.overview.length > 100) "..." else "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinematiqueColors.SlateSilver.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(4.dp))

                // Stats bar
                StatsBar(
                    item = item,
                    config = config,
                    index = index,
                )
            }
            }
        }
    }
}

// â”€â”€ List View â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun ListItemRow(
    item: ListItemData,
    config: DetailsConfig,
    index: Int,
    ratingData: PersonalRatingData?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onChangePoster: (() -> Unit)? = null,
    onChangeSecondaryPoster: (() -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = CinematiqueColors.SmokedGlass,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        val hasInfo = hasCardInfo(item, config, ratingData)
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            // Poster
            Box(
                modifier = Modifier
                    .width(100.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(
                        topStart = 14.dp,
                        bottomStart = 14.dp,
                        topEnd = if (hasInfo) 0.dp else 14.dp,
                        bottomEnd = if (hasInfo) 0.dp else 14.dp,
                    )),
            ) {
                if (item.mediaType == "episode" && item.posterUrl != null && item.secondaryPosterUrl != null) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxWidth().weight(0.6f),
                            contentScale = ContentScale.Crop,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.4f)
                                .background(Color.Black.copy(alpha = 0.06f)),
                        ) {
                            AsyncImage(
                                model = item.secondaryPosterUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                } else if (item.posterUrl != null) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CinematiqueColors.InteractiveGray),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (item.mediaType == "character") Icons.Default.Person else Icons.Default.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = CinematiqueColors.SlateSilver.copy(alpha = 0.4f),
                        )
                    }
                }
            }

            // Info
            if (hasInfo) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                if (config.showSeriesName && item.seriesName != null && item.mediaType == "episode") {
                    Text(
                        text = item.seriesName,
                        style = MaterialTheme.typography.labelSmall,
                        color = CinematiqueColors.ActiveAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Character items (title logic matches website)
                if (item.mediaType == "character") {
                    val hasCharName = config.characterName && item.characterName != null
                    val hasActorName = config.actorName && item.actorName != null
                    val hasWorkName = config.characterWorkName && item.workName != null

                    val charTitle = when {
                        hasCharName -> item.characterName
                        hasActorName -> item.actorName
                        else -> ""
                    }

                    if (charTitle.isNotEmpty()) {
                        Text(
                            text = charTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hasWorkName) {
                        Text(text = "ظپظٹ ${item.workName}", style = MaterialTheme.typography.bodyLarge, color = CinematiqueColors.SlateSilver, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (hasActorName && hasCharName) {
                        Text(text = item.actorName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = CinematiqueColors.ActiveAccent)
                    }
                } else if (config.title && item.title.isNotEmpty()) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Genres as chips under title
                if (config.genres && item.genres.isNotEmpty()) {
                    GenresChips(genres = item.genres)
                }

                if (item.mediaType == "episode" && (config.seasonNumber || config.episodeNumber)) {
                    val epLabel = buildString {
                        if (config.seasonNumber && item.seasonNumber != null) append("S${"%02d".format(item.seasonNumber)}")
                        if (config.seasonNumber && config.episodeNumber && item.seasonNumber != null && item.episodeNumber != null) append(" ")
                        if (config.episodeNumber && item.episodeNumber != null) append("E${"%02d".format(item.episodeNumber)}")
                    }
                    if (epLabel.isNotEmpty()) {
                        Text(text = epLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = CinematiqueColors.SlateSilver)
                    }
                }
                if (item.mediaType == "season" && config.seasonNumber && item.seasonNumber != null) {
                    Text(text = "ط§ظ„ظ…ظˆط³ظ… ${item.seasonNumber}", style = MaterialTheme.typography.labelSmall, color = CinematiqueColors.SlateSilver)
                }

                // Web-style personal rating badge
                if (config.personalRating && ratingData != null && ratingData.rating > 0f) {
                    PersonalRatingBadge(
                        rating = ratingData.rating,
                        isLiked = ratingData.isLiked,
                        review = ratingData.review,
                    )
                }

                if (config.summary && !item.overview.isNullOrEmpty()) {
                    Text(
                        text = item.overview.take(120) + if (item.overview.length > 120) "..." else "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinematiqueColors.SlateSilver.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(2.dp))
                StatsBar(item = item, config = config, index = index)
            }
            }

            // Actions button
            Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "ط®ظٹط§ط±ط§طھ")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (onMoveUp != null) {
                        DropdownMenuItem(
                            text = { Text("ظ†ظ‚ظ„ ظ„ظ„ط£ط¹ظ„ظ‰") },
                            onClick = { showMenu = false; onMoveUp() },
                            leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null) },
                        )
                    }
                    if (onMoveDown != null) {
                        DropdownMenuItem(
                            text = { Text("ظ†ظ‚ظ„ ظ„ظ„ط£ط³ظپظ„") },
                            onClick = { showMenu = false; onMoveDown() },
                            leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                        )
                    }
                    if (onChangePoster != null) {
                        DropdownMenuItem(
                            text = { Text("طھط؛ظٹظٹط± ط§ظ„ط¨ظˆط³طھط±") },
                            onClick = { showMenu = false; onChangePoster() },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                        )
                    }
                    if (onChangeSecondaryPoster != null) {
                        DropdownMenuItem(
                            text = { Text("طھط؛ظٹظٹط± ط§ظ„ط¨ظˆط³طھط± ط§ظ„ط¥ط¶ط§ظپظٹ") },
                            onClick = { showMenu = false; onChangeSecondaryPoster() },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                        )
                    }
                    if (onMoveUp != null || onMoveDown != null || onChangePoster != null || onChangeSecondaryPoster != null) {
                        HorizontalDivider()
                    }
                    DropdownMenuItem(
                        text = { Text("ط­ط°ظپ", color = MaterialTheme.colorScheme.error) },
                        onClick = { showMenu = false; onDelete() },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    )
                }
            }
        }
    }
}

// â”€â”€ Personal Rating Badge (web-style: stars + heart + review) â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun PersonalRatingBadge(
    rating: Float,
    isLiked: Boolean,
    review: String?,
) {
    // Normalize 10-scale â†’ 5-scale for star rendering
    val ratingOn5 = rating / 2f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Heart icon (if liked) â€” shown before stars like web's order:-1
            if (isLiked) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = null,
                    tint = Color(0xFFE91E63),
                    modifier = Modifier.size(14.dp),
                )
            }

            // Stars â€” 5 stars with quarter-step precision
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (i in 1..5) {
                    val fill = (ratingOn5 - (i - 1)).coerceIn(0f, 1f)
                    StarIcon(
                        fillFraction = fill,
                        size = 12.dp,
                    )
                }
            }
        }

        // Review text
        if (!review.isNullOrEmpty()) {
            Text(
                text = review,
                style = MaterialTheme.typography.labelSmall,
                color = CinematiqueColors.SlateSilver.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// â”€â”€ Genres Chips â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun GenresChips(genres: List<String>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        genres.take(3).forEach { genre ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = CinematiqueColors.ActiveAccent.copy(alpha = 0.15f),
                tonalElevation = 0.dp,
            ) {
                Text(
                    text = genre,
                    style = MaterialTheme.typography.labelSmall,
                    color = CinematiqueColors.ActiveAccent,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1,
                )
            }
        }
        if (genres.size > 3) {
            Text(
                text = "+${genres.size - 3}",
                style = MaterialTheme.typography.labelSmall,
                color = CinematiqueColors.SlateSilver.copy(alpha = 0.6f),
            )
        }
    }
}

// â”€â”€ Helpers â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

private fun hasCardInfo(item: ListItemData, config: DetailsConfig, ratingData: PersonalRatingData?): Boolean {
    if (config.showSeriesName && item.seriesName != null && item.mediaType == "episode") return true
    if (config.title && item.title.isNotEmpty()) return true
    if (config.genres && item.genres.isNotEmpty()) return true
    if (item.mediaType == "episode" && (config.seasonNumber || config.episodeNumber)) return true
    if (item.mediaType == "season" && config.seasonNumber && item.seasonNumber != null) return true
    if (item.mediaType == "character" && config.characterName && item.characterName != null) return true
    if (item.mediaType == "character" && config.characterWorkName && item.workName != null) return true
    if (item.mediaType == "character" && config.actorName && item.actorName != null) return true
    if (config.personalRating && ratingData != null && ratingData.rating > 0f) return true
    if (config.summary && !item.overview.isNullOrEmpty()) return true
    return hasAnyStat(item, config)
}

private fun hasAnyStat(item: ListItemData, config: DetailsConfig): Boolean {
    if (config.order) return true
    if (config.rating && item.voteAverage != null) return true
    if (config.audience && item.voteCount != null) return true
    if (config.date && item.year != null) return true
    if (config.duration) {
        when (item.mediaType) {
            "movie" -> if (item.runtime != null) return true
            "episode" -> if (item.runtime != null || item.episodeRuntime != null) return true
            "tv" -> if (item.episodeRuntime != null) return true
            "character" -> if ((item.workMediaType == "movie" && item.runtime != null) || (item.workMediaType != "movie" && (item.episodeCount != null || item.episodeRuntime != null))) return true
        }
    }
    if (config.episodeCount && item.episodeCount != null && (item.mediaType == "tv" || item.mediaType == "season")) return true
    if (config.seasonCount && item.seasonCount != null && item.mediaType == "tv") return true
    if (config.network && item.networkName != null) return true
    return false
}

// â”€â”€ Stats Bar â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun StatsBar(item: ListItemData, config: DetailsConfig, index: Int) {
    val stats = mutableListOf<StatItem>()

    // Order
    if (config.order) {
        stats.add(StatItem("#${index + 1}", Color(0xFFFFB74D), Icons.Default.Tag))
    }

    // TMDB Rating
    if (config.rating && item.voteAverage != null) {
        stats.add(StatItem(
            label = "%.1f".format(item.voteAverage),
            color = CinematiqueColors.SlateSilver,
            icon = null,
            starFill = (item.voteAverage / 10f).toFloat().coerceIn(0f, 1f),
        ))
    }

    // Audience
    if (config.audience && item.voteCount != null) {
        val text = when {
            item.voteCount >= 1_000_000 -> "%.1fM".format(item.voteCount / 1_000_000f)
            item.voteCount >= 1_000 -> "%.1fK".format(item.voteCount / 1_000f)
            else -> item.voteCount.toString()
        }
        stats.add(StatItem(text, Color(0xFF66BB6A), Icons.Default.Visibility))
    }

    // Year
    if (config.date && item.year != null) {
        stats.add(StatItem(item.year, Color(0xFF64B5F6), Icons.Default.DateRange))
    }

    // Duration (for movies, episodes, seasons, and characters)
    if (config.duration) {
        val dur = when (item.mediaType) {
            "movie" -> item.runtime
            "episode" -> item.runtime ?: item.episodeRuntime
            "tv" -> item.episodeRuntime
            "season" -> item.episodeRuntime
            "character" -> if (item.workMediaType == "movie") item.runtime else if (item.episodeCount == null) item.episodeRuntime else null
            else -> null
        }
        if (dur != null) {
            stats.add(StatItem("$dur ط¯", Color(0xFF4DD0E1), Icons.Default.Timer))
        }
    }

    // Episode count (for tv characters, like website)
    if (item.mediaType == "character" && config.duration && item.workMediaType != "movie" && item.episodeCount != null) {
        stats.add(StatItem("${item.episodeCount} ط­ظ„ظ‚ط©", Color(0xFF4DD0E1), Icons.AutoMirrored.Filled.List))
    }

    // Episode count (for tv)
    if (config.episodeCount && item.episodeCount != null && (item.mediaType == "tv" || item.mediaType == "season")) {
        stats.add(StatItem("${item.episodeCount} ط­ظ„ظ‚ط©", Color(0xFFCE93D8), Icons.AutoMirrored.Filled.List))
    }

    // Season count
    if (config.seasonCount && item.seasonCount != null && item.mediaType == "tv") {
        stats.add(StatItem("${item.seasonCount} ظ…ظˆط³ظ…", Color(0xFFCE93D8), Icons.Default.Layers))
    }

    // Network
    if (config.network && item.networkName != null) {
        stats.add(StatItem(label = item.networkName, color = Color(0xFFF48FB1), icon = Icons.Default.CellTower, networkLogoUrl = item.networkLogo))
    }

    if (stats.isEmpty()) return

    // Layout: like web's series-stats grid â€” 2 columns, first item spans full if odd count
    val columns = if (stats.size == 1) 1 else 2

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // First item full width if odd count >= 3
        val firstFullWidth = stats.size >= 3 && stats.size % 2 == 1
        val remaining = if (firstFullWidth) stats.drop(1) else stats
        val subLists = remaining.chunked(columns)

        if (firstFullWidth) {
            StatChip(stats[0], fullWidth = true)
        }

        subLists.forEach { rowStats ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                rowStats.forEach { stat ->
                    StatChip(stat, modifier = Modifier.weight(1f))
                }
                if (rowStats.size < columns) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private data class StatItem(
    val label: String,
    val color: Color,
    val icon: ImageVector?,
    val starFill: Float? = null,
    val networkLogoUrl: String? = null,
)

@Composable
private fun StatChip(stat: StatItem, modifier: Modifier = Modifier, fullWidth: Boolean = false) {
    Surface(
        modifier = modifier then if (fullWidth) Modifier.fillMaxWidth() else Modifier,
        shape = RoundedCornerShape(8.dp),
        color = CinematiqueColors.InteractiveGray,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (stat.starFill != null) {
                StarIcon(
                    fillFraction = stat.starFill,
                    size = 12.dp,
                )
            } else if (stat.networkLogoUrl != null) {
                AsyncImage(
                    model = stat.networkLogoUrl,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    contentScale = ContentScale.Fit,
                )
            } else if (stat.icon != null) {
                Icon(
                    imageVector = stat.icon,
                    contentDescription = null,
                    tint = stat.color,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(Modifier.width(3.dp))
            Text(
                text = stat.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = CinematiqueColors.SlateSilver,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// â”€â”€ Skeleton Loading â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun ListDetailSkeleton(viewType: String) {
    if (viewType == "list") {
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(6) {
                ShimmerRow()
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(6) {
                ShimmerCard()
            }
        }
    }
}

@Composable
private fun ShimmerCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CinematiqueColors.SmokedGlass),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .background(CinematiqueColors.SmokedGlass),
        )
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CinematiqueColors.SmokedGlass),
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.4f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CinematiqueColors.SmokedGlass),
            )
        }
    }
}

@Composable
private fun ShimmerRow() {
    Card(
        modifier = Modifier.fillMaxWidth().height(120.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CinematiqueColors.SmokedGlass),
    ) {
        Row {
            Box(
                modifier = Modifier
                    .width(90.dp)
                    .fillMaxHeight()
                    .background(CinematiqueColors.SmokedGlass),
            )
            Column(
                modifier = Modifier.weight(1f).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CinematiqueColors.SmokedGlass),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.3f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CinematiqueColors.SmokedGlass),
                )
            }
        }
    }
}

// â”€â”€ Add Item Sheet â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun AddItemSheet(
    contentType: String,
    onDismiss: () -> Unit,
    onAdd: (ItemKey) -> Unit,
    viewModel: ListDetailViewModel = hiltViewModel(),
) {
    val searchState by viewModel.searchState.collectAsState()
    val ct = contentType.lowercase()

    LaunchedEffect(Unit) {
        viewModel.resetSearch()
    }

    AlertDialog(
        onDismissRequest = {
            when {
                searchState.pickerStep != null -> viewModel.closePicker()
                else -> onDismiss()
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (searchState.pickerStep != null) {
                    IconButton(onClick = { viewModel.closePicker() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ط±ط¬ظˆط¹")
                    }
                }
                Text(
                    text = searchState.pickerTitle ?: "ط¨ط­ط« ظˆط¥ط¶ط§ظپط©",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
            ) {
                if (searchState.pickerStep != null) {
                    // â”€â”€ Picker view â”€â”€
                    if (searchState.isLoadingPicker) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                    } else if (searchState.pickerItems.isEmpty()) {
                        Text(
                            text = "ظ„ط§ طھظˆط¬ط¯ ط¹ظ†ط§طµط±",
                            modifier = Modifier.padding(16.dp),
                            color = CinematiqueColors.SlateSilver,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(searchState.pickerItems) { item ->
                                val onClick: () -> Unit = {
                                    when (searchState.pickerStep) {
                                        PickerStep.Seasons -> {
                                            if (ct.contains("episode")) {
                                                val sn = item.key.seasonNum
                                                if (sn != null) viewModel.showEpisodes(item.key.mediaId, sn)
                                            } else {
                                                onAdd(item.key)
                                                onDismiss()
                                            }
                                        }
                                        PickerStep.Episodes -> { onAdd(item.key); onDismiss() }
                                        PickerStep.Characters -> { onAdd(item.key); onDismiss() }
                                        null -> { onAdd(item.key); onDismiss() }
                                    }
                                }
                                Surface(
                                    onClick = onClick,
                                    shape = RoundedCornerShape(8.dp),
                                    color = CinematiqueColors.SmokedGlass,
                                ) {
                                    Text(
                                        text = item.label,
                                        modifier = Modifier.padding(12.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // â”€â”€ Search view â”€â”€
                    OutlinedTextField(
                        value = searchState.query,
                        onValueChange = { viewModel.search(it) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (ct.contains("character")) "ط§ط¨ط­ط« ط¹ظ† ظ…ظ…ط«ظ„..." else "ط§ط¨ط­ط« ط¹ظ† ظ…ط³ظ„ط³ظ„ ط£ظˆ ظپظٹظ„ظ…...") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = if (searchState.query.isNotEmpty()) {
                            { IconButton(onClick = { viewModel.resetSearch() }) { Icon(Icons.Default.Clear, contentDescription = "ظ…ط³ط­") } }
                        } else null,
                    )
                    Spacer(Modifier.height(8.dp))

                    when {
                        searchState.isSearching -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator() }
                        }
                        searchState.query.isNotEmpty() && searchState.results.isEmpty() -> {
                            Text(
                                text = "ظ„ط§ طھظˆط¬ط¯ ظ†طھط§ط¦ط¬",
                                modifier = Modifier.padding(16.dp),
                                color = CinematiqueColors.SlateSilver,
                            )
                        }
                        searchState.results.isNotEmpty() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(searchState.results) { result ->
                                    SearchResultRow(
                                        item = result,
                                        onClick = {
                                            when {
                                                ct.contains("episode") || ct.contains("season") ->
                                                    viewModel.showSeasons(result.id, result.title)
                                                ct.contains("character") ->
                                                    viewModel.showCharacters(result.id, result.mediaType == "movie")
                                                else -> {
                                                    val key = if (result.mediaType == "movie") ItemKey("movie", result.id)
                                                              else ItemKey("tv", result.id)
                                                    onAdd(key)
                                                    onDismiss()
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = "ط§ط¨ط­ط« ط¹ظ† ظ…ط³ظ„ط³ظ„ ط£ظˆ ظپظٹظ„ظ… ظ„ط¥ط¶ط§ظپطھظ‡ ط¥ظ„ظ‰ ط§ظ„ظ‚ط§ط¦ظ…ط©",
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = CinematiqueColors.SlateSilver,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun SearchResultRow(item: SearchResultItem, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = CinematiqueColors.SmokedGlass,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val posterUrl = item.posterPath?.let { "https://image.tmdb.org/t/p/w92$it" }
            Box(
                modifier = Modifier
                    .size(56.dp, 80.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CinematiqueColors.InteractiveGray),
            ) {
                if (posterUrl != null) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.year != null) {
                        Text(
                            text = item.year,
                            style = MaterialTheme.typography.labelSmall,
                            color = CinematiqueColors.SlateSilver,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (item.mediaType == "movie") CinematiqueColors.ActiveAccent.copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                    ) {
                        Text(
                            text = if (item.mediaType == "movie") "ظپظٹظ„ظ…" else "ظ…ط³ظ„ط³ظ„",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

// â”€â”€ Details Editor Dialog â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun DetailsEditorDialog(
    currentJson: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    contentType: String = "series",
) {
    val config = remember(currentJson) { DetailsConfig.fromJson(currentJson) }
    var edited by remember(currentJson) { mutableStateOf(config) }
    val ct = contentType.lowercase()
    val kind = when {
        ct.contains("series") || ct.contains("tv") || ct.contains("show") -> "series"
        ct.contains("season") -> "season"
        ct.contains("episode") -> "episode"
        ct.contains("movie") -> "movie"
        ct.contains("character") -> "character"
        else -> "series"
    }
    fun showFor(kinds: String) = kinds.split(" ").any { it == kind }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("طھط¹ط¯ظٹظ„ ط§ظ„طھظپط§طµظٹظ„ ط§ظ„ظ…ط¹ط±ظˆط¶ط©") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showFor("series season episode movie")) DetailToggle("ط§ظ„ط¹ظ†ظˆط§ظ†", edited.title) { edited = edited.copy(title = it) }
                if (showFor("series season episode movie")) DetailToggle("ط§ظ„ظ…ظ„ط®طµ", edited.summary) { edited = edited.copy(summary = it) }
                if (showFor("series season episode movie")) DetailToggle("ط§ظ„طھظ‚ظٹظٹظ… ط§ظ„ط¹ط§ظ…", edited.rating) { edited = edited.copy(rating = it) }
                if (showFor("series season episode movie")) DetailToggle("ط§ظ„ط¬ظ…ظ‡ظˆط±", edited.audience) { edited = edited.copy(audience = it) }
                if (showFor("episode character movie series season")) DetailToggle("ط§ظ„ظ…ط¯ط©", edited.duration) { edited = edited.copy(duration = it) }
                DetailToggle("طھظ‚ظٹظٹظ…ظٹ", edited.personalRating) { edited = edited.copy(personalRating = it) }
                if (showFor("series season episode movie")) DetailToggle("ط§ظ„طھط§ط±ظٹط®", edited.date) { edited = edited.copy(date = it) }
                if (showFor("series movie")) DetailToggle("ط§ظ„طھطµظ†ظٹظپط§طھ", edited.genres) { edited = edited.copy(genres = it) }
                DetailToggle("ط§ظ„ط´ط¨ظƒط©", edited.network) { edited = edited.copy(network = it) }
                if (showFor("season series")) DetailToggle("ط¹ط¯ط¯ ط§ظ„ط­ظ„ظ‚ط§طھ", edited.episodeCount) { edited = edited.copy(episodeCount = it) }
                if (showFor("series")) DetailToggle("ط¹ط¯ط¯ ط§ظ„ظ…ظˆط§ط³ظ…", edited.seasonCount) { edited = edited.copy(seasonCount = it) }
                if (showFor("season")) DetailToggle("ط±ظ‚ظ… ط§ظ„ظ…ظˆط³ظ…", edited.seasonNumber) { edited = edited.copy(seasonNumber = it) }
                if (showFor("episode")) DetailToggle("ط±ظ‚ظ… ط§ظ„ط­ظ„ظ‚ط©", edited.episodeNumber) { edited = edited.copy(episodeNumber = it) }
                if (showFor("episode")) DetailToggle("ط§ط³ظ… ط§ظ„ظ…ط³ظ„ط³ظ„", edited.showSeriesName) { edited = edited.copy(showSeriesName = it) }
                if (showFor("season episode")) DetailToggle("طµظˆط±ط© ط«ط§ط¨طھط© (still)", edited.still) { edited = edited.copy(still = it) }
                DetailToggle("ط§ظ„طھط±طھظٹط¨ ط¨ط§ظ„ط£ط±ظ‚ط§ظ…", edited.order) { edited = edited.copy(order = it) }
                if (showFor("character")) DetailToggle("ط§ط³ظ… ط§ظ„ط´ط®طµظٹط©", edited.characterName) { edited = edited.copy(characterName = it) }
                if (showFor("character")) DetailToggle("ط§ط³ظ… ط§ظ„ط¹ظ…ظ„ (ط§ظ„ط´ط®طµظٹط©)", edited.characterWorkName) { edited = edited.copy(characterWorkName = it) }
                if (showFor("character")) DetailToggle("ط§ط³ظ… ط§ظ„ظ…ظ…ط«ظ„", edited.actorName) { edited = edited.copy(actorName = it) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val json = buildJsonString(edited, currentJson)
                onSave(json)
            }) { Text("ط­ظپط¸") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ط¥ظ„ط؛ط§ط،") }
        },
    )
}

@Composable
private fun DetailToggle(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    if (checked) CinematiqueColors.ActiveAccent
                    else CinematiqueColors.ElevatedSlate,
                    RoundedCornerShape(4.dp),
                )
                .border(
                    1.5.dp,
                    if (checked) CinematiqueColors.ActiveAccent
                    else CinematiqueColors.SlateSilver.copy(alpha = 0.5f),
                    RoundedCornerShape(4.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = CinematiqueColors.CosmicBlack,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun buildJsonString(config: DetailsConfig, existingJson: String = "{}"): String {
    val preserved = try {
        val obj = Json.parseToJsonElement(existingJson).jsonObject
        val cp = obj["customPosters"]
        val csp = obj["customSecondaryPosters"]
        val parts = mutableListOf<String>()
        if (cp != null) parts.add("\"customPosters\":$cp")
        if (csp != null) parts.add("\"customSecondaryPosters\":$csp")
        if (parts.isEmpty()) "" else "," + parts.joinToString(",")
    } catch (_: Exception) { "" }

    return buildString {
        append("{")
        append("\"title\":${config.title},")
        append("\"summary\":${config.summary},")
        append("\"rating\":${config.rating},")
        append("\"audience\":${config.audience},")
        append("\"duration\":${config.duration},")
        append("\"personalRating\":${config.personalRating},")
        append("\"date\":${config.date},")
        append("\"genres\":${config.genres},")
        append("\"network\":${config.network},")
        append("\"seasonNumber\":${config.seasonNumber},")
        append("\"episodeNumber\":${config.episodeNumber},")
        append("\"showSeriesName\":${config.showSeriesName},")
        append("\"episodeCount\":${config.episodeCount},")
        append("\"seasonCount\":${config.seasonCount},")
        append("\"order\":${config.order},")
        append("\"characterName\":${config.characterName},")
        append("\"characterWorkName\":${config.characterWorkName},")
        append("\"actorName\":${config.actorName},")
        append("\"still\":${config.still}")
        append(preserved)
        append("}")
    }
}

// â”€â”€ Poster Picker Dialog â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun PosterPickerDialog(
    posters: List<String>,
    isLoading: Boolean,
    showWorkPostersLink: Boolean = false,
    isCustom: Boolean = false,
    onSelect: (String) -> Unit,
    onRemove: (() -> Unit)? = null,
    onLoadWorkPosters: () -> Unit = {},
    onUploadImage: () -> Unit = {},
    onDismiss: () -> Unit,
    currentPoster: String? = null,
) {
    var customUrl by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CinematiqueColors.ElevatedSlate),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("ط§ط®طھط± ط§ظ„ط¨ظˆط³طھط± ط§ظ„ط£ط³ط§ط³ظٹ", style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "ط¥ط؛ظ„ط§ظ‚")
                    }
                }

                if (isCustom && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ط¥ط²ط§ظ„ط© ط§ظ„ط¨ظˆط³طھط± ط§ظ„ظ…ط®طµطµ")
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else if (posters.isEmpty()) {
                    Text(
                        text = "ظ„ط§ طھظˆط¬ط¯ ط¨ظˆط³طھط±ط§طھ ط¨ط¯ظٹظ„ط©",
                        modifier = Modifier.padding(24.dp),
                        color = CinematiqueColors.SlateSilver,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(posters) { url ->
                            val isCurrent = currentPoster != null && url == currentPoster
                            Box(modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelect(url) }
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .background(
                                                CinematiqueColors.ActiveAccent,
                                                shape = RoundedCornerShape(bottomStart = 8.dp),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            "ط§ظ„ط­ط§ظ„ظٹ",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CinematiqueColors.CosmicBlack,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showWorkPostersLink) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onLoadWorkPosters) {
                        Text("ظ‡ظ„ طھط±ظٹط¯ طھط­ظ…ظٹظ„ طµظˆط± ظ„ظ„ط¹ظ…ظ„طں", color = CinematiqueColors.ActiveAccent)
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = onUploadImage) {
                            Icon(Icons.Default.Upload, contentDescription = "ط±ظپط¹ طµظˆط±ط© ظ…ظ† ط§ظ„ط¬ظ‡ط§ط²")
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { if (customUrl.isNotBlank()) onSelect(customUrl.trim()) },
                    enabled = customUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("طھط·ط¨ظٹظ‚ ط§ظ„ط¨ظˆط³طھط± ط§ظ„ظ…ط®طµطµ")
                }
            }
        }
    }
}

// â”€â”€ Secondary Poster Picker Dialog â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
private fun SecondaryPosterPickerDialog(
    posters: List<String>,
    isLoading: Boolean,
    hasCurrent: Boolean,
    currentSecondaryUrl: String? = null,
    onSelect: (String) -> Unit,
    onRemove: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CinematiqueColors.ElevatedSlate),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("ط§ط®طھط± ط§ظ„ط¨ظˆط³طھط± ط§ظ„ط¥ط¶ط§ظپظٹ", style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "ط¥ط؛ظ„ط§ظ‚")
                    }
                }

                if (hasCurrent && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ط¥ط²ط§ظ„ط© ط§ظ„ط¨ظˆط³طھط± ط§ظ„ط¥ط¶ط§ظپظٹ")
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else if (posters.isEmpty()) {
                    Text(
                        text = "ظ„ط§ طھظˆط¬ط¯ طµظˆط± ط¥ط¶ط§ظپظٹط© ظ…طھظˆظپط±ط©",
                        modifier = Modifier.padding(24.dp),
                        color = CinematiqueColors.SlateSilver,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(posters) { url ->
                            val isCurrent = url == currentSecondaryUrl
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelect(url) }
                                    .border(if (isCurrent) BorderStroke(2.dp, CinematiqueColors.ActiveAccent) else BorderStroke(0.dp, Color.Transparent), RoundedCornerShape(8.dp)),
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .background(
                                                CinematiqueColors.ActiveAccent,
                                                shape = RoundedCornerShape(bottomStart = 8.dp),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            "ط§ظ„ط­ط§ظ„ظٹ",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CinematiqueColors.CosmicBlack,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}



