package com.ammar.tvtracker.notifications

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ammar.tvtracker.core.database.entity.NotificationEntity
import com.ammar.tvtracker.profile.getRelativeDate
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    viewModel: NotifViewModel = hiltViewModel(),
) {
    val grouped by viewModel.grouped.collectAsState()
    val unreadCount by viewModel.unreadCount.collectAsState()
    val allNotifs by viewModel.notifications.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("الإشعارات", fontWeight = FontWeight.Bold)
                        if (unreadCount > 0) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                Text(
                                    "$unreadCount",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    if (unreadCount > 0) {
                        IconButton(onClick = viewModel::markAllAsRead) {
                            Icon(Icons.Default.DoneAll, contentDescription = "تحديد الكل كمقروء")
                        }
                    }
                    if (allNotifs.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearAll) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "حذف الكل", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CinematiqueColors.CosmicBlack),
            )
        },
    ) { padding ->
        if (grouped.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "لا توجد إشعارات",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
        } else {
            var maxNotifHeight by remember { mutableStateOf(0.dp) }
            val density = LocalDensity.current

            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                grouped.forEach { group ->
                    stickyHeader {
                        SectionHeader(group.label)
                    }
                    items(group.items, key = { it.id }) { notif ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { size ->
                                    val h = with(density) { size.height.toDp() }
                                    if (h > maxNotifHeight) maxNotifHeight = h
                                }
                                .then(if (maxNotifHeight > 0.dp) Modifier.height(maxNotifHeight) else Modifier),
                        ) {
                            SwipeToDismissNotifCard(
                                notif = notif,
                                onMarkRead = { viewModel.markAsRead(notif.id) },
                                onDelete = { viewModel.delete(notif.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(label: String) {
    Surface(
        color = CinematiqueColors.CosmicBlack,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            style = MaterialTheme.typography.titleLarge,
            color = CinematiqueColors.SlateSilver,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeToDismissNotifCard(
    notif: NotificationEntity,
    onMarkRead: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current

    val dismissState = rememberSwipeToDismissBoxState()

    val dismissEndValue = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) SwipeToDismissBoxValue.StartToEnd else SwipeToDismissBoxValue.EndToStart

    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == dismissEndValue) {
            onDelete()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CinematiqueColors.ActiveAccent.copy(alpha = 0.1f)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "\u062D\u0630\u0641",
                    tint = CinematiqueColors.ActiveAccent,
                    modifier = Modifier.padding(end = 20.dp),
                )
            }
        },
        enableDismissFromStartToEnd = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl,
        enableDismissFromEndToStart = layoutDirection != androidx.compose.ui.unit.LayoutDirection.Rtl,
    ) {
        NotifCard(
            notif = notif,
            onClick = { if (!notif.isRead) onMarkRead() },
            onLongClick = { showMenu = true },
        )
    }

    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = { showMenu = false },
        offset = DpOffset(16.dp, 0.dp),
    ) {
        DropdownMenuItem(
            text = { Text(if (notif.isRead) "تمت القراءة" else "تحديد كمقروء") },
            onClick = { onMarkRead(); showMenu = false },
            leadingIcon = { Icon(Icons.Default.Done, contentDescription = null) },
        )
        DropdownMenuItem(
            text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
            onClick = { onDelete(); showMenu = false },
            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotifCard(
    notif: NotificationEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (notif.isRead) CinematiqueColors.CosmicBlack else CinematiqueColors.ActiveAccent.copy(alpha = 0.05f),
        label = "notifBg",
    )

    Card(
        modifier = Modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = CinematiqueSpacing.lg, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Icon
            Box(
                modifier = Modifier
                    .size(48.dp)
                .clip(CircleShape)
                .background(CinematiqueColors.InteractiveGray),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = notifIcon(notif.notifType),
                contentDescription = null,
                tint = CinematiqueColors.SlateSilver,
                modifier = Modifier.size(24.dp),
            )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        notif.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = CinematiqueColors.ActiveAccent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        getRelativeDate(notif.createdAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = CinematiqueColors.SlateSilver,
                    )
                }
                if (notif.body != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        notif.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinematiqueColors.SlateSilver,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Unread dot
            if (!notif.isRead) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(CinematiqueColors.ActiveAccent)
                        .offset(y = 4.dp),
                )
            }
        }
    }
}

private fun notifIcon(type: String): ImageVector = when (type) {
    "new_episodes" -> Icons.Default.Tv
    "new_season" -> Icons.Default.CalendarMonth
    "favorite_people" -> Icons.Default.Face
    "season_complete" -> Icons.Default.CheckCircle
    "trending" -> Icons.Default.Whatshot
    "recommendation" -> Icons.Default.AutoAwesome
    "countdown" -> Icons.Default.HourglassBottom
    "daily_discovery" -> Icons.Default.WbSunny
    "badge" -> Icons.Default.EmojiEvents
    else -> Icons.Default.Notifications
}

