package com.alfifi.tvtracker.core.domain.model

/*
 * The typed domain of smart lists: a saved, versioned definition plus the live result of evaluating
 * it against data already on the device. Nothing here knows Room, JSON, Android or a resource id.
 */

/**
 * Version of the stored definition payload.
 *
 * Version 2 added the genre rule; version 3 added the six rules of D-B (several genres, library
 * membership, membership of another list, one show, «أتابعها الآن» and «قيّمتها خلال»); version 4
 * added the anime rule (ANIME_SUPPORT Card 7); version 5 split watch progress, watchlist, likes
 * and reviews into independent dimensions, and added the season rule; version 6 added the IMDb
 * ceiling, the result limit (Top N), and the characters/people/seasons scopes; version 7 adds the
 * independent Anime category scope (Japanese animation series only). Readers accept v1–v6 and
 * upgrade them on read: a saved list must never become «تحتاج إصلاح» because the app learned a
 * new rule (D9). A payload from a *newer* version is still refused, which is what keeps
 * «تحتاج إصلاح» honest when an older build opens a list written by a newer one.
 */
const val SMART_LIST_SCHEMA_VERSION = 7

/** Years a release-date rule may name; anything else is a typo, not a silent widening of the list. */
val SMART_LIST_YEAR_RANGE = 1900..2100

/** Both score floors use the app's ten-point scale. */
val SMART_LIST_RATING_RANGE = 0.0..10.0

/** How far back a «خلال … يوم» rule may reach; a decade is longer than any library. */
val SMART_LIST_DAYS_RANGE = 1..3650

/** Season numbers an episode rule may name; season 0 is the specials season. */
val SMART_LIST_SEASON_RANGE = 0..999

/** The most results a «أفضل N» / «أول N» rule may keep; a thousand is a full page-scale list. */
val SMART_LIST_LIMIT_RANGE = 1..1000

/** What a definition is allowed to match. Episodes and list-item kinds are separate scopes. */
@Suppress("CyclomaticComplexMethod")
enum class SmartListScope(val raw: String) {
    WORKS("works"),
    MOVIES("movies"),
    SERIES("series"),
    ANIME("anime"),
    EPISODES("episodes"),

    /** Characters added to the user's manual lists, read from their rows. */
    CHARACTERS("characters"),

    /** People added to the user's manual lists, read from their rows. */
    PERSONS("persons"),

    /** Seasons added to the user's manual lists, read from their rows. */
    SEASONS("seasons"),
    ;

    val isEpisodes: Boolean get() = this == EPISODES

    /** A row that lives only inside `custom_list_items` (characters/people/seasons). */
    val isListItem: Boolean get() = this == CHARACTERS || this == PERSONS || this == SEASONS

    /** The `custom_list_items.itemType` value one list-item scope reads; null for media scopes. */
    val listItemTypeRaw: String?
        get() = when (this) {
            CHARACTERS -> "character"
            PERSONS -> "person"
            SEASONS -> "season"
            else -> null
        }

    /** IMDb exists for works and episodes (an episode's own score); not for list-item rows. */
    val supportsImdb: Boolean get() = !isListItem

    /** Watchlist is a library fact; episodes and manual-item rows have no watchlist row. */
    val supportsWatchlist: Boolean
        get() = this == WORKS || this == MOVIES || this == SERIES || this == ANIME

    /** Watch progress is a library/episode fact; a list-item row has no watched flag. */
    val supportsWatchState: Boolean get() = !isListItem

    /** Release year comes from a work/episode; manual-item rows have no release date column. */
    val supportsYear: Boolean get() = !isListItem

    /** Genre ids are per kind, so a genre rule needs a single kind: «أفلام»، «مسلسلات» أو «أنمي». */
    val genreSupported: Boolean get() = this == MOVIES || this == SERIES || this == ANIME

