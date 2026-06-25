package com.ammar.tvtracker.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import com.ammar.tvtracker.core.database.entity.BadgeEntity
import com.ammar.tvtracker.core.database.entity.RatingEntity
import com.ammar.tvtracker.core.database.entity.WatchLaterEntity
import com.ammar.tvtracker.core.database.entity.CustomListEntity
import com.ammar.tvtracker.core.database.entity.UserEntity
import com.ammar.tvtracker.core.ui.components.GlassmorphicSurface
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import com.ammar.tvtracker.core.ui.theme.StarIcon
import com.ammar.tvtracker.core.ui.util.symmetricPadding
import com.ammar.tvtracker.core.ui.util.uniformPadding
import com.ammar.tvtracker.core.ui.util.uniformHeight
import com.ammar.tvtracker.core.ui.util.thumbnailRatio
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
fun ProfileScreen(
    onMediaClick: (mediaType: String, mediaId: Int) -> Unit = { _, _ -> },
    onSettingsClick: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
    onListClick: (listId: String) -> Unit = {},
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    if (uiState.isLoading) {
        ProfileSkeleton()
        return
    }

    var showBadges by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameListId by remember { mutableStateOf("") }
    var renameListName by remember { mutableStateOf("") }
    var showMoveDialog by remember { mutableStateOf(false) }
    var moveListId by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteListId by remember { mutableStateOf("") }
    var showShareDialog by remember { mutableStateOf(false) }
    var shareList by remember { mutableStateOf<CustomListEntity?>(null) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    val onBadgesClick: () -> Unit = {
        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        showBadges = true
    }
    val onNotifClick: () -> Unit = {
        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        onNotificationsClick()
    }

    val filteredRatings = remember(uiState.ratings, uiState.contentType) {
        when (uiState.contentType) {
            ContentType.MOVIES -> uiState.ratings.filter { it.mediaType == "MOVIE" && (it.isWatched || it.watchedDate != null) && it.rating >= 0.5f }
            ContentType.SERIES -> uiState.ratings.filter { it.mediaType == "TV" && it.rating >= 0.5f }
        }
    }
    val watchedRatings = remember(uiState.ratings, uiState.contentType) {
        uiState.ratings.filter { r ->
            (r.isWatched || r.watchedDate != null) && when (uiState.contentType) {
                ContentType.MOVIES -> r.mediaType == "MOVIE"
                ContentType.SERIES -> r.mediaType == "TV"
            }
        }
    }
    val filteredWatchLater = remember(uiState.watchLater, uiState.contentType) {
        when (uiState.contentType) {
            ContentType.MOVIES -> uiState.watchLater.filter { it.mediaType == "MOVIE" }
            ContentType.SERIES -> uiState.watchLater.filter { it.mediaType == "TV" }
        }
    }
    val filteredLiked = remember(uiState.ratings, uiState.contentType) {
        uiState.ratings.filter { r ->
            r.isLiked && when (uiState.contentType) {
                ContentType.MOVIES -> r.mediaType == "MOVIE"
                ContentType.SERIES -> r.mediaType == "TV"
            }
        }
    }

    val sortedRatings = remember(filteredRatings, uiState.sortByRated) {
        when (uiState.sortByRated) {
            "rating" -> filteredRatings.sortedByDescending { it.rating }
            "title" -> filteredRatings.sortedBy { it.title }
            else -> filteredRatings.sortedByDescending { it.createdAt }
        }
    }
    val sortedWatchLater = remember(filteredWatchLater, uiState.sortByWatchLater) {
        when (uiState.sortByWatchLater) {
            "title" -> filteredWatchLater.sortedBy { it.title }
            else -> filteredWatchLater.sortedByDescending { it.addedAt }
        }
    }
    var isReordering by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(CinematiqueColors.CosmicBlack),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        item { ProfileHeader(uiState.user, uiState.badges.size, showBadges = onBadgesClick, onSettingsClick = onSettingsClick, onNotificationsClick = onNotifClick, onShareClick = { }, unreadNotifCount = uiState.unreadNotifCount) }

        item {
            ContentTypeTabs(
                contentType = uiState.contentType,
                onTypeChange = viewModel::setContentType,
            )
        }

        item {
            StatsBar(
                watchedCount = watchedRatings.size,
                watchLaterCount = filteredWatchLater.size,
                likedCount = filteredLiked.size,
            )
        }

        if (watchedRatings.isNotEmpty()) {
            item { SectionTitle("تمت مشاهدتها (${watchedRatings.size})") }
            item { WatchedThumbnails(watchedRatings, onMediaClick) }
        }

        item {
            TabBar(
                activeTab = uiState.activeTab,
                onTabChange = viewModel::setActiveTab,
            )
        }

        item {
            AnimatedContent(
                targetState = uiState.activeTab,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                label = "tabContent",
            ) { tab ->
                when (tab) {
                    ProfileTab.RATED -> {
                        Column {
                            SortBar(
                                label = "المقيمة (${sortedRatings.size})",
                                sortValue = uiState.sortByRated,
                                options = listOf("date" to "تاريخ التقييم", "rating" to "التقييم", "title" to "الاسم"),
                                onSortChange = viewModel::setSortByRated,
                            )
                            if (sortedRatings.isEmpty()) {
                                EmptyState("لم تقم بتقييم أي محتوى بعد")
                            } else {
                                RatedList(
                                    ratings = sortedRatings,
                                    onMediaClick = onMediaClick,
                                )
                            }
                        }
                    }
                    ProfileTab.WATCH_LATER -> {
                        Column {
                            SortBar(
                                label = "المشاهدة لاحقاً (${sortedWatchLater.size})",
                                sortValue = uiState.sortByWatchLater,
                                options = listOf("date" to "تاريخ الإضافة", "title" to "الاسم"),
                                onSortChange = viewModel::setSortByWatchLater,
                            )
                            if (sortedWatchLater.isEmpty()) {
                                EmptyState("لا يوجد محتوى في قائمة المشاهدة لاحقاً")
                            } else {
                                WatchLaterList(
                                    items = sortedWatchLater,
                                    onMediaClick = onMediaClick,
                                )
                            }
                        }
                    }
                    ProfileTab.LISTS -> {
                        val currentLists = remember(uiState.customLists, uiState.currentFolderId) {
                            uiState.customLists.filter { it.parentId == uiState.currentFolderId }.sortedBy { it.sortOrder }
                        }
                        Column {
                            if (viewModel.isInFolder()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().symmetricPadding(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(onClick = viewModel::navigateUp) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                                    }
                                    Text(
                                        text = viewModel.getCurrentFolderName() ?: "",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                    )
                                }
                            }
                            if (currentLists.isEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    EmptyState("لا توجد قوائم مخصصة بعد")
                                    FilledTonalButton(onClick = { showCreateDialog = true }) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("إضافة قائمة")
                                    }
                                }
                            } else if (isReordering) {
                                ListsReorderList(
                                    customLists = currentLists,
                                    onMoveUp = viewModel::moveListUp,
                                    onMoveDown = viewModel::moveListDown,
                                    onDone = { isReordering = false },
                                )
                            } else {
                                ListsGrid(
                                    customLists = currentLists,
                                    listPreviews = uiState.listPreviews,
                                    onCreateClick = { showCreateDialog = true },
                                    onReorderClick = { isReordering = true },
                                    onListClick = { listId ->
                                        val list = currentLists.find { it.id == listId }
                                        if (list?.type == "folder") {
                                            viewModel.openFolder(listId)
                                        } else {
                                            onListClick(listId)
                                        }
                                    },
                                    onRename = { listId -> renameListId = listId; renameListName = currentLists.find { it.id == listId }?.name ?: ""; showRenameDialog = true },
                                    onMoveToFolder = { listId -> moveListId = listId; showMoveDialog = true },
                                    onShare = { list -> shareList = list; showShareDialog = true },
                                    onDelete = { listId -> deleteListId = listId; showDeleteConfirm = true },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    // Badges modal
    if (showBadges) {
        BadgesModal(
            badges = uiState.badges,
            badgeStats = uiState.badgeStats,
            totalPoints = uiState.totalPoints,
            onDismiss = { showBadges = false },
        )
    }
    // Show newly unlocked badges
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(uiState.newlyUnlocked) {
        uiState.newlyUnlocked.forEach { title ->
            android.widget.Toast.makeText(context, "تم فتح شارة جديدة: $title", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }
    // Create list dialog
    if (showCreateDialog) {
        CreateListDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, viewType, contentType, detailsJson, type ->
                viewModel.createCustomList(name, viewType, contentType, detailsJson, type)
                showCreateDialog = false
            },
        )
    }
    // Rename list dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("إعادة تسمية القائمة") },
            text = {
                OutlinedTextField(
                    value = renameListName,
                    onValueChange = { renameListName = it },
                    label = { Text("الاسم الجديد") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameListName.isNotBlank()) {
                        viewModel.renameList(renameListId, renameListName.trim())
                        showRenameDialog = false
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("إلغاء") } },
        )
    }
    // Move to folder dialog
    if (showMoveDialog) {
        val allFolders = remember(uiState.customLists) {
            uiState.customLists.filter { it.type == "folder" && it.id != moveListId }
        }
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("نقل إلى مجلد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        onClick = { viewModel.moveToFolder(moveListId, null); showMoveDialog = false },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("الصفحة الرئيسية", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    allFolders.forEach { folder ->
                        Surface(
                            onClick = { viewModel.moveToFolder(moveListId, folder.id); showMoveDialog = false },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(folder.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (allFolders.isEmpty()) {
                        Text("لا توجد مجلدات متاحة", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text("إلغاء") } },
        )
    }
    // Delete confirmation dialog
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف القائمة") },
            text = { Text("هل أنت متأكد من حذف هذه القائمة؟ لا يمكن التراجع عن هذا الإجراء.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteList(deleteListId)
                    showDeleteConfirm = false
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("إلغاء") } },
        )
    }
    // Share list dialog
    if (showShareDialog && shareList != null) {
        val shareUrl = remember(shareList) { viewModel.shareListUrl(shareList!!) }
        val context = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("مشاركة القائمة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("يمكنك مشاركة الرابط التالي مع الآخرين لعرض هذه القائمة:", style = MaterialTheme.typography.bodySmall)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = shareUrl,
                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, shareUrl)
                    }
                    context.startActivity(android.content.Intent.createChooser(intent, "مشاركة القائمة"))
                    showShareDialog = false
                }) { Text("مشاركة") }
            },
            dismissButton = { TextButton(onClick = { showShareDialog = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun ProfileHeader(user: UserEntity?, badgeCount: Int, showBadges: () -> Unit, onSettingsClick: () -> Unit = {}, onNotificationsClick: () -> Unit = {}, onShareClick: () -> Unit = {}, unreadNotifCount: Int = 0) {
    val joinDate = remember(user?.createdAt) {
        user?.createdAt?.let {
            try { java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(it)) } catch (_: Exception) { "" }
        }
    }
    Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
        // Layer 1: Cover image at top 180dp
        Box(modifier = Modifier.fillMaxWidth().height(180.dp).align(Alignment.TopCenter)) {
            if (user?.coverImage != null) {
                AsyncImage(
                    model = user.coverImage,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    CinematiqueColors.ActiveAccent.copy(alpha = 0.6f),
                                    CinematiqueColors.ActiveAccent.copy(alpha = 0.3f),
                                    CinematiqueColors.ElevatedSlate,
                                ),
                            ),
                        ),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)),
                            startY = 60f,
                        ),
                    ),
            )
        }
        // Layer 2: Buttons row at y=180dp (below cover)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = 180.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row {
                IconButton(onClick = onSettingsClick) {
                    Icon(Icons.Default.Settings, contentDescription = "الإعدادات", tint = CinematiqueColors.SlateSilver)
                }
                IconButton(onClick = onShareClick) {
                    Icon(Icons.Default.Share, contentDescription = "مشاركة", tint = CinematiqueColors.SlateSilver)
                }
            }
            Row {
                Box {
                    IconButton(onClick = onNotificationsClick) {
                        Icon(Icons.Default.Notifications, contentDescription = "الإشعارات", tint = CinematiqueColors.SlateSilver)
                    }
                    if (unreadNotifCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp).align(Alignment.TopEnd).offset(x = 2.dp, y = 2.dp),
                        ) {
                            Text(
                                if (unreadNotifCount > 9) "9+" else "$unreadNotifCount",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(1.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = showBadges) {
                        Icon(Icons.Default.EmojiEvents, contentDescription = "الشارات", tint = CinematiqueColors.SlateSilver)
                    }
                    if (badgeCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFFFFD700),
                            modifier = Modifier.size(18.dp).align(Alignment.TopEnd).offset(x = 2.dp, y = 2.dp),
                        ) {
                            Text(
                                "$badgeCount",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                modifier = Modifier.padding(1.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        // Layer 3: Avatar overlapping cover bottom + buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = 128.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (user?.profileImage != null) {
                AsyncImage(
                    model = user.profileImage,
                    contentDescription = null,
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .border(3.dp, MaterialTheme.colorScheme.surface, CircleShape),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Surface(
                    modifier = Modifier
                        .size(80.dp)
                        .border(3.dp, MaterialTheme.colorScheme.surface, CircleShape),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = user?.username ?: "المستخدم",
                style = MaterialTheme.typography.headlineLarge,
                color = CinematiqueColors.ActiveAccent,
            )
            if (!joinDate.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "عضو منذ $joinDate",
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinematiqueColors.SlateSilver,
                )
            }
        }
    }
}

@Composable
private fun ContentTypeTabs(contentType: ContentType, onTypeChange: (ContentType) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.sm),
        horizontalArrangement = Arrangement.Center,
    ) {
        Surface(
            onClick = { onTypeChange(ContentType.MOVIES) },
            shape = RoundedCornerShape(50),
            color = if (contentType == ContentType.MOVIES) CinematiqueColors.ActiveAccent else CinematiqueColors.InteractiveGray,
        ) {
            Text(
                text = "أفلام",
                modifier = Modifier.padding(horizontal = 28.dp, vertical = CinematiqueSpacing.md),
                style = MaterialTheme.typography.titleMedium,
                color = if (contentType == ContentType.MOVIES) CinematiqueColors.CosmicBlack else CinematiqueColors.SlateSilver,
            )
        }
        Spacer(Modifier.width(20.dp))
        Surface(
            onClick = { onTypeChange(ContentType.SERIES) },
            shape = RoundedCornerShape(50),
            color = if (contentType == ContentType.SERIES) CinematiqueColors.ActiveAccent else CinematiqueColors.InteractiveGray,
        ) {
            Text(
                text = "مسلسلات",
                modifier = Modifier.padding(horizontal = 28.dp, vertical = CinematiqueSpacing.md),
                style = MaterialTheme.typography.titleMedium,
                color = if (contentType == ContentType.SERIES) CinematiqueColors.CosmicBlack else CinematiqueColors.SlateSilver,
            )
        }
    }
}

