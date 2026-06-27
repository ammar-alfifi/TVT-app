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
import androidx.compose.foundation.lazy.items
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
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import com.ammar.tvtracker.core.ui.theme.StarIcon
import com.ammar.tvtracker.core.ui.util.LazyEqualColumn
import com.ammar.tvtracker.core.ui.util.LazyEqualVerticalGrid
import com.ammar.tvtracker.core.ui.util.posterRatio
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
            title = { Text("إعادة تسمية القائمة") },
            text = {
                Column {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text("الاسم") },
                        singleLine = true,
                        isError = errorMessage != null,
                    )
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameText.isNotBlank()) {
                        viewModel.renameList(renameText.trim())
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRenameDialog = false
                    viewModel.clearError()
                }) { Text("إلغاء") }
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
            title = { Text("حذف العنصر") },
            text = { Text("هل أنت متأكد من حذف هذا العنصر؟") },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirm?.toIntOrNull()?.let { viewModel.removeItem(it) }
                    deleteConfirm = null
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = null }) { Text("إلغاء") }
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
                            text = state.list?.name ?: "القائمة",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (state.list != null) {
                            val count = state.items.size
                            Text(
                                text = "${state.list!!.viewType} — ${state.list!!.contentType} — $count عنصر",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "عودة")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        renameText = state.list?.name ?: ""
                        showRenameDialog = true
                    }) { Icon(Icons.Default.Edit, contentDescription = "إعادة تسمية") }
                    IconButton(onClick = { showDetailsEditor = true }) {
                        Icon(Icons.Default.Tune, contentDescription = "تعديل التفاصيل")
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "إضافة عنصر")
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
                            text = "لا توجد عناصر في هذه القائمة",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(CinematiqueSpacing.sm))
                        FilledTonalButton(onClick = { showAddDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(CinematiqueSpacing.xs))
                            Text("إضافة عناصر")
                        }
                    }
                }
                else -> {
                    val viewType = state.list?.viewType ?: "cards"
                    val config = DetailsConfig.fromJson(state.list?.detailsJson ?: "{}")

                    if (viewType == "list") {
                        LazyEqualColumn(
                            items = state.items,
                            contentPadding = PaddingValues(CinematiqueSpacing.md),
                            verticalSpacing = CinematiqueSpacing.md,
                        ) { index, item ->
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
                    } else {
                        LazyEqualVerticalGrid(
                            columns = 2,
                            items = state.items,
                            contentPadding = PaddingValues(CinematiqueSpacing.md),
                            horizontalSpacing = CinematiqueSpacing.sm,
                            verticalSpacing = CinematiqueSpacing.md,
                            userScrollEnabled = true,
                        ) { index, item ->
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

// ── Rating Dialog ──────────────────────────────────────────────────────────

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
            shape = RoundedCornerShape(CinematiqueShapes.cardRadius),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(CinematiqueSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(20.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm, Alignment.CenterHorizontally),
                ) {
                    ToggleButton(selected = reviewed, icon = Icons.Default.CheckCircle, label = "شاهدته") { reviewed = !reviewed; if (!reviewed) dateText = "" }
                    ToggleButton(selected = liked, icon = Icons.Default.Favorite, label = "أعجبني") { liked = !liked }
                }

                Spacer(Modifier.height(CinematiqueSpacing.md))

                if (reviewed) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                    ) {
                        Icon(Icons.Default.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Text("تاريخ المشاهدة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val now = java.util.Date()
                            dateText = dateFormat.format(now)
                        }) {
                            Text(dateText.ifEmpty { "اليوم" }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(CinematiqueSpacing.sm))
                }

                Text("تقييمك", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(CinematiqueSpacing.xs))

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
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
                Spacer(Modifier.height(CinematiqueSpacing.xs))
                Text(
                    "${String.format(java.util.Locale.US, "%.1f", rating)} / 10",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                Spacer(Modifier.height(CinematiqueSpacing.md))

                OutlinedTextField(
                    value = reviewText,
                    onValueChange = { reviewText = it },
                    label = { Text("اكتب مراجعتك هنا (اختياري)...") },
                    modifier = Modifier.fillMaxWidth().height(100.dp),
        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
                )

                Spacer(Modifier.height(CinematiqueSpacing.lg))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.md, Alignment.CenterHorizontally),
                ) {
                    if (currentRating != null || reviewed || reviewText.isNotBlank() || liked) {
                        OutlinedButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(CinematiqueSpacing.xs))
                            Text("حذف")
                        }
                    }
                    Button(onClick = { onSave(rating, liked, reviewText.ifBlank { null }, dateText.ifBlank { null }) }) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(CinematiqueSpacing.xs))
                        Text("حفظ التغييرات")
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
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
        modifier = Modifier.padding(horizontal = CinematiqueSpacing.md, vertical = CinematiqueSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}



// ── Card View ──────────────────────────────────────────────────────────────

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
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        val hasInfo = hasCardInfo(item, config, ratingData)
        Column(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = if (hasInfo) Arrangement.Top else Arrangement.Center,
        ) {
            // Poster
            val posterModifier = if (hasInfo) {
                Modifier
                    .fillMaxWidth()
                    .posterRatio()
                    .clip(RoundedCornerShape(
                        topStart = CinematiqueShapes.posterRadius,
                        topEnd = CinematiqueShapes.posterRadius,
                        bottomStart = 0.dp,
                        bottomEnd = 0.dp,
                    ))
            } else {
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(CinematiqueShapes.posterRadius))
            }
            Box(modifier = posterModifier) {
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
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (item.mediaType == "character") Icons.Default.Person else Icons.Default.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        )
                    }
                }

                // Actions menu overlay
                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "خيارات", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (onMoveUp != null) {
                            DropdownMenuItem(
                                text = { Text("نقل للأعلى") },
                                onClick = { showMenu = false; onMoveUp() },
                                leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null) },
                            )
                        }
                        if (onMoveDown != null) {
                            DropdownMenuItem(
                                text = { Text("نقل للأسفل") },
                                onClick = { showMenu = false; onMoveDown() },
                                leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                            )
                        }
                        if (onChangePoster != null) {
                            DropdownMenuItem(
                                text = { Text("تغيير البوستر") },
                                onClick = { showMenu = false; onChangePoster() },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            )
                        }
                        if (onChangeSecondaryPoster != null) {
                            DropdownMenuItem(
                                text = { Text("تغيير البوستر الإضافي") },
                                onClick = { showMenu = false; onChangeSecondaryPoster() },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            )
                        }
                        if (onMoveUp != null || onMoveDown != null || onChangePoster != null || onChangeSecondaryPoster != null) {
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; onDelete() },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        )
                    }
                }
            }

            // Info (only if there's anything to show)
            if (hasInfo) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(CinematiqueSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
                ) {
                // Series name (for episodes)
                if (config.showSeriesName && item.seriesName != null && item.mediaType == "episode") {
                    Text(
                        text = item.seriesName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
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
                            text = "في ${item.workName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            color = MaterialTheme.colorScheme.primary,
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

                Spacer(modifier = Modifier.weight(1f))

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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Season number only
                if (item.mediaType == "season" && config.seasonNumber && item.seasonNumber != null) {
                    Text(
                        text = "الموسم ${item.seasonNumber}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(CinematiqueSpacing.xs))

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

// ── List View ──────────────────────────────────────────────────────────────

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
        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        val hasInfo = hasCardInfo(item, config, ratingData)
        Row {
            // Poster
            Box(
                modifier = Modifier
                    .width(100.dp)
                    .posterRatio()
                    .clip(RoundedCornerShape(
                        topStart = CinematiqueShapes.posterRadius,
                        bottomStart = CinematiqueShapes.posterRadius,
                        topEnd = if (hasInfo) 0.dp else CinematiqueShapes.posterRadius,
                        bottomEnd = if (hasInfo) 0.dp else CinematiqueShapes.posterRadius,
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
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (item.mediaType == "character") Icons.Default.Person else Icons.Default.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        )
                    }
                }
            }

            // Info
            if (hasInfo) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(CinematiqueSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
                ) {
                if (config.showSeriesName && item.seriesName != null && item.mediaType == "episode") {
                    Text(
                        text = item.seriesName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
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
                        Text(text = "في ${item.workName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (hasActorName && hasCharName) {
                        Text(text = item.actorName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary)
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
                        Text(text = epLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (item.mediaType == "season" && config.seasonNumber && item.seasonNumber != null) {
                    Text(text = "الموسم ${item.seasonNumber}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(CinematiqueSpacing.xs))
                StatsBar(item = item, config = config, index = index)
            }
            }

            // Actions button
            Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "خيارات")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (onMoveUp != null) {
                        DropdownMenuItem(
                            text = { Text("نقل للأعلى") },
                            onClick = { showMenu = false; onMoveUp() },
                            leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null) },
                        )
                    }
                    if (onMoveDown != null) {
                        DropdownMenuItem(
                            text = { Text("نقل للأسفل") },
                            onClick = { showMenu = false; onMoveDown() },
                            leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                        )
                    }
                    if (onChangePoster != null) {
                        DropdownMenuItem(
                            text = { Text("تغيير البوستر") },
                            onClick = { showMenu = false; onChangePoster() },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                        )
                    }
                    if (onChangeSecondaryPoster != null) {
                        DropdownMenuItem(
                            text = { Text("تغيير البوستر الإضافي") },
                            onClick = { showMenu = false; onChangeSecondaryPoster() },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                        )
                    }
                    if (onMoveUp != null || onMoveDown != null || onChangePoster != null || onChangeSecondaryPoster != null) {
                        HorizontalDivider()
                    }
                    DropdownMenuItem(
                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                        onClick = { showMenu = false; onDelete() },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    )
                }
            }
        }
    }
}

// ── Personal Rating Badge (web-style: stars + heart + review) ─────────────

@Composable
private fun PersonalRatingBadge(
    rating: Float,
    isLiked: Boolean,
    review: String?,
) {
    // Normalize 10-scale → 5-scale for star rendering
    val ratingOn5 = rating / 2f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = CinematiqueSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
        ) {
            // Heart icon (if liked) — shown before stars like web's order:-1
            if (isLiked) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = null,
                    tint = Color(0xFFE91E63),
                    modifier = Modifier.size(14.dp),
                )
            }

            // Stars — 5 stars with quarter-step precision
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
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ── Genres Chips ────────────────────────────────────────────────────────────

@Composable
private fun GenresChips(genres: List<String>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
    ) {
        genres.take(3).forEach { genre ->
            Surface(
                shape = RoundedCornerShape(CinematiqueShapes.badgeRadius),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                tonalElevation = 0.dp,
            ) {
                Text(
                    text = genre,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = CinematiqueSpacing.sm, vertical = CinematiqueSpacing.xs),
                    maxLines = 1,
                )
            }
        }
        if (genres.size > 3) {
            Text(
                text = "+${genres.size - 3}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

// ── Helpers ─────────────────────────────────────────────────────────────────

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

// ── Stats Bar ──────────────────────────────────────────────────────────────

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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            stats.add(StatItem("$dur د", Color(0xFF4DD0E1), Icons.Default.Timer))
        }
    }

    // Episode count (for tv characters, like website)
    if (item.mediaType == "character" && config.duration && item.workMediaType != "movie" && item.episodeCount != null) {
        stats.add(StatItem("${item.episodeCount} حلقة", Color(0xFF4DD0E1), Icons.AutoMirrored.Filled.List))
    }

    // Episode count (for tv)
    if (config.episodeCount && item.episodeCount != null && (item.mediaType == "tv" || item.mediaType == "season")) {
        stats.add(StatItem("${item.episodeCount} حلقة", Color(0xFFCE93D8), Icons.AutoMirrored.Filled.List))
    }

    // Season count
    if (config.seasonCount && item.seasonCount != null && item.mediaType == "tv") {
        stats.add(StatItem("${item.seasonCount} موسم", Color(0xFFCE93D8), Icons.Default.Layers))
    }

    // Network
    if (config.network && item.networkName != null) {
        stats.add(StatItem(label = item.networkName, color = Color(0xFFF48FB1), icon = Icons.Default.CellTower, networkLogoUrl = item.networkLogo))
    }

    if (stats.isEmpty()) return

    // Layout: like web's series-stats grid — 2 columns, first item spans full if odd count
    val columns = if (stats.size == 1) 1 else 2

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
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
                horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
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
        shape = RoundedCornerShape(CinematiqueShapes.metricRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CinematiqueSpacing.sm, vertical = CinematiqueSpacing.xs),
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
            Spacer(Modifier.width(CinematiqueSpacing.xs))
            Text(
                text = stat.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ── Skeleton Loading ────────────────────────────────────────────────────────

@Composable
private fun ListDetailSkeleton(viewType: String) {
    if (viewType == "list") {
        LazyColumn(
            contentPadding = PaddingValues(CinematiqueSpacing.md),
            verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.md),
        ) {
            items(6) {
                ShimmerRow()
            }
        }
    } else {
        val shimmerItems = remember { List(6) { it } }
        LazyEqualVerticalGrid(
            columns = 2,
            items = shimmerItems,
            contentPadding = PaddingValues(CinematiqueSpacing.md),
            horizontalSpacing = CinematiqueSpacing.sm,
            verticalSpacing = CinematiqueSpacing.md,
        ) { _, _ ->
            ShimmerCard()
        }
    }
}

@Composable
private fun ShimmerCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .posterRatio()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        )
        Column(modifier = Modifier.padding(CinematiqueSpacing.sm)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.4f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            )
        }
    }
}