    /** «أتابعها الآن» is a show being watched episode by episode: it has no meaning for a film. */
    val inProgressSupported: Boolean
        get() = this == WORKS || this == SERIES || this == ANIME

    /** An episode row carries a season number; a work does not. */
    val seasonSupported: Boolean get() = isEpisodes

    /** «أنمي فقط» is a legacy work rule; the Anime scope itself expresses the category. */
    val animeSupported: Boolean get() = this == WORKS || this == MOVIES || this == SERIES

    /** «في مكتبتي» reads a library row; episodes are library-only and manual-item scopes have none. */
    val supportsLibrary: Boolean get() = supportsCatalog

    /** «شوهد خلال» reads a watch date on the library/episode record, not a manual-item row. */
    val supportsWatchedWithin: Boolean get() = !isListItem

    /** «أُضيفت خلال» reads an added date; episodes have none, works and list-item rows do. */
    val supportsAddedWithin: Boolean get() = !isEpisodes

    /** One show's episodes are an episode-scope rule alone. */
    val supportsShow: Boolean get() = isEpisodes

    /** TMDB can discover works and series only; episodes and manual-item scopes are local. */
    val supportsCatalog: Boolean
        get() = this == WORKS || this == MOVIES || this == SERIES || this == ANIME

    companion object {
        fun fromRaw(raw: String?): SmartListScope? = entries.firstOrNull { it.raw == raw }
    }
}

/**
 * The watch-progress decision a result must carry; [ANY] leaves that dimension unconstrained.
 *
 * «قائمة الانتظار» and «أعجبني» are separate dimensions ([SmartListConditions.inWatchlist] and
 * [SmartListConditions.liked]) so a list can ask for «في قائمة الانتظار ولم أشاهدها» — the single
 * enum this replaced could not say that.
 */
enum class SmartListWatchState(val raw: String) {
    ANY("any"),
    UNWATCHED("unwatched"),
    WATCHED("watched"),

    /** «أتابعها الآن»: a series started and not finished — some episode watched, the show not. */
    IN_PROGRESS("in_progress"),
    ;

    companion object {
        fun fromRaw(raw: String?): SmartListWatchState? =
            entries.firstOrNull { it.raw == raw }
    }
}

/** The form field behind an invalid value, so the editor can mark one box and block the save. */
enum class SmartListField {
    YEAR_FROM,
    YEAR_TO,
    MIN_IMDB,
    MAX_IMDB,
    MIN_MY_RATING,
    WATCH_STATE,
    GENRE,
    MAX_MY_RATING,
    WATCHED_WITHIN,
    ADDED_WITHIN,
    LIBRARY_MEMBERSHIP,
    MEMBER_OF_LIST,
    SHOW,
    RATED_WITHIN,
    ANIME,
    WATCHLIST,
    LIKED,
    REVIEW,
    SEASON,
    LIMIT,
}