@Composable
private fun StatsBar(watchedCount: Int, watchLaterCount: Int, likedCount: Int) {
    GlassmorphicSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.sm),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatItem("أعجبني", "$likedCount", Icons.Default.Favorite, Modifier.weight(1f), Color(0xFFFF4081))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(36.dp)
                    .background(CinematiqueColors.SlateSilver.copy(alpha = 0.15f)),
            )
            StatItem("المشاهدة لاحقا", "$watchLaterCount", Icons.Default.WatchLater, Modifier.weight(1f), CinematiqueColors.ActiveAccent)
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(36.dp)
                    .background(CinematiqueColors.SlateSilver.copy(alpha = 0.15f)),
            )
            StatItem("تمت مشاهدته", "$watchedCount", Icons.Default.CheckCircle, Modifier.weight(1f), Color(0xFF66BB6A))
        }
    }
}

@Composable
private fun StatItem(label: String, count: String, icon: ImageVector, modifier: Modifier = Modifier, accentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
            Icon(icon, contentDescription = null, tint = accentColor.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(count, style = MaterialTheme.typography.headlineLarge, color = CinematiqueColors.ActiveAccent)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = CinematiqueColors.SlateSilver)
    }
}

@Composable
private fun WatchedThumbnails(ratings: List<RatingEntity>, onMediaClick: (String, Int) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(ratings.take(30)) { rating ->
            Box(
                modifier = Modifier
                    .uniformHeight(height = 126.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onMediaClick(rating.mediaType.lowercase(), rating.mediaId) },
            ) {
                if (!rating.posterPath.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = rating.posterPath,
                        contentDescription = rating.title,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop,
                        error = {
                            GlassmorphicSurface(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(10.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(24.dp), tint = CinematiqueColors.SlateSilver)
                                }
                            }
                        },
                    )
                } else {
                    GlassmorphicSurface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(10.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(24.dp), tint = CinematiqueColors.SlateSilver)
                    }
                }
                }
                if (rating.isLiked) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = Color(0xFFFF4081),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(24.dp)
                            .padding(3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabBar(activeTab: ProfileTab, onTabChange: (ProfileTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TabButton("تم تقييمها", activeTab == ProfileTab.RATED) { onTabChange(ProfileTab.RATED) }
        TabButton("لاحقاً", activeTab == ProfileTab.WATCH_LATER) { onTabChange(ProfileTab.WATCH_LATER) }
        TabButton("القوائم", activeTab == ProfileTab.LISTS) { onTabChange(ProfileTab.LISTS) }
    }
}

@Composable
private fun RowScope.TabButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(50),
        color = if (selected) CinematiqueColors.ActiveAccent else CinematiqueColors.InteractiveGray,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = CinematiqueSpacing.lg, vertical = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            color = if (selected) CinematiqueColors.CosmicBlack else CinematiqueColors.SlateSilver,
        )
    }
}

