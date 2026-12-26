package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListField
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState

/** One genre chip of the editor: the TMDB id and the name the catalogue returned for it. */
data class SmartListGenre(val id: Int, val name: String)

/** One «من قائمة» chip: a manual list the user owns, by its id and the name they gave it. */
data class SmartListOption(val id: Long, val name: String)

/** One «حلقات مسلسل» chip: a show the user is watching, by its id and title. */
data class SmartListShow(val id: Long, val title: String)

/** The number boxes of the editor, so one handler can tell them apart. */
enum class SmartRuleField {
    YEAR_FROM,
    YEAR_TO,
    MIN_IMDB,
    MAX_IMDB,
    MIN_MY_RATING,
    MAX_MY_RATING,
    WATCHED_WITHIN,
    ADDED_WITHIN,
    RATED_WITHIN,
    SEASON,
    LIMIT,
}

/**
 * Ready-made starting points for a new smart list: the common cases a user builds from scratch.
 *
 * Each is an ordinary definition — no hidden rule, no special path afterwards — so a template is
 * only a quick first edit; the user can loosen or replace any condition.
 */
enum class SmartListTemplate(
    val labelRes: Int,
    /** The order the template saves on the list; a Top-N list means nothing without its order. */
    val sort: SmartListSort = SmartListSort.RELEVANCE,
) {
    UNWATCHED_MOVIES(R.string.library_smart_template_movies),
    BEST_UNWATCHED(R.string.library_smart_template_best),
    WATCHLIST_UNWATCHED(R.string.library_smart_template_watchlist),
    RECENTLY_ADDED(R.string.library_smart_template_recent),
    LIKED(R.string.library_smart_template_liked),
    UNWATCHED_EPISODES(R.string.library_smart_template_episodes),
    ANIME(R.string.library_smart_template_anime),
    TOP_MOVIES(R.string.library_smart_template_top_movies),
    TOP_EPISODES(R.string.library_smart_template_top_episodes),
    TOP_CHARACTERS(R.string.library_smart_template_top_characters, SmartListSort.RATING),
    IMDB_RANGE(R.string.library_smart_template_imdb_range),
    ;

    val definition: SmartListDefinition
        get() = when (this) {
            UNWATCHED_MOVIES -> SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(watchState = SmartListWatchState.UNWATCHED),
            )
            BEST_UNWATCHED -> SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(
                    watchState = SmartListWatchState.UNWATCHED,
                    minImdbRating = 8.0,
                ),
            )
            WATCHLIST_UNWATCHED -> SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(
                    watchState = SmartListWatchState.UNWATCHED,
                    inWatchlist = true,
                ),
            )
            RECENTLY_ADDED -> SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(addedWithinDays = 30),
            )
            LIKED -> SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(liked = true),
            )
            UNWATCHED_EPISODES -> SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(watchState = SmartListWatchState.UNWATCHED),
            )
            ANIME -> SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(animeOnly = true),
            )
            TOP_MOVIES -> SmartListDefinition(
                scope = SmartListScope.MOVIES,
                conditions = SmartListConditions(limit = 5),
            )
            TOP_EPISODES -> SmartListDefinition(
                scope = SmartListScope.EPISODES,
                conditions = SmartListConditions(limit = 5),
            )
            TOP_CHARACTERS -> SmartListDefinition(
                scope = SmartListScope.CHARACTERS,
                conditions = SmartListConditions(limit = 5),
            )
            IMDB_RANGE -> SmartListDefinition(
                scope = SmartListScope.WORKS,
                conditions = SmartListConditions(minImdbRating = 9.0, maxImdbRating = 9.5),
            )
        }
}

/**
 * Form state of the smart-list editor (`listId == null` means "create").
 *
 * Numeric fields stay as text so an empty box means "this rule is off" and a half-typed value is
 * never reinterpreted as a wider rule. [definition] is the single translation of the form into the
 * domain object: validation, the name suggestion, the preview and the save all read it.
 */
