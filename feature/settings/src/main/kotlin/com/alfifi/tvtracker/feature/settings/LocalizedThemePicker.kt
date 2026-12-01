package com.alfifi.tvtracker.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.zaki.dynamic.core.LocalThemeController
import com.zaki.dynamic.core.controller.ThemeController
import com.zaki.dynamic.core.model.ThemeFamily
import com.zaki.dynamic.core.model.ThemeMode
import com.zaki.dynamic.core.model.ThemeState

/**
 * KMPalette's picker, localized and extended with the Android system wallpaper palette.
 *
 * The controller, registry, families and persistence still come from KMPalette. The UI mirrors the
 * library sheet but uses app strings so an Arabic session never falls back to English labels.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalizedThemePicker(onDismiss: () -> Unit) {
    val controller = LocalThemeController.current.controller
    val state by controller.state.collectAsStateWithLifecycle()
    val families = remember { controller.getAvailableThemeFamilies() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f),
        ) {
            PickerHeader(onDismiss)
            HorizontalDivider()
            ThemePickerList(
                controller = controller,
                state = state,
                families = families,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PickerHeader(onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.lg, vertical = TvSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.theme_picker_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.theme_picker_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                shape = CircleShape,
            ),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.theme_picker_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThemePickerList(
    controller: ThemeController,
    state: ThemeState,
    families: List<ThemeFamily>,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.lg, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item(key = "mode") {
            Text(
                text = stringResource(R.string.theme_mode_label),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(12.dp))
            ThemeModeRow(
                selected = state.selection.mode,
                onSelect = { mode -> applyMode(controller, state, families, mode) },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.theme_palettes_label),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        items(families, key = { it.id.value }) { family ->
            ThemeFamilyRow(
                family = family,
                selected = family.contains(state.resolved.id),
                isDark = state.isDark,
                onClick = {
                    controller.setExplicitTheme(
                        if (state.isDark) family.dark.id else family.light.id,
                    )
                },
            )
        }
    }
}

private fun applyMode(
    controller: ThemeController,
    state: ThemeState,
    families: List<ThemeFamily>,
    mode: ThemeMode,
) {
    val currentFamily = families.familyOf(state.resolved.id)
    controller.setMode(mode)
    if (currentFamily == null) return

    val target = when (mode) {
        ThemeMode.SYSTEM -> if (controller.system.isSystemDark()) {
            currentFamily.dark
        } else {
            currentFamily.light
        }

        ThemeMode.LIGHT -> currentFamily.light
        ThemeMode.DARK -> currentFamily.dark
    }
    controller.setExplicitTheme(target.id)
}

@Composable
private fun ThemeModeRow(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val options = listOf(
        stringResource(R.string.theme_mode_system) to ThemeMode.SYSTEM,
        stringResource(R.string.theme_mode_light) to ThemeMode.LIGHT,
        stringResource(R.string.theme_mode_dark) to ThemeMode.DARK,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (label, mode) ->
            SegmentedButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(label)
            }
        }
    }
}

@Composable
private fun ThemeFamilyRow(
    family: ThemeFamily,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val activeTheme = if (isDark) family.dark else family.light
    val palette = activeTheme.palette
    val primary = Color(palette.primary)
    val cardShape = RoundedCornerShape(16.dp)
    val cardBackground = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
    }
    val swatches = listOf(
        Color(palette.primary),
        Color(palette.secondary),
        Color(palette.tertiary),
        Color(palette.surfaceVariant),
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBackground)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) primary else MaterialTheme.colorScheme.outlineVariant,
                shape = cardShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = TvSpacing.md, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaletteSwatches(swatches, cardBackground)
        Spacer(Modifier.width(4.dp))
        FamilyLabel(family, selected, primary, Modifier.weight(1f))
        if (selected) {
            SelectionIndicator(primary, Color(palette.onPrimary))
        }
    }
}

@Composable
private fun PaletteSwatches(colors: List<Color>, background: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy((-8).dp),
        modifier = Modifier.padding(end = TvSpacing.sm),
    ) {
        colors.forEach { color ->
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(2.dp, background, CircleShape),
            )
        }
    }
}

@Composable
private fun FamilyLabel(
    family: ThemeFamily,
    selected: Boolean,
    primary: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = themeFamilyName(family),
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (family.id.value == SYSTEM_THEME_ID) {
            Text(
                text = stringResource(R.string.theme_default_badge),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SelectionIndicator(primary: Color, onPrimary: Color) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = null,
            tint = onPrimary,
            modifier = Modifier.size(16.dp),
        )
    }
}
