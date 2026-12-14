package com.alfifi.tvtracker.feature.settings

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.zaki.dynamic.core.model.ThemeFamily
import com.zaki.dynamic.core.model.ThemeId

/** The extra family added in front of KMPalette's nine defaults. */
internal const val SYSTEM_THEME_ID = "system"

/** The brand family a fresh install starts on (see `AppModule.DEFAULT_THEME_FAMILY_ID`). */
internal const val BRAND_THEME_ID = "ocean_blue"

@Composable
internal fun themeFamilyName(family: ThemeFamily): String = when (family.id.value) {
    SYSTEM_THEME_ID -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        stringResource(R.string.theme_name_system)
    } else {
        stringResource(R.string.theme_name_system_legacy)
    }

    BRAND_THEME_ID -> stringResource(R.string.theme_name_ocean_blue)
    "tree_brown" -> stringResource(R.string.theme_name_tree_brown)
    "leaf_green" -> stringResource(R.string.theme_name_leaf_green)
    "red_flame" -> stringResource(R.string.theme_name_red_flame)
    "sunset_pink" -> stringResource(R.string.theme_name_sunset_pink)
    "lavender_purple" -> stringResource(R.string.theme_name_lavender_purple)
    "mint_fresh" -> stringResource(R.string.theme_name_mint_fresh)
    "deep_space" -> stringResource(R.string.theme_name_deep_space)
    "golden_amber" -> stringResource(R.string.theme_name_golden_amber)
    else -> family.displayName
}

internal fun List<ThemeFamily>.familyOf(themeId: ThemeId): ThemeFamily? =
    firstOrNull { it.contains(themeId) }

internal fun ThemeFamily.contains(themeId: ThemeId): Boolean =
    light.id == themeId || dark.id == themeId