@Composable
private fun SortBar(label: String, sortValue: String, options: List<Pair<String, String>>, onSortChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .symmetricPadding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleLarge, color = CinematiqueColors.ActiveAccent)
        var expanded by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(
                    text = options.firstOrNull { it.first == sortValue }?.second ?: "",
                    style = MaterialTheme.typography.labelMedium,
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = { onSortChange(value); expanded = false },
                    )
                }
            }
        }
    }
}

fun getRelativeDate(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    val days = diff / (1000 * 60 * 60 * 24)
    return when {
        days == 0L -> "اليوم"
        days == 1L -> "أمس"
        days < 7 -> "منذ $days أيام"
        days < 30 -> "منذ ${days / 7} أسابيع"
        days < 365 -> "منذ ${days / 30} أشهر"
        else -> "منذ ${days / 365} سنوات"
    }
}

@Composable
private fun RatedList(ratings: List<RatingEntity>, onMediaClick: (String, Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ratings.forEach { rating ->
            RatedCard(rating = rating, onMediaClick = onMediaClick)
        }
    }
}

@Composable
private fun RatedCard(rating: RatingEntity, onMediaClick: (String, Int) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMediaClick(rating.mediaType.lowercase(), rating.mediaId) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CinematiqueColors.SmokedGlass),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.uniformPadding(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!rating.posterPath.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = rating.posterPath,
                    contentDescription = rating.title,
                    modifier = Modifier
                        .uniformHeight(height = 150.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                    error = {
                        Surface(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(32.dp))
                            }
                        }
                    },
                )
            } else {
                Surface(
                    modifier = Modifier.uniformHeight(height = 150.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rating.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = CinematiqueColors.ActiveAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Default.DateRange,
                        contentDescription = null,
                        tint = CinematiqueColors.SlateSilver,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = getRelativeDate(rating.createdAt),
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinematiqueColors.SlateSilver,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RatingStars(rating.rating)
                    if (rating.isLiked) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFF4081),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (!rating.review.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = rating.review,
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinematiqueColors.SlateSilver,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RatingStars(rating: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val starsVal = rating / 2f
        repeat(5) { i ->
            val remaining = starsVal - i
            StarIcon(fillFraction = remaining.coerceIn(0f, 1f), size = 18.dp)
        }
    }
}

@Composable
private fun WatchLaterList(items: List<WatchLaterEntity>, onMediaClick: (String, Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            WatchLaterCard(item = item, onMediaClick = onMediaClick)
        }
    }
}

@Composable
private fun WatchLaterCard(item: WatchLaterEntity, onMediaClick: (String, Int) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMediaClick(item.mediaType.lowercase(), item.mediaId) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CinematiqueColors.SmokedGlass),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.uniformPadding(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!item.posterPath.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = item.posterPath,
                    contentDescription = item.title,
                    modifier = Modifier
                        .uniformHeight(height = 150.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                    error = {
                        Surface(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(32.dp))
                            }
                        }
                    },
                )
            } else {
                Surface(
                    modifier = Modifier.uniformHeight(height = 150.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = CinematiqueColors.ActiveAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = getRelativeDate(item.addedAt),
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinematiqueColors.SlateSilver,
                )
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = CinematiqueColors.ActiveAccent,
        modifier = Modifier.symmetricPadding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.sm),
    )
}

