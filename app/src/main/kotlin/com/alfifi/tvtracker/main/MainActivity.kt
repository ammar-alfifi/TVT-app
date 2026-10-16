package com.alfifi.tvtracker.main

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.ui.theme.ThemeState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private var nightModeJob: Job? = null

    @Inject
    lateinit var dataStoreManager: DataStoreManager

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

            MyApp(
                darkMode = darkMode,
                deepLinkUri = intent.data?.toString(),
            )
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
