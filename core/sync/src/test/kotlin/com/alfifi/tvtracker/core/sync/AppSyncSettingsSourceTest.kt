package com.alfifi.tvtracker.core.sync

import androidx.appcompat.app.AppCompatDelegate
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * The settings that travel to the web, mapped from the app's own stores: the night mode becomes
 * `dark`/`light`/`system`, and the language choices pass through verbatim.
 */
class AppSyncSettingsSourceTest {

    private val context = FakeContext()
    private val preferences = AppPreferencesStore(context)
    private val appearance = DataStoreManager(context)
    private val source = AppSyncSettingsSource(preferences, appearance)

    @Before
    fun shippedDefaults() {
        runBlocking {
            preferences.reset()
            appearance.setThemeMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
        }
    }

    @Test
    fun `the shipped defaults travel to the web`() = runTest {
        assertThat(source.snapshot())
            .isEqualTo(SyncSettings(theme = "system", titleLanguage = "ar", posterLanguage = "en"))
    }

    @Test
    fun `a dark theme travels as dark`() = runTest {
        appearance.setThemeMode(AppCompatDelegate.MODE_NIGHT_YES)

        assertThat(source.snapshot().theme).isEqualTo("dark")
    }

    @Test
    fun `a light theme travels as light`() = runTest {
        appearance.setThemeMode(AppCompatDelegate.MODE_NIGHT_NO)

        assertThat(source.snapshot().theme).isEqualTo("light")
    }

    @Test
    fun `the chosen languages travel verbatim`() = runTest {
        preferences.setTitleLanguage("en")
        preferences.setPosterLanguage("ja")

        assertThat(source.snapshot())
            .isEqualTo(SyncSettings(theme = "system", titleLanguage = "en", posterLanguage = "ja"))
    }

    @Test
    fun `include donghua is local only and never enters the sync settings`() = runTest {
        // ANIME_SUPPORT D6/Card 1: the preference lives in AppPreferences beside
        // spoilerProtection and must stay out of the web payload literally — SyncSettings is
        // the exact travelling shape, so its field set is the proof.
        preferences.setDonghuaIncluded(true)

        assertThat(preferences.preferences.first().includeDonghuaInAnime).isTrue()
        val fieldNames = SyncSettings::class.java.declaredFields.map { it.name }
        assertThat(fieldNames).doesNotContain("includeDonghuaInAnime")
        assertThat(source.snapshot())
            .isEqualTo(SyncSettings(theme = "system", titleLanguage = "ar", posterLanguage = "en"))
    }
}