/** The conditions of a definition. All active conditions are ANDed; null means "not constrained". */
data class SmartListConditions(
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minImdbRating: Double? = null,
    /** The other end of IMDb: at most this score; both bounds are inclusive. */
    val maxImdbRating: Double? = null,
    val minMyRating: Double? = null,
    /** «المشاهدة»: unconstrained, unwatched, watched or «أتابعها الآن». */
    val watchState: SmartListWatchState = SmartListWatchState.ANY,
    /**
     * «قائمة الانتظار»: true = in it, false = not in it, null = unconstrained.
     *
     * A separate dimension from [watchState] so «في قائمة الانتظار ولم أشاهدها» is expressible.
     */
    val inWatchlist: Boolean? = null,
    /** «أعجبني»: true = liked, false = not liked, null = unconstrained. */
    val liked: Boolean? = null,
    /** «المراجعة»: true = has a review, false = no review, null = unconstrained. */
    val reviewed: Boolean? = null,
    /**
     * TMDB genre ids, matched as "any of": a work carrying one of them matches. Ids are per kind,
     * so the rule lives inside «أفلام» or «مسلسلات». A work whose genres are unknown never matches.
     */
    val genreIds: Set<Int> = emptySet(),
    /** The other end of «تقييمي»: at most this score. */
    val maxMyRating: Double? = null,
    /** «غير مقيّم» — a work with no score of mine at all. */
    val unratedOnly: Boolean = false,
    /** «شوهد خلال» — watched within this many days; null means the rule is off. */
    val watchedWithinDays: Int? = null,
    /** «أُضيفت خلال» — joined the library within this many days. Episodes have no such date. */
    val addedWithinDays: Int? = null,
    /** «قيّمتها خلال» — I scored it within this many days (a work's or an episode's own date). */
    val ratedWithinDays: Int? = null,
    /** «أفضل N» / «أول N»: keeps only the first N rows under the list's own order; null = all. */
    val limit: Int? = null,
    /** «في مكتبتي» / «ليست في مكتبتي»: null leaves the dimension alone. */
    val inLibrary: Boolean? = null,
    /**
     * «من قائمة»: only rows that are also in this manual list. A list that was deleted matches
     * nothing, which is the honest answer — the editor marks it rather than widening the rule.
     */
    val memberOfListId: Long? = null,
    /** «حلقات مسلسل بعينه»: the show's id, for an episode scope only. */
    val showId: Long? = null,
    /** «حلقات موسم بعينه»: the season number, for an episode scope only. */
    val seasonNumber: Int? = null,
    /**
     * «أنمي فقط» (legacy condition): only Japanese animation series (the one classification
     * predicate over the stored raw fields). Kept for saved definitions; new lists use the
     * independent [SmartListScope.ANIME] category.
     */
    val animeOnly: Boolean = false,
) {

    /** The fields that hold a value this form cannot save. Never drop one silently: that widens the list. */
    @Suppress("CyclomaticComplexMethod", "ComplexCondition", "LongMethod")
    fun invalidFields(scope: SmartListScope): Set<SmartListField> = buildSet {
        if (yearFrom != null && (!scope.supportsYear || yearFrom !in SMART_LIST_YEAR_RANGE)) {
            add(SmartListField.YEAR_FROM)
        }
        if (yearTo != null && (!scope.supportsYear || yearTo !in SMART_LIST_YEAR_RANGE)) {
            add(SmartListField.YEAR_TO)
        }
        if (yearFrom != null && yearTo != null && yearFrom > yearTo) {
            add(SmartListField.YEAR_FROM)
            add(SmartListField.YEAR_TO)
        }
        // An active rule on a dimension the scope does not have would promise a result it cannot
        // honour. The editor removes these controls; the domain remains the last line of defence.
        if (minImdbRating != null && (
                !scope.supportsImdb || minImdbRating !in SMART_LIST_RATING_RANGE ||
                    !minImdbRating.isFinite()
                )
        ) {
            add(SmartListField.MIN_IMDB)
        }
        if (maxImdbRating != null && (
                !scope.supportsImdb || maxImdbRating !in SMART_LIST_RATING_RANGE ||
                    !maxImdbRating.isFinite()
                )
        ) {
            add(SmartListField.MAX_IMDB)
        }
        if (minMyRating != null && (
                minMyRating !in SMART_LIST_RATING_RANGE || !minMyRating.isFinite()
                )
        ) {
            add(SmartListField.MIN_MY_RATING)
        }
        if (!scope.supportsWatchlist && inWatchlist != null) add(SmartListField.WATCHLIST)
        if (!scope.supportsWatchState && watchState != SmartListWatchState.ANY) {
            add(SmartListField.WATCH_STATE)
        }
        // TMDB genre ids are per kind (`28` is Action for films, `10759` for series), so a genre rule
        // lives inside one kind: «أفلام» or «مسلسلات». A wider scope removes the control, and the
        // domain keeps the promise that no rule is stored that cannot be honoured.
        if (genreIds.isNotEmpty()) {
            if (!scope.genreSupported || genreIds.any { it <= 0 }) add(SmartListField.GENRE)
        }
        if (maxMyRating != null) {
            val unusable = maxMyRating !in SMART_LIST_RATING_RANGE || !maxMyRating.isFinite()
            if (unusable) add(SmartListField.MAX_MY_RATING)
        }
        if (watchedWithinDays != null) {
            if (!scope.supportsWatchedWithin || watchedWithinDays !in SMART_LIST_DAYS_RANGE) {
                add(SmartListField.WATCHED_WITHIN)
            }
        }
        if (addedWithinDays != null) {
            if (!scope.supportsAddedWithin || addedWithinDays !in SMART_LIST_DAYS_RANGE) {
                add(SmartListField.ADDED_WITHIN)
            }
        }
        if (ratedWithinDays != null && ratedWithinDays !in SMART_LIST_DAYS_RANGE) {
            add(SmartListField.RATED_WITHIN)
        }
        if (limit != null && limit !in SMART_LIST_LIMIT_RANGE) add(SmartListField.LIMIT)
        if (!scope.supportsLibrary && inLibrary != null) add(SmartListField.LIBRARY_MEMBERSHIP)
        if (memberOfListId != null && memberOfListId <= 0) add(SmartListField.MEMBER_OF_LIST)
        // One show's episodes are an episode-scope rule; on a works scope it would promise a
        // filter the plan does not apply.
        if (showId != null && (showId <= 0 || !scope.isEpisodes)) add(SmartListField.SHOW)
        if (seasonNumber != null && (
                seasonNumber !in SMART_LIST_SEASON_RANGE || !scope.seasonSupported
                )
        ) {
            add(SmartListField.SEASON)
        }
        if (animeOnly && !scope.animeSupported) add(SmartListField.ANIME)
        // «أتابعها الآن» says a series is being watched, so a film scope can never hold one.
        if (watchState == SmartListWatchState.IN_PROGRESS && !scope.inProgressSupported) {
            add(SmartListField.WATCH_STATE)
        }
    }

    /**
     * Pairs of rules that cannot both mean anything: a list saved with one would never be able to
     * contain a row, so the editor refuses to save it instead of painting it empty forever.
     *
     * Kept apart from [invalidFields] on purpose: a list already saved by an older build must never
     * turn into «تحتاج إصلاح» because the app learned a new objection (D-E).
     */
    @Suppress("CyclomaticComplexMethod") // one readable branch per rule pair; splitting hides them.
    fun contradictions(scope: SmartListScope = SmartListScope.WORKS): Set<SmartListField> = buildSet {
        // «غير مقيّم» says there is no score; a bound on that score says there is one.
        if (unratedOnly && (minMyRating != null || maxMyRating != null)) {
            add(SmartListField.MIN_MY_RATING)
            add(SmartListField.MAX_MY_RATING)
        }
        // A score written within a window says there is a score; «غير مقيّم» says there is none.
        if (unratedOnly && ratedWithinDays != null) {
            add(SmartListField.RATED_WITHIN)
        }
        // A floor above the ceiling: no value can satisfy both.
        if (minImdbRating != null && maxImdbRating != null && minImdbRating > maxImdbRating) {
            add(SmartListField.MIN_IMDB)
            add(SmartListField.MAX_IMDB)
        }
        if (minMyRating != null && maxMyRating != null && minMyRating > maxMyRating) {
            add(SmartListField.MIN_MY_RATING)
            add(SmartListField.MAX_MY_RATING)
        }
        // «لم أشاهدها» and «شوهدت خلال … يوم» are each other's negation.
        if (watchedWithinDays != null && watchState == SmartListWatchState.UNWATCHED) {
            add(SmartListField.WATCHED_WITHIN)
            add(SmartListField.WATCH_STATE)
        }
        // «ليست في مكتبتي» needs no library row, so every rule that reads one can never match.
        if (inLibrary == false && needsLibraryRow(scope)) {
            add(SmartListField.LIBRARY_MEMBERSHIP)
            if (watchState == SmartListWatchState.WATCHED ||
                watchState == SmartListWatchState.IN_PROGRESS
            ) {
                add(SmartListField.WATCH_STATE)
            }
            if (inWatchlist == true) add(SmartListField.WATCHLIST)
            if (liked == true) add(SmartListField.LIKED)
            if (addedWithinDays != null) add(SmartListField.ADDED_WITHIN)
            if (!scope.isEpisodes && ratedWithinDays != null) add(SmartListField.RATED_WITHIN)
        }
    }

    /**
     * True when an active rule reads a `user_media` row — the one «ليست في مكتبتي» denies.
     *
     * An episode's «قيّمتها خلال» reads the episode's own date, not a library row, so the rule is
     * only tied to library membership on the works scope where it reads `user_media.ratedAt`.
     */
    private fun needsLibraryRow(scope: SmartListScope): Boolean =
        watchState == SmartListWatchState.WATCHED ||
            watchState == SmartListWatchState.IN_PROGRESS ||
            inWatchlist == true ||
            liked == true ||
            addedWithinDays != null ||
            (!scope.isEpisodes && ratedWithinDays != null)
}