@Composable
private fun EmptyState(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uniformPadding(all = CinematiqueSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Default.Inbox,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = CinematiqueColors.SlateSilver.copy(alpha = 0.3f),
        )
        Spacer(Modifier.height(CinematiqueSpacing.md))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = CinematiqueColors.SlateSilver,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ListsGrid(
    customLists: List<CustomListEntity>,
    listPreviews: Map<String, ListPreview>,
    onCreateClick: () -> Unit,
    onReorderClick: () -> Unit = {},
    onListClick: (String) -> Unit = {},
    onRename: (String) -> Unit = {},
    onMoveToFolder: (String) -> Unit = {},
    onShare: (CustomListEntity) -> Unit = {},
    onDelete: (String) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "القوائم (${customLists.size})",
                style = MaterialTheme.typography.titleLarge,
                color = CinematiqueColors.ActiveAccent,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onReorderClick) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp), tint = CinematiqueColors.SlateSilver)
                    Spacer(Modifier.width(2.dp))
                    Text("ترتيب", color = CinematiqueColors.SlateSilver)
                }
                FilledTonalButton(
                    onClick = onCreateClick,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CinematiqueColors.ActiveAccent,
                        contentColor = CinematiqueColors.CosmicBlack,
                    ),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة قائمة")
                }
            }
        }
        customLists.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { list ->
                    val preview = listPreviews[list.id]
                    ListCard(
                        list = list,
                        preview = preview,
                        modifier = Modifier.weight(1f),
                        onClick = { onListClick(list.id) },
                        onRename = { onRename(list.id) },
                        onMoveToFolder = { onMoveToFolder(list.id) },
                        onShare = { onShare(list) },
                        onDelete = { onDelete(list.id) },
                    )
                }
                if (rowItems.size < 2) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ListCard(
    list: CustomListEntity, preview: ListPreview?, modifier: Modifier = Modifier, onClick: () -> Unit = {},
    onRename: () -> Unit = {}, onMoveToFolder: () -> Unit = {}, onShare: () -> Unit = {}, onDelete: () -> Unit = {},
) {
    var showMenu by remember { mutableStateOf(false) }
    val contentLabels = mapOf(
        "series" to "مسلسلات", "movies" to "أفلام",
        "episodes" to "حلقات", "seasons" to "مواسم",
    )
    Card(
        onClick = onClick,
        modifier = modifier.height(160.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CinematiqueColors.SmokedGlass),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val hasFolderChildren = preview?.childPreviews?.isNotEmpty() == true
            val hasPoster = !preview?.posterPath.isNullOrBlank()
            when {
                hasFolderChildren -> {
                    Column(Modifier.fillMaxSize()) {
                        listOf(
                            listOf(preview.childPreviews.getOrNull(0), preview.childPreviews.getOrNull(1)),
                            listOf(preview.childPreviews.getOrNull(2), preview.childPreviews.getOrNull(3)),
                        ).forEach { rowUrls ->
                            Row(Modifier.weight(1f).fillMaxWidth()) {
                                rowUrls.forEach { url ->
                                    Box(Modifier.weight(1f).fillMaxSize()) {
                                        if (!url.isNullOrBlank()) {
                                            AsyncImage(
                                                model = url,
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop,
                                            )
                                        } else {
                                            Box(Modifier.fillMaxSize().background(CinematiqueColors.ElevatedSlate))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                hasPoster -> {
                    AsyncImage(
                        model = preview.posterPath,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                else -> {
                    Box(Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(
                            CinematiqueColors.SlateSilver.copy(alpha = 0.1f),
                            CinematiqueColors.ElevatedSlate,
                        ))
                    ))
                    if (list.type == "folder") {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = "مجلد",
                            tint = CinematiqueColors.SlateSilver.copy(alpha = 0.3f),
                            modifier = Modifier.size(64.dp).align(Alignment.Center),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.4f)))
            ))
            // More options button (top-end)
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.3f), CircleShape),
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "خيارات", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("إعادة تسمية") },
                        onClick = { showMenu = false; onRename() },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    )
                    if (list.type != "folder") {
                    val driveFileMoveIcon = Icons.Default.DriveFileMove
                    DropdownMenuItem(
                        text = { Text("نقل إلى مجلد") },
                        onClick = { showMenu = false; onMoveToFolder() },
                        leadingIcon = { Icon(driveFileMoveIcon, contentDescription = null) },
                    )
                    }
                    DropdownMenuItem(
                        text = { Text("مشاركة") },
                        onClick = { showMenu = false; onShare() },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                        onClick = { showMenu = false; onDelete() },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    )
                }
            }
            // النص
            Column(
                modifier = Modifier.fillMaxWidth().uniformPadding().align(Alignment.BottomStart),
            ) {
                Text(
                    text = list.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = CinematiqueColors.ActiveAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = contentLabels[list.contentType] ?: list.contentType,
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinematiqueColors.SlateSilver,
                )
            }
        }
    }
}

