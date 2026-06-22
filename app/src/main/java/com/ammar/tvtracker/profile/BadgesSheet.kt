package com.ammar.tvtracker.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ammar.tvtracker.core.database.entity.BadgeEntity

@Composable
fun BadgesModal(
    badges: List<BadgeEntity>,
    badgeStats: BadgeStats,
    totalPoints: Int,
    onDismiss: () -> Unit,
) {
    val unlockedKeys = remember(badges) { badges.map { it.badgeKey }.toSet() }
    var selectedCategory by remember { mutableStateOf("all") }

    val filteredDefs = remember(selectedCategory, unlockedKeys) {
        if (selectedCategory == "all") BadgeCatalog.all
        else BadgeCatalog.all.filter { it.category == selectedCategory }
    }

    val levelInfo = remember(totalPoints) { BadgeCatalog.getLevelInfo(totalPoints) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("الشارات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    Spacer(Modifier.height(16.dp))

                    BadgesHero(totalPoints, levelInfo, badges.size, BadgeCatalog.all.size)

                    Spacer(Modifier.height(16.dp))

                    BadgesCategoryTabs(selectedCategory) { selectedCategory = it }

                    Spacer(Modifier.height(12.dp))

                    BadgesGrid(filteredDefs, unlockedKeys)
                }
            }
        }
    }
}

@Composable
private fun BadgesHero(totalPoints: Int, levelInfo: BadgeCatalog.LevelInfo, unlockedCount: Int, totalCount: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                progress = { levelInfo.progress },
                modifier = Modifier.fillMaxSize().padding(6.dp),
                strokeWidth = 4.dp,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                "${totalPoints}ن",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            levelInfo.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "$unlockedCount / $totalCount شارة مفتوحة",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BadgesCategoryTabs(selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(BadgeCatalog.categories) { cat ->
            val label = BadgeCatalog.categoryLabels[cat] ?: cat
            val isSelected = cat == selected
            Surface(
                onClick = { onSelect(cat) },
                shape = RoundedCornerShape(50),
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BadgesGrid(defs: List<BadgeDef>, unlockedKeys: Set<String>) {
    val chunked = defs.chunked(3)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in chunked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (badge in row) {
                    val isUnlocked = badge.id in unlockedKeys
                    BadgeCard(
                        badge = badge,
                        isUnlocked = isUnlocked,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BadgeCard(badge: BadgeDef, isUnlocked: Boolean, modifier: Modifier = Modifier) {
    val tierInfo = BadgeCatalog.tiers[badge.tier] ?: return

    Card(
        modifier = modifier
            .let { m -> if (isUnlocked) m else m.graphicsLayer(alpha = 0.45f) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isUnlocked) 2.dp else 0.dp),
        border = if (isUnlocked) androidx.compose.foundation.BorderStroke(1.5.dp, tierInfo.color.copy(alpha = 0.4f)) else null,
    ) {
        Column(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(tierInfo.bgColor)
                    .border(1.5.dp, tierInfo.color, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = badge.icon,
                    contentDescription = null,
                    tint = tierInfo.color,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = badge.title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = if (isUnlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (isUnlocked) "مفتوحة" else "${badge.points} نقطة",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (isUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                fontWeight = if (isUnlocked) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}