/** A saved smart-list definition: a scope and the conditions evaluated inside it. */
data class SmartListDefinition(
    val schemaVersion: Int = SMART_LIST_SCHEMA_VERSION,
    val scope: SmartListScope = SmartListScope.WORKS,
    val conditions: SmartListConditions = SmartListConditions(),
) {

    val activeConditionCount: Int
        get() = listOfNotNull(
            conditions.yearFrom,
            conditions.yearTo,
            conditions.minImdbRating,
            conditions.maxImdbRating,
            conditions.minMyRating,
        ).size +
            (if (conditions.watchState == SmartListWatchState.ANY) 0 else 1) +
            (if (conditions.inWatchlist == null) 0 else 1) +
            (if (conditions.liked == null) 0 else 1) +
            (if (conditions.reviewed == null) 0 else 1) +
            (if (conditions.genreIds.isEmpty()) 0 else 1) +
            (if (conditions.maxMyRating == null) 0 else 1) +
            (if (conditions.unratedOnly) 1 else 0) +
            (if (conditions.watchedWithinDays == null) 0 else 1) +
            (if (conditions.addedWithinDays == null) 0 else 1) +
            (if (conditions.ratedWithinDays == null) 0 else 1) +
            (if (conditions.limit == null) 0 else 1) +
            (if (conditions.inLibrary == null) 0 else 1) +
            (if (conditions.memberOfListId == null) 0 else 1) +
            (if (conditions.showId == null) 0 else 1) +
            (if (conditions.seasonNumber == null) 0 else 1) +
            (if (conditions.animeOnly) 1 else 0)

    val isValid: Boolean get() = schemaVersion == SMART_LIST_SCHEMA_VERSION &&
        conditions.invalidFields(scope).isEmpty()

    /**
     * The one legal normalisation: a definition migrated from a build that silently sorted a
     * reversed year pair. New input is rejected instead of being rewritten here.
     */
    @Suppress("ReturnCount")
    fun withOrderedYears(): SmartListDefinition {
        val from = conditions.yearFrom ?: return this
        val to = conditions.yearTo ?: return this
        if (from <= to) return this
        return copy(conditions = conditions.copy(yearFrom = to, yearTo = from))
    }

    /** Language-free pieces the UI maps to resources; no Arabic or English text lives in the domain. */
    @Suppress("CyclomaticComplexMethod", "LongMethod")
    fun nameParts(): List<SmartListNamePart> = buildList {
        when (conditions.watchState) {
            SmartListWatchState.UNWATCHED -> add(SmartListNamePart.Unwatched)
            SmartListWatchState.WATCHED -> add(SmartListNamePart.Watched)
            SmartListWatchState.IN_PROGRESS -> add(SmartListNamePart.InProgress)
            SmartListWatchState.ANY -> Unit
        }
        when (conditions.inWatchlist) {
            true -> add(SmartListNamePart.Watchlist)
            false -> add(SmartListNamePart.NotWatchlist)
            null -> Unit
        }
        when (conditions.liked) {
            true -> add(SmartListNamePart.Liked)
            false -> add(SmartListNamePart.NotLiked)
            null -> Unit
        }
        // «حلقات Breaking Bad», not «حلقات · حلقات Breaking Bad»: a named show already says the
        // scope, and the show's own part carries the word «حلقات» with its title.
        val namedShow = conditions.showId != null
        if (!(scope == SmartListScope.EPISODES && namedShow)) {
            add(
                when (scope) {
                    SmartListScope.WORKS -> SmartListNamePart.Everything
                    SmartListScope.MOVIES -> SmartListNamePart.Movies
                    SmartListScope.SERIES -> SmartListNamePart.Series
                    SmartListScope.ANIME -> SmartListNamePart.Anime
                    SmartListScope.EPISODES -> SmartListNamePart.Episodes
                    SmartListScope.CHARACTERS -> SmartListNamePart.Characters
                    SmartListScope.PERSONS -> SmartListNamePart.Persons
                    SmartListScope.SEASONS -> SmartListNamePart.Seasons
                },
            )
        }
        val from = conditions.yearFrom
        val to = conditions.yearTo
        when {
            from != null && to != null -> add(
                if (from == to) {
                    SmartListNamePart.Year(from)
                } else {
                    SmartListNamePart.YearRange(minOf(from, to), maxOf(from, to))
                },
            )
            from != null -> add(SmartListNamePart.YearFrom(from))
            to != null -> add(SmartListNamePart.YearUntil(to))
        }
        if (conditions.genreIds.isNotEmpty()) {
            add(SmartListNamePart.Genres(conditions.genreIds.sorted()))
        }
        if (conditions.animeOnly && scope != SmartListScope.ANIME) add(SmartListNamePart.Anime)
        conditions.showId?.let { add(SmartListNamePart.OneShow(it)) }
        conditions.seasonNumber?.let { add(SmartListNamePart.Season(it)) }
        when (conditions.inLibrary) {
            true -> add(SmartListNamePart.InLibrary)
            false -> add(SmartListNamePart.NotInLibrary)
            null -> Unit
        }
        conditions.memberOfListId?.let { add(SmartListNamePart.MemberOfList(it)) }
        conditions.maxMyRating?.let { add(SmartListNamePart.MyRatingCeiling(it)) }
        if (conditions.unratedOnly) add(SmartListNamePart.Unrated)
        when (conditions.reviewed) {
            true -> add(SmartListNamePart.Reviewed)
            false -> add(SmartListNamePart.Unreviewed)
            null -> Unit
        }
        conditions.watchedWithinDays?.let { add(SmartListNamePart.WatchedWithin(it)) }
        conditions.addedWithinDays?.let { add(SmartListNamePart.AddedWithin(it)) }
        conditions.ratedWithinDays?.let { add(SmartListNamePart.RatedWithin(it)) }
        conditions.minImdbRating?.let { add(SmartListNamePart.ImdbFloor(it)) }
        conditions.maxImdbRating?.let { add(SmartListNamePart.ImdbCeiling(it)) }
        conditions.minMyRating?.let { add(SmartListNamePart.MyRatingFloor(it)) }
        conditions.limit?.let { add(SmartListNamePart.Limit(it)) }
    }

    companion object {
        /** The widest definition: every work known locally, no conditions. */
        val ALL: SmartListDefinition = SmartListDefinition()
    }
}

