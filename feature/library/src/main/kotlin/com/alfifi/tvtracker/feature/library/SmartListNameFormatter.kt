package com.alfifi.tvtracker.feature.library

import android.content.Context
import com.alfifi.tvtracker.core.domain.model.SMART_LIST_NAME_SEPARATOR
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListNamePart
import com.alfifi.tvtracker.core.domain.model.smartRatingText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds a suggested name from a definition's language-free parts.
 *
 * The domain never holds a word of Arabic or English: the parts say what the list means, and the
 * resources say how it reads in the active locale.
 */
fun interface SmartListNameFormatter {
    /**
     * @param genreLabels TMDB genre id → its name in the active language. The catalogue localizes
     *   them, so the name of a list never guesses: an unknown id falls back to «نوع محدّد».
     */
    fun suggested(definition: SmartListDefinition, genreLabels: Map<Int, String>): String
}

/** Unscoped on purpose: the singleton lives on the binding method in [SmartListNameModule]. */
class AndroidSmartListNameFormatter @Inject constructor(
    @ApplicationContext private val context: Context,
) : SmartListNameFormatter {

    override fun suggested(definition: SmartListDefinition, genreLabels: Map<Int, String>): String =
        definition.nameParts()
            .map { part -> partText(part, genreLabels) }
            .joinToString(SMART_LIST_NAME_SEPARATOR)

    /**
     * Years reach the resources as text, not `%d`: an Arabic locale formats `%d` with Arabic-Indic
     * digits, but `docs/TERMS.md` requires Western digits in every user-facing number.
     */
    @Suppress("CyclomaticComplexMethod") // one branch per language-free part.
    private fun partText(part: SmartListNamePart, genreLabels: Map<Int, String>): String = when (part) {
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

        is SmartListNamePart.Genre -> genreLabels[part.genreId]
            ?: context.getString(R.string.smart_list_name_genre)

        is SmartListNamePart.ImdbFloor -> context.getString(
            R.string.smart_list_name_imdb,
            smartRatingText(part.rating),
        )

        is SmartListNamePart.MyRatingCeiling -> context.getString(
            R.string.smart_list_name_my_rating_max,
            smartRatingText(part.rating),
        )

        SmartListNamePart.Unrated -> context.getString(R.string.smart_list_name_unrated)
        SmartListNamePart.Reviewed -> context.getString(R.string.smart_list_name_reviewed)

        is SmartListNamePart.WatchedWithin ->
            context.getString(R.string.smart_list_name_watched_within, part.days.toString())

        is SmartListNamePart.AddedWithin ->
            context.getString(R.string.smart_list_name_added_within, part.days.toString())

        is SmartListNamePart.MyRatingFloor -> context.getString(
            R.string.smart_list_name_my_rating,
            smartRatingText(part.rating),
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