@Composable
private fun ShimmerRow() {
    Card(
        modifier = Modifier.fillMaxWidth().height(120.dp),
        shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
    ) {
        Row {
            Box(
                modifier = Modifier
                    .width(90.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            )
            Column(
                modifier = Modifier.weight(1f).padding(CinematiqueSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.3f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                )
            }
        }
    }
}

// ── Add Item Sheet ──────────────────────────────────────────────────────────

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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                }
                Text(
                    text = searchState.pickerTitle ?: "بحث وإضافة",
                    style = MaterialTheme.typography.titleMedium,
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
                    // ── Picker view ──
                    if (searchState.isLoadingPicker) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(CinematiqueSpacing.xxl),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                    } else if (searchState.pickerItems.isEmpty()) {
                        Text(
                            text = "لا توجد عناصر",
                            modifier = Modifier.padding(CinematiqueSpacing.lg),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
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
                                    shape = RoundedCornerShape(CinematiqueShapes.metricRadius),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                ) {
                                    Text(
                                        text = item.label,
                                        modifier = Modifier.padding(CinematiqueSpacing.md),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // ── Search view ──
                    OutlinedTextField(
                        value = searchState.query,
                        onValueChange = { viewModel.search(it) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (ct.contains("character")) "ابحث عن ممثل..." else "ابحث عن مسلسل أو فيلم...") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = if (searchState.query.isNotEmpty()) {
                            { IconButton(onClick = { viewModel.resetSearch() }) { Icon(Icons.Default.Clear, contentDescription = "مسح") } }
                        } else null,
                    )
                    Spacer(Modifier.height(CinematiqueSpacing.sm))

                    when {
                        searchState.isSearching -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(CinematiqueSpacing.xxl),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator() }
                        }
                        searchState.query.isNotEmpty() && searchState.results.isEmpty() -> {
                            Text(
                                text = "لا توجد نتائج",
                                modifier = Modifier.padding(CinematiqueSpacing.lg),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        searchState.results.isNotEmpty() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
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
                                text = "ابحث عن مسلسل أو فيلم لإضافته إلى القائمة",
                                modifier = Modifier.padding(CinematiqueSpacing.lg),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        shape = RoundedCornerShape(CinematiqueShapes.metricRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(CinematiqueSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val posterUrl = item.posterPath?.let { "https://image.tmdb.org/t/p/w92$it" }
            Box(
                modifier = Modifier
                    .size(56.dp, 80.dp)
                    .clip(RoundedCornerShape(CinematiqueShapes.badgeRadius))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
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
            Spacer(Modifier.width(CinematiqueSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.year != null) {
                        Text(
                            text = item.year,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(CinematiqueShapes.badgeRadius),
                        color = if (item.mediaType == "movie") MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                    ) {
                        Text(
                            text = if (item.mediaType == "movie") "فيلم" else "مسلسل",
                            modifier = Modifier.padding(horizontal = CinematiqueSpacing.sm, vertical = CinematiqueSpacing.xs),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

// ── Details Editor Dialog ──────────────────────────────────────────────────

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
        title = { Text("تعديل التفاصيل المعروضة") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
            ) {
                if (showFor("series season episode movie")) DetailToggle("العنوان", edited.title) { edited = edited.copy(title = it) }
                if (showFor("series season episode movie")) DetailToggle("الملخص", edited.summary) { edited = edited.copy(summary = it) }
                if (showFor("series season episode movie")) DetailToggle("التقييم العام", edited.rating) { edited = edited.copy(rating = it) }
                if (showFor("series season episode movie")) DetailToggle("الجمهور", edited.audience) { edited = edited.copy(audience = it) }
                if (showFor("episode character movie series season")) DetailToggle("المدة", edited.duration) { edited = edited.copy(duration = it) }
                DetailToggle("تقييمي", edited.personalRating) { edited = edited.copy(personalRating = it) }
                if (showFor("series season episode movie")) DetailToggle("التاريخ", edited.date) { edited = edited.copy(date = it) }
                if (showFor("series movie")) DetailToggle("التصنيفات", edited.genres) { edited = edited.copy(genres = it) }
                DetailToggle("الشبكة", edited.network) { edited = edited.copy(network = it) }
                if (showFor("season series")) DetailToggle("عدد الحلقات", edited.episodeCount) { edited = edited.copy(episodeCount = it) }
                if (showFor("series")) DetailToggle("عدد المواسم", edited.seasonCount) { edited = edited.copy(seasonCount = it) }
                if (showFor("season")) DetailToggle("رقم الموسم", edited.seasonNumber) { edited = edited.copy(seasonNumber = it) }
                if (showFor("episode")) DetailToggle("رقم الحلقة", edited.episodeNumber) { edited = edited.copy(episodeNumber = it) }
                if (showFor("episode")) DetailToggle("اسم المسلسل", edited.showSeriesName) { edited = edited.copy(showSeriesName = it) }
                if (showFor("season episode")) DetailToggle("صورة ثابتة (still)", edited.still) { edited = edited.copy(still = it) }
                DetailToggle("الترتيب بالأرقام", edited.order) { edited = edited.copy(order = it) }
                if (showFor("character")) DetailToggle("اسم الشخصية", edited.characterName) { edited = edited.copy(characterName = it) }
                if (showFor("character")) DetailToggle("اسم العمل (الشخصية)", edited.characterWorkName) { edited = edited.copy(characterWorkName = it) }
                if (showFor("character")) DetailToggle("اسم الممثل", edited.actorName) { edited = edited.copy(actorName = it) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val json = buildJsonString(edited, currentJson)
                onSave(json)
            }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}

@Composable
private fun DetailToggle(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = CinematiqueSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(CinematiqueSpacing.xs))
                .background(
                    if (checked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(CinematiqueSpacing.xs),
                )
                .border(
                    1.5.dp,
                    if (checked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    RoundedCornerShape(CinematiqueSpacing.xs),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(CinematiqueSpacing.md))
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

// ── Poster Picker Dialog ────────────────────────────────────────────────────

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
            shape = RoundedCornerShape(CinematiqueShapes.cardRadius),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(CinematiqueSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("اختر البوستر الأساسي", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق")
                    }
                }

                if (isCustom && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.padding(bottom = CinematiqueSpacing.sm),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(CinematiqueSpacing.xs))
                        Text("إزالة البوستر المخصص")
                    }
                }

                Spacer(Modifier.height(CinematiqueSpacing.md))

                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else if (posters.isEmpty()) {
                    Text(
                        text = "لا توجد بوسترات بديلة",
                        modifier = Modifier.padding(CinematiqueSpacing.xl),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                    ) {
                        items(posters) { url ->
                            val isCurrent = currentPoster != null && url == currentPoster
                            Box(modifier = Modifier
                                .fillMaxWidth()
                                .posterRatio()
                                .clip(RoundedCornerShape(CinematiqueShapes.metricRadius))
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
                                                MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(bottomStart = CinematiqueShapes.metricRadius),
                                            )
                                            .padding(horizontal = CinematiqueSpacing.sm, vertical = CinematiqueSpacing.xs),
                                    ) {
                                        Text(
                                            "الحالي",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showWorkPostersLink) {
                    Spacer(Modifier.height(CinematiqueSpacing.md))
                    TextButton(onClick = onLoadWorkPosters) {
                        Text("هل تريد تحميل صور للعمل؟", color = MaterialTheme.colorScheme.primary)
                    }
                }

                Spacer(Modifier.height(CinematiqueSpacing.md))

                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = onUploadImage) {
                            Icon(Icons.Default.Upload, contentDescription = "رفع صورة من الجهاز")
                        }
                    },
                )
                Spacer(Modifier.height(CinematiqueSpacing.sm))
                Button(
                    onClick = { if (customUrl.isNotBlank()) onSelect(customUrl.trim()) },
                    enabled = customUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("تطبيق البوستر المخصص")
                }
            }
        }
    }
}

// ── Secondary Poster Picker Dialog ───────────────────────────────────────────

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
            shape = RoundedCornerShape(CinematiqueShapes.cardRadius),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(CinematiqueSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("اختر البوستر الإضافي", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق")
                    }
                }

                if (hasCurrent && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(CinematiqueSpacing.xs))
                        Text("إزالة البوستر الإضافي")
                    }
                }

                Spacer(Modifier.height(CinematiqueSpacing.md))

                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else if (posters.isEmpty()) {
                    Text(
                        text = "لا توجد صور إضافية متوفرة",
                        modifier = Modifier.padding(CinematiqueSpacing.xl),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                    ) {
                        items(posters) { url ->
                            val isCurrent = url == currentSecondaryUrl
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(CinematiqueShapes.metricRadius))
                                    .clickable { onSelect(url) }
                                    .border(if (isCurrent) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(0.dp, Color.Transparent), RoundedCornerShape(CinematiqueShapes.metricRadius)),
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .posterRatio()
                                        .clip(RoundedCornerShape(CinematiqueShapes.metricRadius)),
                                    contentScale = ContentScale.Crop,
                                )
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .background(
                                                MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(bottomStart = CinematiqueShapes.metricRadius),
                                            )
                                            .padding(horizontal = CinematiqueSpacing.sm, vertical = CinematiqueSpacing.xs),
                                    ) {
                                        Text(
                                            "الحالي",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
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