/** One language-free piece of a suggested name; the UI owns every word. */
sealed interface SmartListNamePart {
    data object Everything : SmartListNamePart
    data object Unwatched : SmartListNamePart
    data object Watched : SmartListNamePart
    data object Watchlist : SmartListNamePart
    data object NotWatchlist : SmartListNamePart
    data object Liked : SmartListNamePart
    data object NotLiked : SmartListNamePart
    data object InProgress : SmartListNamePart
    data object Movies : SmartListNamePart
    data object Series : SmartListNamePart
    data object Episodes : SmartListNamePart
    data object Characters : SmartListNamePart
    data object Persons : SmartListNamePart
    data object Seasons : SmartListNamePart
    data class Year(val year: Int) : SmartListNamePart
    data class YearFrom(val year: Int) : SmartListNamePart
    data class YearUntil(val year: Int) : SmartListNamePart
    data class YearRange(val from: Int, val to: Int) : SmartListNamePart

    /** Genres by their TMDB ids: the UI owns the names, which the catalogue already localizes. */
    data class Genres(val genreIds: List<Int>) : SmartListNamePart

    /** One show's episodes, by the show's id; the UI owns its title. */
    data class OneShow(val showId: Long) : SmartListNamePart

    /** One season's episodes, by the season number. */
    data class Season(val number: Int) : SmartListNamePart
    data object InLibrary : SmartListNamePart
    data object NotInLibrary : SmartListNamePart

