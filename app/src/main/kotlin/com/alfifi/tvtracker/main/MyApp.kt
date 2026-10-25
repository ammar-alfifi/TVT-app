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
    dynamicColor: Boolean = true,
    reduceMotion: Boolean = false,
    deepLinkUri: String? = null,
) {
    BaseTheme(darkTheme = darkMode, dynamicColor = dynamicColor) {
        AppNavigation(
            modifier = modifier,
            reduceMotion = reduceMotion,
            deepLinkUri = deepLinkUri,
        )
    }
}

@Preview
@Composable
private fun MyAppPreview() {
    MyApp(darkMode = false)
}
