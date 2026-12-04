package com.alfifi.tvtracker.core.notifications.text

import android.content.Context
import android.content.res.Configuration
import androidx.core.os.ConfigurationCompat
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The language and the zone notification copy is rendered in, kept current for the life of the
 * process.
 *
 * Both used to be captured in the constructor of the text builder, and a process outlives an in-app
 * language switch: `AppCompatDelegate.setApplicationLocales` recreates the activity, not the
 * process. The result on a device is that picking English in the settings translated every screen
 * and no notification — the generated text, and therefore the line the inbox stored, stayed in the
 * language the process started in. The device's zone has the same problem, and it moves without any
 * process restart at all.
 *
 * The work is kept to a change: [current], the context the strings come from, and [formatter] are
 * rebuilt only when the language tag or the zone actually differs from the snapshot in hand.
 */
internal class NotificationTextStyle(private val appContext: Context) {

    private val snapshot = KeyedSnapshot(keyOf = ::currentKey, create = ::build)

    /** The UI language with `nu=latn`: Arabic month names, Western digits (never `٠١٢`). */
    val context: Context get() = snapshot.get().context

    /** Air times in the same language, in the zone the device is in right now. */
    val formatter: DateTimeFormatter get() = snapshot.get().formatter

    private fun currentKey(): NotificationStyleKey {
        val locale = currentLocale()
        return NotificationStyleKey(locale.toLanguageTag(), ZoneId.systemDefault().id)
    }

    private fun build(): NotificationStyle {
        val locale = currentLocale().withWesternDigits()
        val zone = ZoneId.systemDefault()
        val configuration = Configuration(appContext.resources.configuration).apply {
            setLocale(locale)
        }
        return NotificationStyle(
            // Arabic locales format %d with Arabic-Indic digits, so every lookup goes through a
            // context whose only difference is `nu=latn`.
            context = appContext.createConfigurationContext(configuration),
            formatter = DateTimeFormatter.ofPattern(DATE_PATTERN, locale).withZone(zone),
        )
    }

    /**
     * The app's own language — the one the screens are drawn in — not `Locale.getDefault()`, which
     * says nothing about the choice the user made in the settings.
     */
    private fun currentLocale(): Locale =
        ConfigurationCompat.getLocales(Configuration(appContext.resources.configuration))[0]
            ?: Locale.getDefault()

    private class NotificationStyle(
        val context: Context,
        val formatter: DateTimeFormatter,
    )

    private data class NotificationStyleKey(val languageTag: String, val zoneId: String)

    private companion object {
        const val DATE_PATTERN = "EEEE d MMMM h:mm a"
    }
}
