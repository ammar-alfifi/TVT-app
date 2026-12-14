package com.alfifi.tvtracker.di.module

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import com.alfifi.tvtracker.core.domain.extension.allowWrites
import com.alfifi.tvtracker.core.domain.repository.LocalDataWiper
import com.alfifi.tvtracker.core.network.BaseHttpClient
import com.alfifi.tvtracker.core.network.BaseRetrofit
import com.alfifi.tvtracker.di.LocalDataWiperImpl
import com.alfifi.tvtracker.main.DataStoreThemeStore
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.RetentionManager
import com.zaki.dynamic.core.controller.ThemeController
import com.zaki.dynamic.core.createThemeFamily
import com.zaki.dynamic.core.model.ThemeFamily
import com.zaki.dynamic.core.model.ThemeId
import com.zaki.dynamic.core.provider.PlatformSystemThemeProvider
import com.zaki.dynamic.core.registry.DefaultThemeRegistryFactory
import com.zaki.dynamic.core.themes.DefaultMaterial3Themes
import com.zaki.dynamic.core.themes.palettes.OceanBluePalette
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
class AppModule {

    @Provides
    @Singleton
    fun localDataWiper(impl: LocalDataWiperImpl): LocalDataWiper = impl

    @Provides
    @Singleton
    fun resources(application: Application): Resources = application.resources

    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun okHttpClient(baseHttpClient: BaseHttpClient): OkHttpClient = baseHttpClient.okHttpClient

    @Provides
    @Singleton
    fun retrofit(baseRetrofit: BaseRetrofit): Retrofit = baseRetrofit.retrofit

    @Provides
    @Singleton
    fun themeController(
        store: DataStoreThemeStore,
        @ApplicationContext context: Context,
    ): ThemeController = ThemeController(
        registry = DefaultThemeRegistryFactory.create().apply {
            registerFamily(systemThemeFamily(context))
            registerFamilies(DefaultMaterial3Themes.getFamilies())
        },
        store = store,
        system = PlatformSystemThemeProvider(),
        // Brand default: installs that never picked a palette (explicit id empty — see
        // `ensureDefaultThemeSelection`) resolve here, so first-run colour is the app's own
        // Ocean Blue rather than the device wallpaper. An explicit pick — System included —
        // is stored and always wins over this default.
        defaultThemeId = ThemeId(DEFAULT_THEME_FAMILY_ID),
    )

    private fun systemThemeFamily(context: Context): ThemeFamily =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { dynamicSystemThemeFamily(context) }
                .getOrElse { fallbackSystemThemeFamily() }
        } else {
            fallbackSystemThemeFamily()
        }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun dynamicSystemThemeFamily(context: Context): ThemeFamily = createThemeFamily(
        id = SYSTEM_THEME_ID,
        displayName = "System",
        lightScheme = dynamicLightColorScheme(context),
        darkScheme = dynamicDarkColorScheme(context),
        meta = mapOf("system" to "true"),
    )

    /**
     * Older Android releases have no wallpaper palette, so the System row falls back to a copy
     * of the brand palette (the default) under System ids: still selectable, but on those
     * releases it looks identical to the default row.
     */
    private fun fallbackSystemThemeFamily(): ThemeFamily {
        val families = DefaultMaterial3Themes.getFamilies()
        val ocean = families.firstOrNull { it.id.value == OceanBluePalette.FAMILY_ID }
            ?: families.first()
        return ocean.copy(
            id = ThemeId(SYSTEM_THEME_ID),
            displayName = "System",
            light = ocean.light.copy(
                id = ThemeId("${SYSTEM_THEME_ID}_light"),
                displayName = "System Light",
            ),
            dark = ocean.dark.copy(
                id = ThemeId("${SYSTEM_THEME_ID}_dark"),
                displayName = "System Dark",
            ),
        )
    }

    @Provides
    @Singleton
    fun chuckerCollector(@ApplicationContext appContext: Context): ChuckerCollector =
        allowWrites {
            ChuckerCollector(
                context = appContext,
                // No "Recording HTTP activity" notification — it spams the shade on every request.
                // The inspector UI stays reachable (Chucker's launcher activity / getLaunchIntent).
                showNotification = false,
                retentionPeriod = RetentionManager.Period.ONE_HOUR
            )
        }
}

private const val SYSTEM_THEME_ID = "system"

/**
 * The brand family new installs start on: Ocean Blue, whose light primary is the launcher
 * icon's blue. Pinned by `DefaultThemeTest` so the default cannot silently drift back to a
 * wallpaper-derived palette.
 */
internal val DEFAULT_THEME_FAMILY_ID = OceanBluePalette.FAMILY_ID
