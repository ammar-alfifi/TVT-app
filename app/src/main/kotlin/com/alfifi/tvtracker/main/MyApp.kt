package com.alfifi.tvtracker.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.alfifi.tvtracker.core.ui.theme.AppShapes
import com.alfifi.tvtracker.core.ui.theme.AppTypography
import com.alfifi.tvtracker.navigation.AppNavigation
import com.alfifi.tvtracker.navigation.DeepLinkRequest
import com.zaki.dynamic.core.adapter.Material3Adapter
import com.zaki.dynamic.core.controller.ThemeController
import com.zaki.dynamic.core.provider.DynamicThemeProvider

@Composable
fun MyApp(
    themeController: ThemeController,
    modifier: Modifier = Modifier,
    deepLinkRequest: DeepLinkRequest? = null,
) {
    DynamicThemeProvider(
        controller = themeController,
        adapter = remember { Material3Adapter() },
        typography = AppTypography,
        shapes = AppShapes,
    ) {
        AppNavigation(
            modifier = modifier,
            deepLinkRequest = deepLinkRequest,
        )
    }
}
