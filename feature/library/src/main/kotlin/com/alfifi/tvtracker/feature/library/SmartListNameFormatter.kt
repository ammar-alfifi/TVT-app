package com.alfifi.tvtracker.feature.library

import android.content.Context
import com.alfifi.tvtracker.core.domain.model.SmartListNamePart
import com.alfifi.tvtracker.core.domain.model.SmartListRules
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds the default name of a smart list in the active locale.
 *
 * `SmartListRules.nameParts()` decides *what* the name says (a language-free list of parts); this
 * interface decides *how* it reads. Keeping the text in resources is what lets the English UI get
 * an English name instead of the Arabic one it used to persist (BUG-03), and keeping it behind an
 * interface is what lets the editor's ViewModel stay testable without an Android `Resources`.
 */
fun interface SmartListNameFormatter {
    fun suggested(rules: SmartListRules): String
}

/**
 * The Android implementation. Unscoped on purpose: the singleton lives on the binding method in
 * [SmartListNameModule], so the interface and the class cannot disagree about the lifetime.
 */
class AndroidSmartListNameFormatter @Inject constructor(
    @ApplicationContext private val context: Context,
) : SmartListNameFormatter {

    override fun suggested(rules: SmartListRules): String = rules.nameParts()
        .map(::partText)
        .joinToString(SmartListRules.NAME_SEPARATOR)

    /**
     * One part of the name.
     *
     * Years reach the resources as text, not as `%d`: an Arabic locale formats `%d` with Arabic-Indic
     * digits, so the generated name was persisted as «من ٢٠٠٠» while every other number in the app
     * is Western (`LatinDigits`). The digits are formed here, where they are always `0-9`, and the
     * resource only places them.
     */
    @Suppress("CyclomaticComplexMethod") // one branch per name part, nothing to split.
    private fun partText(part: SmartListNamePart): String = when (part) {
        SmartListNamePart.Everything -> context.getString(R.string.smart_list_name_everything)
        SmartListNamePart.Unwatched -> context.getString(R.string.smart_list_name_unwatched)
        SmartListNamePart.Watched -> context.getString(R.string.smart_list_name_watched)
        SmartListNamePart.Watchlist -> context.getString(R.string.smart_list_name_watchlist)
        SmartListNamePart.Liked -> context.getString(R.string.smart_list_name_liked)
        SmartListNamePart.Movies -> context.getString(R.string.smart_list_name_movies)
        SmartListNamePart.Series -> context.getString(R.string.smart_list_name_series)
        SmartListNamePart.Episodes -> context.getString(R.string.smart_list_name_episodes)
        is SmartListNamePart.Year ->
            context.getString(R.string.smart_list_name_year, part.year.toString())

        is SmartListNamePart.YearFrom ->
            context.getString(R.string.smart_list_name_year_from, part.year.toString())

        is SmartListNamePart.YearUntil ->
            context.getString(R.string.smart_list_name_year_until, part.year.toString())

        is SmartListNamePart.YearRange -> context.getString(
            R.string.smart_list_name_year_range,
            part.from.toString(),
            part.to.toString(),
        )

        is SmartListNamePart.ImdbFloor -> context.getString(
            R.string.smart_list_name_imdb,
            SmartListRules.ratingText(part.rating),
        )

        is SmartListNamePart.MyRatingFloor -> context.getString(
            R.string.smart_list_name_my_rating,
            SmartListRules.ratingText(part.rating),
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SmartListNameModule {

    @Binds
    @Singleton
    abstract fun smartListNameFormatter(formatter: AndroidSmartListNameFormatter): SmartListNameFormatter
}