data class SmartListEditorUiState(
    val listId: Long? = null,
    val name: String = "",
    val coverUrl: String = "",
    val description: String = "",
    val scope: SmartListScope = SmartListScope.WORKS,
    val yearFrom: String = "",
    val yearTo: String = "",
    val minImdb: String = "",
    val maxImdb: String = "",
    val minMyRating: String = "",
    val maxMyRating: String = "",
    val unrated: Boolean = false,
    val watchedWithin: String = "",
    val addedWithin: String = "",
    val ratedWithin: String = "",
    /** «أفضل N» / «أول N»: result cap; blank means all matching rows. */
    val limit: String = "",
    /** The order the smart list rows are ranked in; also the order the Top-N cap reads. */
    val sort: SmartListSort = SmartListSort.RELEVANCE,
    /** «المشاهدة»: unconstrained, unwatched, watched or «أتابعها الآن». */
    val watchState: SmartListWatchState = SmartListWatchState.ANY,
    /** «قائمة الانتظار»: true = in it, false = not in it, null = unconstrained. */
    val inWatchlist: Boolean? = null,
    /** «أعجبني»: true = liked, false = not liked, null = unconstrained. */
    val liked: Boolean? = null,
    /** «المراجعة»: true = has a review, false = no review, null = unconstrained. */
    val reviewed: Boolean? = null,
    /** TMDB genre ids, as "any of", offered only inside «أفلام» or «مسلسلات» (ids are per kind). */
    val genreIds: Set<Int> = emptySet(),
    /** The genres of the current kind, as the catalogue localized them. */
    val genres: List<SmartListGenre> = emptyList(),
    /** «في مكتبتي» / «ليست في مكتبتي»; null leaves the dimension alone. */
    val inLibrary: Boolean? = null,
    /** «أنمي فقط»: effective anime over the stored raw origin; spanning both work kinds. */
    val animeOnly: Boolean = false,
    /** The manual lists that can stand behind «من قائمة». */
    val lists: List<SmartListOption> = emptyList(),
    /** «من قائمة»: the chosen list, or null for «أي قائمة». */
    val memberOfListId: Long? = null,
    /** The shows the user follows, offered for «حلقات مسلسل بعينه». */
    val shows: List<SmartListShow> = emptyList(),
    /** «حلقات مسلسل»: the chosen show, or null for «كل الحلقات». */
    val showId: Long? = null,
    /** «الحلقات من موسم بعينه»: the chosen season, or null for all seasons. */
    val seasonNumber: String = "",
    /** True once the user typed a name; the suggested one stops following the rules. */
    val nameEdited: Boolean = false,
    val loaded: Boolean = false,
    /** A migrated definition that could not be read: show a warning and prefill what was understood. */
    val needsRepair: Boolean = false,
    val nameError: Boolean = false,
    val loadError: Boolean = false,
    val dirty: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
    /** A save is in flight; a second tap must not create a second list. */
    val saving: Boolean = false,
    /** Null until the preview for the current definition arrives; never a stale count. */
    val matchCount: Int? = null,
    /** True when opening this list will also fetch its candidates from the catalog. */
    val catalogSupported: Boolean = false,
) {

    /**
     * Parsed once per state instance: every input is a constructor val, so the result never
     * changes between reads — [fieldErrors] and [canSave] alone ask for it several times per
     * recomposition, and each ask used to re-trim and re-parse every number box.
     */
    val definition: SmartListDefinition by lazy(LazyThreadSafetyMode.NONE) {
        SmartListDefinition(
            scope = scope,
            conditions = SmartListConditions(
                yearFrom = yearFrom.trim().toIntOrNull(),
                yearTo = yearTo.trim().toIntOrNull(),
                minImdbRating = minImdb.trim().toDoubleOrNull(),
                maxImdbRating = maxImdb.trim().toDoubleOrNull(),
                minMyRating = minMyRating.trim().toDoubleOrNull(),
                watchState = watchState,
                inWatchlist = inWatchlist,
                liked = liked,
                reviewed = reviewed,
                maxMyRating = maxMyRating.trim().toDoubleOrNull(),
                unratedOnly = unrated,
                genreIds = genreIds,
                watchedWithinDays = watchedWithin.trim().toIntOrNull(),
                addedWithinDays = addedWithin.trim().toIntOrNull(),
                ratedWithinDays = ratedWithin.trim().toIntOrNull(),
                limit = limit.trim().toIntOrNull(),
                inLibrary = inLibrary,
                memberOfListId = memberOfListId,
                showId = showId,
                seasonNumber = seasonNumber.trim().toIntOrNull(),
                animeOnly = animeOnly && scope.animeSupported,
            ),
        )
    }

    /**
     * The names a suggested list name needs; the domain only knows ids.
     *
     * Built once per state — three maps, not three maps per read. The editor recomposes on every
     * keystroke and the suggestion is read on each of those, so a getter rebuilt them all for a
     * name that had not changed.
     */
    val nameSource: SmartListNameSource by lazy(LazyThreadSafetyMode.NONE) {
        SmartListNameSource(
            genreLabels = genreLabels,
            listNames = lists.associate { it.id to it.name },
            showTitles = shows.associate { it.id to it.title },
            sort = sort,
        )
    }

    /** The genre chips' labels; the other two maps are not a side effect of asking for a genre. */
    val genreLabels: Map<Int, String> by lazy(LazyThreadSafetyMode.NONE) {
        genres.associate { it.id to it.name }
    }

    /**
     * The chosen «من قائمة» list is gone: it still matches nothing, so the rule stays as written and
     * the screen says so instead of silently dropping it (which would widen the list).
     */
    val memberOfListMissing: Boolean
        get() = memberOfListId != null && lists.isNotEmpty() &&
            lists.none { it.id == memberOfListId }

    /** The chosen show is no longer in the followed list: same rule, said on screen. */
    val showMissing: Boolean
        get() = showId != null && shows.isNotEmpty() && shows.none { it.id == showId }

    /** The fields holding a value this form cannot save; every one is shown at its own box. */
    val invalidFields get() = definition.conditions.invalidFields(scope)

    /** The fields holding a pair of rules that contradict each other (D-E): saving is blocked. */
    val contradictionFields: Set<SmartListField>
        get() = definition.conditions.contradictions(scope)

    /**
     * One message per field, so each box says its own reason instead of one line for three boxes.
     *
     * The key set covers everything that blocks the save: an invalid value or a contradiction (D-E).
     * A chip row cannot carry supporting text, so [statusConflict] is read beside it.
     *
     * Built once per state instance, like [definition]: every input is a constructor val (and
     * [definition] itself is already cached), so the map cannot change between reads — while the
     * editor reads it for every box on every recomposition.
     */
    @Suppress("CyclomaticComplexMethod", "LongMethod")
    val fieldErrors: Map<SmartListField, Int> by lazy(LazyThreadSafetyMode.NONE) {
        val conditions = definition.conditions
        val invalid = invalidFields
        val conflicts = contradictionFields
        val from = conditions.yearFrom
        val to = conditions.yearTo
        val reversed = from != null && to != null && from > to
        val yearRes = if (reversed) {
            R.string.library_smart_year_order_error
        } else {
            R.string.library_smart_year_error
        }
        val imdbFloor = conditions.minImdbRating
        val imdbCeiling = conditions.maxImdbRating
        val imdbRes = if (
            imdbFloor != null && imdbCeiling != null && imdbFloor > imdbCeiling
        ) {
            R.string.library_smart_imdb_bounds_conflict
        } else {
            R.string.library_smart_rating_error
        }
        val floor = conditions.minMyRating
        val ceiling = conditions.maxMyRating
        val ratingRes = when {
            conditions.unratedOnly && (floor != null || ceiling != null) ->
                R.string.library_smart_rating_unrated_conflict

            floor != null && ceiling != null && floor > ceiling ->
                R.string.library_smart_rating_bounds_conflict

            else -> R.string.library_smart_rating_error
        }
        buildMap {
            if (SmartListField.YEAR_FROM in invalid) put(SmartListField.YEAR_FROM, yearRes)
            if (SmartListField.YEAR_TO in invalid) put(SmartListField.YEAR_TO, yearRes)
            if (SmartListField.MIN_IMDB in invalid ||
                SmartListField.MIN_IMDB in conflicts
            ) {
                put(SmartListField.MIN_IMDB, imdbRes)
            }
            if (SmartListField.MAX_IMDB in invalid ||
                SmartListField.MAX_IMDB in conflicts
            ) {
                put(SmartListField.MAX_IMDB, imdbRes)
            }
            if (SmartListField.MIN_MY_RATING in invalid ||
                SmartListField.MIN_MY_RATING in conflicts
            ) {
                put(SmartListField.MIN_MY_RATING, ratingRes)
            }
            if (SmartListField.MAX_MY_RATING in invalid ||
                SmartListField.MAX_MY_RATING in conflicts
            ) {
                put(SmartListField.MAX_MY_RATING, ratingRes)
            }
            if (SmartListField.WATCHED_WITHIN in conflicts) {
                // The number is fine; the pair it forms with «لم أشاهدها» is what cannot hold.
                put(SmartListField.WATCHED_WITHIN, R.string.library_smart_status_conflict)
            } else if (SmartListField.WATCHED_WITHIN in invalid) {
                put(SmartListField.WATCHED_WITHIN, R.string.library_smart_window_error)
            }
            if (SmartListField.ADDED_WITHIN in conflicts) {
                put(SmartListField.ADDED_WITHIN, R.string.library_smart_library_conflict)
            } else if (SmartListField.ADDED_WITHIN in invalid) {
                put(SmartListField.ADDED_WITHIN, R.string.library_smart_window_error)
            }
            if (SmartListField.WATCH_STATE in invalid) {
                put(SmartListField.WATCH_STATE, R.string.library_smart_status_error)
            } else if (SmartListField.WATCH_STATE in conflicts) {
                put(
                    SmartListField.WATCH_STATE,
                    if (conditions.watchState == SmartListWatchState.UNWATCHED) {
                        R.string.library_smart_status_conflict
                    } else {
                        R.string.library_smart_library_conflict
                    },
                )
            }
            if (SmartListField.WATCHLIST in invalid) {
                put(SmartListField.WATCHLIST, R.string.library_smart_status_error)
            } else if (SmartListField.WATCHLIST in conflicts) {
                put(SmartListField.WATCHLIST, R.string.library_smart_library_conflict)
            }
            if (SmartListField.LIKED in conflicts) {
                put(SmartListField.LIKED, R.string.library_smart_library_conflict)
            }
            if (SmartListField.GENRE in invalid) {
                put(SmartListField.GENRE, R.string.library_smart_genre_error)
            }
            if (SmartListField.RATED_WITHIN in conflicts) {
                // «قيّمتها خلال» and «غير مقيّم» cannot both hold; the same pair under «ليست في
                // مكتبتي» is the library contradiction.
                put(
                    SmartListField.RATED_WITHIN,
                    if (conditions.unratedOnly) {
                        R.string.library_smart_rated_within_unrated_conflict
                    } else {
                        R.string.library_smart_library_conflict
                    },
                )
            } else if (SmartListField.RATED_WITHIN in invalid) {
                put(SmartListField.RATED_WITHIN, R.string.library_smart_window_error)
            }
            if (SmartListField.LIBRARY_MEMBERSHIP in conflicts) {
                put(SmartListField.LIBRARY_MEMBERSHIP, R.string.library_smart_library_conflict)
            }
            if (SmartListField.MEMBER_OF_LIST in invalid) {
                put(SmartListField.MEMBER_OF_LIST, R.string.library_smart_member_error)
            }
            if (SmartListField.SHOW in invalid) {
                put(SmartListField.SHOW, R.string.library_smart_show_error)
            }
            if (SmartListField.SEASON in invalid) {
                put(SmartListField.SEASON, R.string.library_smart_season_error)
            }
            if (SmartListField.LIMIT in invalid) {
                put(SmartListField.LIMIT, R.string.library_smart_limit_error)
            }
            if (SmartListField.ANIME in invalid) {
                put(SmartListField.ANIME, R.string.library_smart_anime_error)
            }
        }
    }

    /** A watch window over «لم أشاهدها» can never match a row; the chips say so under themselves. */
    val statusConflict: Boolean
        get() = watchState == SmartListWatchState.UNWATCHED && watchedWithin.isNotBlank()

    /** True when the active kind can carry a genre rule at all. */
    val genreAvailable: Boolean get() = scope.genreSupported

    /** A new list with no rule yet may start from one of the ready-made templates. */
    val showTemplates: Boolean
        get() = listId == null && !nameEdited && definition.activeConditionCount == 0

    /** Saving is blocked by a blank name, by any invalid box and by two rules that contradict. */
    val canSave: Boolean
        get() = loaded && !loadError && !saving && !saved && name.isNotBlank() &&
            invalidFields.isEmpty() && contradictionFields.isEmpty()
}
