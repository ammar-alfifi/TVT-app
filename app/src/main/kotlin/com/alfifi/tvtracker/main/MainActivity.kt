package com.alfifi.tvtracker.main

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.ui.component.LocalPosterOverrides
import com.alfifi.tvtracker.core.ui.theme.ThemeState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single-activity host. Theming is Compose-driven (`MyApp(darkMode)` follows the DataStore value),
 * and `android:configChanges="uiMode"` keeps a night-mode switch from recreating the activity —
 * so no theme write can ever re-run the startup path or freeze the first frames.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private var nightModeJob: Job? = null

    @Inject
    lateinit var dataStoreManager: DataStoreManager

    @Inject
    lateinit var customPosters: CustomPosterRepository

    @Inject
    lateinit var appPreferences: AppPreferencesStore

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val themeMode by dataStoreManager.themeMode
                .collectAsStateWithLifecycle(
                    initialValue = AppCompatDelegate.MODE_NIGHT_UNSPECIFIED,
                )

            val darkMode = isDarkForMode(themeMode)
            // Writing global state during composition is not allowed; do it as a side effect.
            SideEffect { ThemeState.darkModeState.value = darkMode }

            val posterOverrides by customPosters.overrides
                .collectAsStateWithLifecycle(initialValue = emptyMap())

            val preferences by appPreferences.preferences
                .collectAsStateWithLifecycle(initialValue = AppPreferences())

            // The direction is derived from the language the user is actually reading, not from
            // the framework's resolved configuration: with “follow the system” the two can
            // disagree (Arabic strings laid out left-to-right), and every screen inherits this.
            val uiLanguage = if (preferences.followsSystemLanguage) {
                ConfigurationCompat.getLocales(resources.configuration)[0]?.language
            } else {
                preferences.languageTag
            }
            CompositionLocalProvider(
                LocalPosterOverrides provides posterOverrides,
                LocalLayoutDirection provides if (uiLanguage == ARABIC) {
                    LayoutDirection.Rtl
                } else {
                    LayoutDirection.Ltr
                },
            ) {
                MyApp(
                    darkMode = darkMode,
                    dynamicColor = preferences.dynamicColor,
                    deepLinkUri = intent.data?.toString(),
                )
            }
        }
        setupUI()
    }

    override fun onStop() {
        nightModeJob?.cancel()
        super.onStop()
    }

    @Composable
    private fun isDarkForMode(mode: Int): Boolean = when (mode) {
        AppCompatDelegate.MODE_NIGHT_YES -> true
        AppCompatDelegate.MODE_NIGHT_NO -> false
        else -> isSystemInDarkTheme()
    }

    /**
     * Syncs the system night mode with the persisted value (non-Compose resources depend on it).
     * Guarded twice: only a genuinely different mode is applied, and `uiMode` is handled through
     * `onConfigurationChanged` (manifest `configChanges`), so applying it never recreates the
     * activity — the Compose layer re-themes reactively instead.
     */
    private fun setupUI() {
        nightModeJob = lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                dataStoreManager.themeMode.collect { mode ->
                    if (AppCompatDelegate.getDefaultNightMode() != mode) {
                        AppCompatDelegate.setDefaultNightMode(mode)
                    }
                }
            }
        }
    }
}

private const val ARABIC = "ar"
