package com.alfifi.tvtracker.main

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.os.ConfigurationCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.application.AppStartup
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.oauth.OAuthCallbackStore
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.network.GoogleOAuthConfig
import com.alfifi.tvtracker.core.ui.component.LocalPosterOverrides
import com.alfifi.tvtracker.core.ui.theme.ThemeState
import com.alfifi.tvtracker.navigation.DeepLinkRequest
import com.zaki.dynamic.core.controller.ThemeController
import com.zaki.dynamic.core.model.ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single-activity host. KMPalette owns the theme and mode; this activity only bridges the resolved
 * mode to AppCompat so non-Compose resources and the system bars follow the same choice.
 * `android:configChanges="uiMode"` keeps a night-mode switch from recreating the activity.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    /**
     * Every number the app shows is Western. Arabic locales format `%d` with Arabic-Indic digits,
     * so the resources are pinned to the same language with the `latn` numbering system.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withWesternDigits())
    }

    @Inject
    lateinit var themeController: ThemeController

    @Inject
    lateinit var dataStoreManager: DataStoreManager

    @Inject
    lateinit var customPosters: CustomPosterRepository

    @Inject
    lateinit var appPreferences: AppPreferencesStore

    @Inject
    lateinit var appStartup: AppStartup

    /**
     * The link the activity was opened with, plus every later link delivered to the same instance:
     * the activity is `singleTop`, so a tap on another notification must not stack a second copy of
     * the whole app.
     */
    private var deepLinkRequest by mutableStateOf<DeepLinkRequest?>(null)

    @Suppress("LongMethod")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initialUri = intent?.data?.toString()
        deepLinkRequest = when {
            GoogleOAuthConfig.isRedirect(initialUri) -> {
                OAuthCallbackStore.deliver(initialUri!!)
                DeepLinkRequest(OAUTH_RETURN_URI, OAUTH_RETURN_TOKEN)
            }
            initialUri != null -> DeepLinkRequest(initialUri)
            else -> null
        }

        setContent {
            // BUG-04: the stored language is read off the main thread at process start, so the UI
            // waits for it here. One empty frame, never a frame blocked on a disk read.
            val ready by appStartup.ready.collectAsStateWithLifecycle()
            if (!ready) {
                Box(modifier = Modifier.fillMaxSize())
                return@setContent
            }
            val themeState by themeController.state.collectAsStateWithLifecycle()
            // Writing global state during composition is not allowed; do it as a side effect.
            SideEffect {
                ThemeState.darkModeState.value = themeState.isDark
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !themeState.isDark
                    isAppearanceLightNavigationBars = !themeState.isDark
                }
            }

            LaunchedEffect(themeState.selection.mode) {
                val mode = when (themeState.selection.mode) {
                    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                }
                if (AppCompatDelegate.getDefaultNightMode() != mode) {
                    AppCompatDelegate.setDefaultNightMode(mode)
                }
                dataStoreManager.setThemeMode(mode)
            }

            // ONE stable snapshot map for the whole composition: the flow's snapshots are copied
            // into it in place (entries assigned, stale keys removed), so the instance handed to
            // LocalPosterOverrides never changes identity. Readers subscribe per key, so writing
            // title A's override recomposes only A's cards — collecting the flow as state here
            // and providing each new Map would invalidate every poster card on every write.
            val posterOverrides = remember { mutableStateMapOf<String, String>() }
            LaunchedEffect(customPosters) {
                customPosters.overrides.collect { latest ->
                    // Copy the stale keys first: removing while iterating the live key set is unsafe.
                    posterOverrides.keys.filter { it !in latest }.forEach { posterOverrides.remove(it) }
                    posterOverrides.putAll(latest)
                }
            }

            // The startup gate already read the stored snapshot off the main thread; seeding the
            // collector with it avoids one frame of defaults (wrong direction/language/theme).
            val initialPreferences = appStartup.preferences.value ?: AppPreferences()
            val preferences by appPreferences.preferences
                .collectAsStateWithLifecycle(initialValue = initialPreferences)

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
                    themeController = themeController,
                    deepLinkRequest = deepLinkRequest,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Keep getIntent() in step with the newest link, as the platform expects.
        setIntent(intent)
        val uri = intent.data?.toString() ?: return
        // Monotonic across recreated activities: a restored handled token can never swallow a
        // later link, and two taps in the same millisecond still differ.
        val token = maxOf(SystemClock.elapsedRealtime(), (deepLinkRequest?.token ?: 0L) + 1L)
        if (GoogleOAuthConfig.isRedirect(uri)) {
            OAuthCallbackStore.deliver(uri)
            deepLinkRequest = DeepLinkRequest(OAUTH_RETURN_URI, token)
            return
        }
        deepLinkRequest = DeepLinkRequest(uri, token)
    }
}

private const val ARABIC = "ar"
private const val OAUTH_RETURN_URI = "tvt://cloudAccount"
private const val OAUTH_RETURN_TOKEN = 1L

/** The same UI language with Western digits; `nu-arab` is the only thing dropped. */
private fun Context.withWesternDigits(): Context {
    val configuration = Configuration(resources.configuration)
    val locale = ConfigurationCompat.getLocales(configuration)[0] ?: return this
    configuration.setLocale(locale.withWesternDigits())
    return createConfigurationContext(configuration)
}