@Composable
private fun ListsReorderList(customLists: List<CustomListEntity>, onMoveUp: (String) -> Unit, onMoveDown: (String) -> Unit, onDone: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .symmetricPadding(horizontal = CinematiqueSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ترتيب القوائم",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            FilledTonalButton(onClick = onDone) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("تم")
            }
        }
        Spacer(Modifier.height(4.dp))
        customLists.forEachIndexed { index, list ->
            ReorderListItem(
                list = list,
                isFirst = index == 0,
                isLast = index == customLists.size - 1,
                onMoveUp = { onMoveUp(list.id) },
                onMoveDown = { onMoveDown(list.id) },
            )
        }
    }
}

@Composable
private fun ReorderListItem(list: CustomListEntity, isFirst: Boolean, isLast: Boolean, onMoveUp: () -> Unit, onMoveDown: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .symmetricPadding(horizontal = CinematiqueSpacing.md, vertical = CinematiqueSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = list.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onMoveUp, enabled = !isFirst) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "تحريك لأعلى")
            }
            IconButton(onClick = onMoveDown, enabled = !isLast) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "تحريك لأسفل")
            }
        }
    }
}

@Composable
private fun ShimmerBox(modifier: Modifier, shape: Shape) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val animValue by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_offset",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    start = Offset(animValue - 300f, 0f),
                    end = Offset(animValue, 0f),
                ),
            ),
    )
}