    /** A manual list's rows, by that list's id; the UI owns its name. */
    data class MemberOfList(val listId: Long) : SmartListNamePart
    data class ImdbFloor(val rating: Double) : SmartListNamePart
    data class ImdbCeiling(val rating: Double) : SmartListNamePart
    data class MyRatingFloor(val rating: Double) : SmartListNamePart
    data class MyRatingCeiling(val rating: Double) : SmartListNamePart
    data object Unrated : SmartListNamePart
    data object Reviewed : SmartListNamePart
    data object Unreviewed : SmartListNamePart
    data class WatchedWithin(val days: Int) : SmartListNamePart
    data class AddedWithin(val days: Int) : SmartListNamePart
    data class RatedWithin(val days: Int) : SmartListNamePart

    /** «أنمي فقط» — Japanese anime. */
    data object Anime : SmartListNamePart

    /** «أفضل N» / «أول N» — the result cap; the UI picks the word from the list's order. */
    data class Limit(val count: Int) : SmartListNamePart
}

/** The separator of the language-free name pieces; the UI joins the localized pieces with it. */
const val SMART_LIST_NAME_SEPARATOR = " · "

/** The identity of a result or an exception. One key format for works, one for episodes. */
sealed interface SmartListTarget {
    val key: String

    data class Work(val mediaType: String, val mediaId: Long) : SmartListTarget {
        override val key: String get() = libraryKey(mediaType, mediaId)
    }

