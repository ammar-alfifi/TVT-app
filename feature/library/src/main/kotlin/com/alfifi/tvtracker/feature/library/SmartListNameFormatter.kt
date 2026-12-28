package com.alfifi.tvtracker.feature.library

import android.content.Context
import com.alfifi.tvtracker.core.domain.model.SMART_LIST_NAME_SEPARATOR
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListNamePart
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.smartRatingText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The words a suggested name needs from the app: the domain knows ids, the screen knows names.
 *
 * Every map is optional: a screen that cannot resolve an id gets the resource's own fallback
 * («نوع محدّد»), never an empty gap in the name.
 */
data class SmartListNameSource(
    /** TMDB genre id → its name in the active language; the catalogue localizes them. */
    val genreLabels: Map<Int, String> = emptyMap(),
    /** Manual list id → the name the user gave it. */
    val listNames: Map<Long, String> = emptyMap(),
    /** Show id → the show's title. */
    val showTitles: Map<Long, String> = emptyMap(),
    /** The list's saved order, so «أفضل N» reads as Top N only when the order is a rating order. */
    val sort: SmartListSort = SmartListSort.RELEVANCE,
)

/**
 * Builds a suggested name from a definition's language-free parts.
 *
 * The domain never holds a word of Arabic or English: the parts say what the list means, and the
 * resources say how it reads in the active locale.
 */
fun interface SmartListNameFormatter {
    /**
     * An unknown id falls back to a resource of its own («نوع محدّد», «قائمة محذوفة», «مسلسل
     * محدّد»), so a name never guesses and never shows an id to the user.
     */
    fun suggested(definition: SmartListDefinition, source: SmartListNameSource): String
}

/** Unscoped on purpose: the singleton lives on the binding method in [SmartListNameModule]. */
class AndroidSmartListNameFormatter @Inject constructor(
    @ApplicationContext private val context: Context,
) : SmartListNameFormatter {

    override fun suggested(
        definition: SmartListDefinition,
        source: SmartListNameSource,
    ): String =
        definition.nameParts()
            .map { part -> partText(part, source) }
            .joinToString(SMART_LIST_NAME_SEPARATOR)

    /**
     * Years reach the resources as text, not `%d`: an Arabic locale formats `%d` with Arabic-Indic
     * digits, but `docs/TERMS.md` requires Western digits in every user-facing number.
     */
    @Suppress("CyclomaticComplexMethod", "LongMethod") // one branch per language-free part.
    private fun partText(part: SmartListNamePart, source: SmartListNameSource): String = when (part) {
        SmartListNamePart.Everything -> context.getString(R.string.smart_list_name_everything)
        SmartListNamePart.Unwatched -> context.getString(R.string.smart_list_name_unwatched)
        SmartListNamePart.Watched -> context.getString(R.string.smart_list_name_watched)
        SmartListNamePart.Watchlist -> context.getString(R.string.smart_list_name_watchlist)
        SmartListNamePart.NotWatchlist -> context.getString(R.string.smart_list_name_not_watchlist)
        SmartListNamePart.Liked -> context.getString(R.string.smart_list_name_liked)
        SmartListNamePart.NotLiked -> context.getString(R.string.smart_list_name_not_liked)
        SmartListNamePart.InProgress -> context.getString(R.string.smart_list_name_in_progress)
        SmartListNamePart.InLibrary -> context.getString(R.string.smart_list_name_in_library)
        SmartListNamePart.NotInLibrary -> context.getString(R.string.smart_list_name_not_in_library)
        SmartListNamePart.Anime -> context.getString(R.string.smart_list_name_anime)

        is SmartListNamePart.MemberOfList -> source.listNames[part.listId]?.let { name ->
            context.getString(R.string.smart_list_name_member_of, name)
        } ?: context.getString(R.string.smart_list_name_member_of_unknown)

        is SmartListNamePart.OneShow -> source.showTitles[part.showId]?.let { title ->
            context.getString(R.string.smart_list_name_one_show, title)
        } ?: context.getString(R.string.smart_list_name_one_show_unknown)
        is SmartListNamePart.Season ->
            context.getString(R.string.smart_list_name_season, part.number.toString())
        SmartListNamePart.Movies -> context.getString(R.string.smart_list_name_movies)
        SmartListNamePart.Series -> context.getString(R.string.smart_list_name_series)
        SmartListNamePart.Episodes -> context.getString(R.string.smart_list_name_episodes)
        SmartListNamePart.Characters -> context.getString(R.string.smart_list_name_characters)
        SmartListNamePart.Persons -> context.getString(R.string.smart_list_name_persons)
        SmartListNamePart.Seasons -> context.getString(R.string.smart_list_name_seasons)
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

        // «أكشن أو خيال علمي»: the joining word is a resource; the spaces around it are layout.
        is SmartListNamePart.Genres -> {
            val joiner = context.getString(R.string.smart_list_name_genre_joiner)
            part.genreIds
                .map { id ->
                    source.genreLabels[id] ?: context.getString(R.string.smart_list_name_genre)
                }
                .joinToString(" $joiner ")
        }

        is SmartListNamePart.ImdbFloor -> context.getString(
            R.string.smart_list_name_imdb,
            smartRatingText(part.rating),
        )
        is SmartListNamePart.ImdbCeiling -> context.getString(
            R.string.smart_list_name_imdb_max,
            smartRatingText(part.rating),
        )

        is SmartListNamePart.MyRatingCeiling -> context.getString(
            R.string.smart_list_name_my_rating_max,
            smartRatingText(part.rating),
        )

        SmartListNamePart.Unrated -> context.getString(R.string.smart_list_name_unrated)
        SmartListNamePart.Reviewed -> context.getString(R.string.smart_list_name_reviewed)
        SmartListNamePart.Unreviewed -> context.getString(R.string.smart_list_name_unreviewed)

        is SmartListNamePart.WatchedWithin ->
            context.getString(R.string.smart_list_name_watched_within, part.days.toString())

        is SmartListNamePart.AddedWithin ->
            context.getString(R.string.smart_list_name_added_within, part.days.toString())

        is SmartListNamePart.RatedWithin ->
            context.getString(R.string.smart_list_name_rated_within, part.days.toString())

        is SmartListNamePart.MyRatingFloor -> context.getString(
            R.string.smart_list_name_my_rating,
            smartRatingText(part.rating),
        )
        is SmartListNamePart.Limit -> context.getString(
            if (source.sort == SmartListSort.RATING ||
                source.sort == SmartListSort.PUBLIC_RATING ||
                source.sort == SmartListSort.RELEVANCE
            ) {
                R.string.smart_list_name_top
            } else {
                R.string.smart_list_name_first
            },
            part.count.toString(),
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
