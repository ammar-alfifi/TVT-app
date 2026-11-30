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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.ActivityCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.application.AppStartup
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.notifications.NotificationPermissions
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        deepLinkRequest = intent?.data?.toString()?.let(::DeepLinkRequest)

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
                    themeController = themeController,
                    deepLinkRequest = deepLinkRequest,
                )
            }
        }
        askForNotificationsOnce()
    }

    /**
     * Asks for the notification permission once, on the first launch after install.
     *
     * Delivery is gated on this permission, and the only place that asked for it was the
     * notifications tab — a screen a user with no notifications has no reason to open. The result
     * was an app that could never post anything and never said why. One prompt, remembered, is
     * the smallest fix; a denial leaves the tab's own explanatory card in charge.
     */
    private fun askForNotificationsOnce() {
        val prefs = getSharedPreferences(NOTIFICATION_PREFS, MODE_PRIVATE)
        val shouldAsk = NotificationPermissions.requiresRequest() &&
            !NotificationPermissions.isGranted(this) &&
            !prefs.getBoolean(NOTIFICATION_ASKED, false)
        if (!shouldAsk) return
        prefs.edit().putBoolean(NOTIFICATION_ASKED, true).apply()
        ActivityCompat.requestPermissions(
            this,
            arrayOf(NotificationPermissions.PERMISSION),
            NOTIFICATION_REQUEST_CODE,
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Keep getIntent() in step with the newest link, as the platform expects.
        setIntent(intent)
        val uri = intent.data?.toString() ?: return
        // Monotonic across recreated activities: a restored handled token can never swallow a
        // later link, and two taps in the same millisecond still differ.
        val token = maxOf(SystemClock.elapsedRealtime(), (deepLinkRequest?.token ?: 0L) + 1L)
        deepLinkRequest = DeepLinkRequest(uri, token)
    }
}

private const val ARABIC = "ar"

/** The same UI language with Western digits; `nu-arab` is the only thing dropped. */
private fun Context.withWesternDigits(): Context {
    val configuration = Configuration(resources.configuration)
    val locale = ConfigurationCompat.getLocales(configuration)[0] ?: return this
    configuration.setLocale(locale.withWesternDigits())
    return createConfigurationContext(configuration)
}

/** The one-time prompt's bookkeeping: device-local, and deliberately outside the backup format. */
private const val NOTIFICATION_PREFS = "notification-permission"
private const val NOTIFICATION_ASKED = "asked"
private const val NOTIFICATION_REQUEST_CODE = 1001
