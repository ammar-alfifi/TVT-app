package com.ammar.tvtracker.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.model.CastMember
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

@Composable
fun CastSection(cast: List<CastMember>, onCastClick: (CastMember) -> Unit) {
    if (cast.isEmpty()) return
    Column {
        Text(
            text = "\u0637\u0627\u0642\u0645 \u0627\u0644\u062A\u0645\u062B\u064A\u0644",
            style = MaterialTheme.typography.headlineMedium,
            color = CinematiqueColors.ActiveAccent,
            modifier = Modifier.padding(
                horizontal = CinematiqueSpacing.lg,
                vertical = CinematiqueSpacing.sm,
            ),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.md),
        ) {
            items(cast.take(20)) { member ->
                CastCard(member, onClick = { onCastClick(member) })
            }
        }
    }
}

@Composable
private fun CastCard(member: CastMember, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(80.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = member.profilePath,
            contentDescription = member.name,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(CinematiqueColors.InteractiveGray),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = member.name,
            style = MaterialTheme.typography.titleLarge,
            color = CinematiqueColors.ActiveAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        member.character?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = CinematiqueColors.SlateSilver,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
