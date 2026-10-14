package com.alfifi.tvtracker.main

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.navigation.AppNavigation

@Composable
fun MyApp(
    darkMode: Boolean,
    modifier: Modifier = Modifier,
    deepLinkUri: String? = null,
) {
    BaseTheme(darkMode) {
        AppNavigation(
            modifier = modifier,
            deepLinkUri = deepLinkUri,
        )
    }
}

@Preview
@Composable
private fun MyAppPreview() {
    MyApp(darkMode = false)
}