@Composable
private fun ProfileSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShimmerBox(Modifier.fillMaxWidth().height(180.dp), RoundedCornerShape(0.dp))
        Box(modifier = Modifier.fillMaxWidth().offset(y = (-100).dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ShimmerBox(Modifier.size(80.dp), CircleShape)
                Spacer(Modifier.height(8.dp))
                ShimmerBox(Modifier.width(140.dp).height(20.dp), RoundedCornerShape(4.dp))
                Spacer(Modifier.height(4.dp))
                ShimmerBox(Modifier.width(100.dp).height(14.dp), RoundedCornerShape(4.dp))
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        repeat(3) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ShimmerBox(Modifier.size(20.dp), CircleShape)
                                Spacer(Modifier.height(4.dp))
                                ShimmerBox(Modifier.width(32.dp).height(22.dp), RoundedCornerShape(4.dp))
                                Spacer(Modifier.height(2.dp))
                                ShimmerBox(Modifier.width(55.dp).height(12.dp), RoundedCornerShape(4.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                ShimmerBox(Modifier.width(120.dp).height(18.dp), RoundedCornerShape(4.dp))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm)) {
                    repeat(5) { ShimmerBox(Modifier.width(84.dp).aspectRatio(2f / 3f), RoundedCornerShape(CinematiqueShapes.posterRadius)) }
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(2) { ShimmerBox(Modifier.width(90.dp).height(40.dp), RoundedCornerShape(50)) }
                }
                Spacer(Modifier.height(12.dp))
                repeat(2) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ShimmerBox(Modifier.width(75.dp).aspectRatio(2f / 3f), RoundedCornerShape(CinematiqueShapes.posterRadius))
                            Column(modifier = Modifier.weight(1f)) {
                                ShimmerBox(Modifier.fillMaxWidth().height(16.dp), RoundedCornerShape(4.dp))
                                Spacer(Modifier.height(6.dp))
                                ShimmerBox(Modifier.width(60.dp).height(14.dp), RoundedCornerShape(4.dp))
                                Spacer(Modifier.height(6.dp))
                                ShimmerBox(Modifier.fillMaxWidth().height(12.dp), RoundedCornerShape(4.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}