    data class Episode(
        val showMediaType: String,
        val showId: Long,
        val season: Int,
        val episode: Int,
    ) : SmartListTarget {
        // The same key a rated or watched episode uses in every other surface of the app. No
        // external, renumberable episode id takes part in the identity.
        override val key: String get() = "$showMediaType:$showId:s$season:e$episode"
    }

    /** A season, person or character row kept by its own `ListItemRef` key. */
    data class Other(override val key: String) : SmartListTarget

    companion object {
        private val EPISODE_KEY_REGEX = Regex("^([a-z]+):(\\d+):s(\\d+):e(\\d+)$")
        private val WORK_KEY_REGEX = Regex("^([a-z]+):(\\d+)$")

        @Suppress("ReturnCount")
        fun fromKey(key: String): SmartListTarget? {
            val episode = EPISODE_KEY_REGEX.matchEntire(key)
            if (episode != null) {
                val showId = episode.groupValues[2].toLongOrNull() ?: return null
                val season = episode.groupValues[3].toIntOrNull() ?: return null
                val episodeNumber = episode.groupValues[4].toIntOrNull() ?: return null
                return Episode(
                    showMediaType = episode.groupValues[1],
                    showId = showId,
                    season = season,
                    episode = episodeNumber,
                )
            }
            val work = WORK_KEY_REGEX.matchEntire(key)
            if (work != null) {
                val type = work.groupValues[1]
                if (type == "movie" || type == "tv") {
                    val mediaId = work.groupValues[2].toLongOrNull() ?: return null
                    return Work(type, mediaId)
                }
            }
            return if (parseListItemKey(key) != null) Other(key) else null
        }
    }
}

/**
 * One hidden work with the title/image captured when it was hidden, for the «المخفي» dialog.
 *
 * The identity is always [target]; [title] and [imagePath] are a best-effort display snapshot so
 * the user can recognise the row even when the work is not currently in the library/catalog.
 * Older rows and backup-restored exceptions have no snapshot and show the localized fallback.
 */
data class SmartListHiddenTarget(
    val target: SmartListTarget,
    val title: String? = null,
    val imagePath: String? = null,
)

/** An ordering of results. It is a display setting; matching never depends on it. */
enum class SmartListSort(val raw: String) {
    RELEVANCE("relevance"),
    NAME("name"),
    ADDED("added"),
    RATING("rating"),
    PUBLIC_RATING("public_rating"),
    YEAR("year"),
    ;

    companion object {
        fun fromRaw(raw: String?): SmartListSort =
            entries.firstOrNull { it.raw == raw } ?: RELEVANCE
    }
}

fun SmartListSort.toViewSort(): ListSortMode = when (this) {
    SmartListSort.RELEVANCE -> ListSortMode.RELEVANCE
    SmartListSort.NAME -> ListSortMode.NAME
    SmartListSort.ADDED -> ListSortMode.ADDED
    SmartListSort.RATING -> ListSortMode.RATING
    SmartListSort.PUBLIC_RATING -> ListSortMode.PUBLIC_RATING
    SmartListSort.YEAR -> ListSortMode.YEAR
}

/** Null means manual ordering, which a smart list does not have. */
fun ListSortMode.toSmartSort(): SmartListSort? = when (this) {
    ListSortMode.MANUAL -> null
    ListSortMode.RELEVANCE -> SmartListSort.RELEVANCE
    ListSortMode.NAME -> SmartListSort.NAME
    ListSortMode.ADDED -> SmartListSort.ADDED
    ListSortMode.RATING -> SmartListSort.RATING
    ListSortMode.PUBLIC_RATING -> SmartListSort.PUBLIC_RATING
    ListSortMode.YEAR -> SmartListSort.YEAR
}

/** A page of live results, with the count and cover drawn from the very same query. */
data class SmartListPage(
    val items: List<ListItem>,
    val totalCount: Int,
    val coverPath: String?,
)

/** The editor's and the hub tile's answer before and after the list is saved. */
data class SmartListPreview(val itemCount: Int, val coverPath: String?)

/**
 * What one materialised smart list holds, as last refreshed.
 *
 * [episodeCount] is the list's own episode rows, not the episodes of its series: a scope of works
 * counts none, an episode scope counts all of them.
 */
data class SmartListStats(
    val totalCount: Int,
    val movieCount: Int,
    val seriesCount: Int,
    val episodeCount: Int,
    val coverPath: String?,
)

/** A definition that could not be migrated: its original payload is kept for diagnosis. */
data class SmartListRepair(
    val sourcePayload: String?,
    val reason: String,
)

/** The three legal states of a row in the library hub. */
sealed interface CustomListKind {
    data object Manual : CustomListKind
    data class Smart(val definition: SmartListDefinition) : CustomListKind
    data class NeedsRepair(val repair: SmartListRepair) : CustomListKind
}

/** `8.0` reads as `8`, `7.5` stays `7.5`; used by the UI when it formats a rule value. */
fun smartRatingText(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
