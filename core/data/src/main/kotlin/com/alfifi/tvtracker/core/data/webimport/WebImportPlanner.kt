package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import kotlinx.serialization.json.JsonPrimitive

/** One folder to create, in payload order. */
internal data class PlannedFolder(
    val sourceId: String,
    val name: String,
    val parentSourceId: String?,
    val sortOrder: Int,
    val createdAt: Long,
)

/** One item to write: the typed reference plus everything the web knew about it. */
internal data class PlannedItem(
    val ref: ListItemRef,
    val itemKey: String,
    val position: Int,
    val personalRating: Double?,
    val isLiked: Boolean,
    val review: String?,
    val watchedDate: Long?,
    val reviewed: Boolean,
    val primaryImageSource: String?,
    val secondaryImageSource: String?,
) {
    val hasPersonalState: Boolean
        get() = personalRating != null || isLiked || review != null || watchedDate != null || reviewed
}

/** One list to create (or merge into), its items in the web's own order. */
internal data class PlannedList(
    val sourceId: String,
    val name: String,
    /** The web's `details.summary` — the list's own description, shown above its items. */
    val description: String?,
    val viewMode: ListViewMode,
    val contentType: String?,
    val fields: Set<ListField>,
    val parentSourceId: String?,
    val sortOrder: Int,
    val createdAt: Long,
    val items: List<PlannedItem>,
)

/** One `user_media` row: a title's personal state as the details pages stored it. */
internal data class PlannedUserMedia(
    /** Always a movie or a series — the flat keys only ever address a whole title. */
    val ref: ListItemRef,
    val itemKey: String,
    val rating: Double?,
    val isLiked: Boolean,
    val review: String?,
    val isWatched: Boolean,
    /** Epoch millis, converted from the web's `'yyyy-MM-dd'`. */
    val watchedAt: Long?,
    val isInWatchlist: Boolean = false,
    /** App-owned rating date; null for payloads written before the block existed. */
    val ratedAt: Long? = null,
)

/** One `favorite_people` row. */
internal data class PlannedFavoritePerson(
    val personId: Long,
    val name: String,
    val profilePath: String?,
    val lastCheckedWorkIds: String,
)

/** One `subscriptions` row. */
internal data class PlannedSubscription(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val lastKnownSeason: Int?,
    val lastKnownEpisode: String?,
    val lastAnnouncedSeason: Int?,
    val notifyNewSeason: Boolean,
    val notifyNewEpisodes: Boolean,
    /** Epoch millis parsed from `subscribed_at`; null when the web carried no usable stamp. */
    val createdAt: Long?,
)

/** One `episodes` row the payload implies — from a web rating record or the app's own progress block. */
internal data class PlannedEpisode(
    val showId: Long,
    val season: Int,
    val episode: Int,
    val userRating: Double?,
    val watchedAt: Long?,
    val isLiked: Boolean = false,
    val review: String? = null,
    /** True when the payload actually says the episode was viewed, not merely rated. */
    val isWatched: Boolean = false,
    /** When the score was set; the app dates an episode by it, the web has no such field. */
    val ratedAt: Long? = null,
    /** Episode count of the season when it was last touched. */
    val seasonTotal: Int? = null,
)

/** One regular-series episode implied by a completed series (`watched_tv_<id>`). */
internal data class PlannedCompletedEpisode(
    val showId: Long,
    val season: Int,
    val episode: Int,
    val watchedAt: Long?,
    val seasonTotal: Int,
)

/** One smart-list definition the payload carries, still in its stored shape. */
internal data class PlannedSmartList(
    val sourceId: String,
    val payload: String,
    /** The exceptions, filtered to keys the domain can name. */
    val hidden: List<String>,
)

/** The whole payload, translated into app terms and counted, before anything is written. */
internal data class WebImportPlan(
    val folders: List<PlannedFolder>,
    val lists: List<PlannedList>,
    val userMedia: List<PlannedUserMedia>,
    val favoritePeople: List<PlannedFavoritePerson>,
    val subscriptions: List<PlannedSubscription>,
    /** Episode-level `personalRating_*` records; the web has no separate watched-episode store. */
    val episodes: List<PlannedEpisode> = emptyList(),
    /** Saved smart-list definitions and their exceptions. */
    val smartLists: List<PlannedSmartList> = emptyList(),
    val warnings: List<String>,
) {
    val itemCount: Int get() = lists.sumOf { it.items.size }

    val ratingCount: Int get() = lists.sumOf { list -> list.items.count { it.personalRating != null } }

    val imageCount: Int get() = lists.sumOf { list ->
        list.items.count { it.primaryImageSource != null || it.secondaryImageSource != null }
    }
}

/**
 * Translates a [WebBackup] into rows the database can take, without touching the database.
 *
 * The rules that matter for "nothing is lost":
 * - every key the web stored is kept in order; a key that is not a valid item key is dropped with a
 *   warning (nothing disappears silently),
 * - a personal rating is converted from the web's scale to the app's single 10-point scale,
 * - the web's `details` object becomes the app's field set through [ListFieldsCodec], which keeps
 *   every flag — including the two the web's editor never showed.
 *
 * One importer pass, expressed as one private function per payload section.
 */
@Suppress("TooManyFunctions")
internal object WebImportPlanner {

    private const val MAX_REVIEW_LENGTH = 500

    /** App-only toggles a web list always implies (a poster column and a metadata line). */
    private val APP_LAYOUT_FIELDS = setOf(ListField.IMAGE, ListField.SUBTITLE, ListField.WORK_TITLE)

    fun plan(backup: WebBackup, text: WebImportText = DefaultWebImportText): WebImportPlan {
        val warnings = backup.warnings.toMutableList()
        val folders = plannedFolders(backup, text)
        // A list whose folder never made it into the payload is promoted to the root instead of
        // being dropped by a missing foreign key.
        val lists = plannedLists(backup, backup.folders.associateBy { it.sourceId }, warnings, text)
        return WebImportPlan(
            folders = folders,
            lists = lists,
            userMedia = userMedia(backup),
            favoritePeople = plannedFavoritePeople(backup),
            subscriptions = plannedSubscriptions(backup),
            episodes = episodesOf(backup),
            smartLists = plannedSmartLists(backup),
            warnings = warnings.distinct(),
        )
    }

    /**
     * The app-owned definitions, with their exceptions kept only where the domain can name them:
     * an unreadable key is dropped instead of being stored as an exception that hides nothing.
     */
    private fun plannedSmartLists(backup: WebBackup): List<PlannedSmartList> =
        backup.smartLists.map { record ->
            PlannedSmartList(
                sourceId = record.sourceId,
                payload = record.payload,
                hidden = record.hidden.filter { key -> SmartListTarget.fromKey(key) != null },
            )
        }

    private fun plannedFolders(
        backup: WebBackup,
        text: WebImportText,
    ): List<PlannedFolder> = backup.folders.mapIndexed { index, folder ->
        PlannedFolder(
            sourceId = folder.sourceId,
            name = folder.name.ifBlank { text.folderFallback() },
            parentSourceId = folder.parentSourceId,
            sortOrder = index,
            createdAt = folder.createdAt,
        )
    }

    private fun plannedLists(
        backup: WebBackup,
        foldersById: Map<String, WebFolderRecord>,
        warnings: MutableList<String>,
        text: WebImportText,
    ): List<PlannedList> = backup.lists.mapIndexed { index, list ->
        val items = list.itemKeys.mapNotNull { key ->
            val ref = parseListItemKey(key)
            if (ref == null) {
                warnings += text.unreadableRef(key)
                return@mapNotNull null
            }
            item(
                backup = backup,
                listSourceId = list.sourceId,
                key = key,
                ref = ref,
            )
        }.withPositions()
        PlannedList(
            sourceId = list.sourceId,
            name = list.name,
            description = descriptionOf(list),
            viewMode = ListViewMode.fromRaw(list.viewType),
            contentType = list.contentType?.takeIf { it.isNotBlank() },
            fields = fieldsOf(list),
            parentSourceId = list.parentSourceId?.takeIf { it in foldersById },
            sortOrder = index,
            createdAt = list.createdAt,
            items = items,
        )
    }

    private fun plannedFavoritePeople(backup: WebBackup): List<PlannedFavoritePerson> =
        backup.favoritePeople.map { person ->
            PlannedFavoritePerson(
                personId = person.personId,
                name = person.name,
                profilePath = person.profilePath,
                lastCheckedWorkIds = person.lastCheckedWorkIds,
            )
        }

    private fun plannedSubscriptions(backup: WebBackup): List<PlannedSubscription> =
        backup.subscriptions.map { subscription ->
            PlannedSubscription(
                mediaId = subscription.mediaId,
                mediaType = subscription.mediaType,
                title = subscription.title,
                posterPath = subscription.posterPath,
                lastKnownSeason = subscription.lastKnownSeason,
                lastKnownEpisode = subscription.lastKnownEpisode,
                lastAnnouncedSeason = subscription.lastAnnouncedSeason,
                notifyNewSeason = subscription.notifyNewSeason,
                notifyNewEpisodes = subscription.notifyNewEpisodes,
                createdAt = WebDates.parseInstant(subscription.subscribedAt),
            )
        }

    /**
     * Every episode the payload carries a decision for.
     *
     * Two sources, merged: the episode's **own** record (an unscoped `personalRating_<itemKey>`, a
     * rating/like/review that is *not* a viewing — the web only ever had a series-level watched
     * toggle) and the app's `episodeProgress` block, which is the only place a watched flag and its
     * date exist. A record from the app block wins where both speak, and its watched flag is what
     * marks the row watched; a web rating alone still leaves the row unwatched.
     *
     * A **list-scoped** record (`personalRating_<listId>_<itemKey>`) is deliberately not a source.
     * That score belongs to the list row it was given in — `custom_list_items.personalRating`, which
     * [WebImportRepositoryImpl.importList] restores — and lifting it here made a score given inside a
     * list surface as the episode's own rating on the series page and in «تقييماتي». The two stores
     * are independent: the list reads its row, the episode reads its own record.
     */
    private fun episodesOf(backup: WebBackup): List<PlannedEpisode> {
        val episodes = LinkedHashMap<Triple<Long, Int, Int>, PlannedEpisode>()
        backup.globalPersonal.forEach { (key, personal) -> addWebRecord(episodes, backup, key, personal) }
        backup.episodes.forEach { record ->
            val key = Triple(record.showId, record.season, record.episode)
            episodes[key] = record.mergedWith(episodes[key])
        }
        return episodes.values.toList()
    }

    /**
     * A completed series (`watched_tv_<id>`) means every regular episode was watched — the same
     * contract the app's own «إنهاء المسلسل» action implements. The web never stored the episode
     * list, so [seasons] comes from the TMDB details the import already fetched: season 0/specials
     * are skipped, and each regular season expands to episode numbers `1..episodeCount`.
     */
    fun completedSeriesEpisodes(
        planned: PlannedUserMedia,
        seasons: List<SeasonSummary>,
    ): List<PlannedCompletedEpisode> {
        val series = (planned.ref as? ListItemRef.Series)
            ?.takeIf { planned.isWatched }
            ?: return emptyList()
        return seasons
            .filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            .flatMap { season ->
                (1..season.episodeCount).map { number ->
                    PlannedCompletedEpisode(
                        showId = series.mediaId,
                        season = season.seasonNumber,
                        episode = number,
                        watchedAt = planned.watchedAt,
                        seasonTotal = season.episodeCount,
                    )
                }
            }
    }

    /**
     * One title can appear in three web stores: the details pages' flat keys, a global
     * `personalRating_*` fallback, and `mlate`/`tvlate`. They are merged into one `user_media` row
     * so a title that was only ever queued in «لاحقاً» still exists, and a global list rating is not
     * silently lost just because no flat key was written.
     */
    private fun userMedia(backup: WebBackup): List<PlannedUserMedia> {
        val titles = LinkedHashMap<String, PlannedUserMedia>()
        backup.titlePersonal.forEach { (key, personal) ->
            flatTitle(key, personal, backup)?.let { titles[key] = it }
        }
        backup.globalPersonal.forEach { (key, personal) ->
            mergeGlobalTitle(titles, key, personal, backup)
        }
        applyWatchlist(titles, backup)
        return titles.values.toList()
    }

    private fun mergeGlobalTitle(
        titles: MutableMap<String, PlannedUserMedia>,
        key: String,
        personal: WebPersonalRecord,
        backup: WebBackup,
    ) {
        val ref = parseListItemKey(key) ?: return
        if (ref !is ListItemRef.Movie && ref !is ListItemRef.Series) return
        val rating = RatingScale.fromWeb(personal.rating, backup.ratingScale)
        val review = personal.review?.take(MAX_REVIEW_LENGTH)
        val watched = personal.reviewed || personal.watchedDate != null
        val existing = titles[key]
        titles[key] = if (existing == null) {
            PlannedUserMedia(
                ref = ref,
                itemKey = key,
                rating = rating,
                isLiked = personal.liked,
                review = review,
                isWatched = watched,
                watchedAt = personal.watchedDate,
            )
        } else {
            existing.copy(
                rating = existing.rating ?: rating,
                isLiked = existing.isLiked || personal.liked,
                review = existing.review ?: review,
                isWatched = existing.isWatched || watched,
                watchedAt = existing.watchedAt ?: personal.watchedDate,
            )
        }
    }

    private fun applyWatchlist(
        titles: MutableMap<String, PlannedUserMedia>,
        backup: WebBackup,
    ) {
        val watchlistKeys = buildList {
            backup.watchlistMovieIds.forEach { id -> add("movie:$id") }
            backup.watchlistSeriesIds.forEach { id -> add("tv:$id") }
        }
        watchlistKeys.forEach { key ->
            val existing = titles[key]
            titles[key] = existing?.copy(isInWatchlist = true) ?: watchlistTitle(key) ?: return@forEach
        }
    }

    private fun watchlistTitle(key: String): PlannedUserMedia? {
        val ref = parseListItemKey(key)
        if (ref !is ListItemRef.Movie && ref !is ListItemRef.Series) return null
        return PlannedUserMedia(
            ref = ref,
            itemKey = key,
            rating = null,
            isLiked = false,
            review = null,
            isWatched = false,
            watchedAt = null,
            isInWatchlist = true,
        )
    }

    /** A flat-key record only addresses a whole title, so a season or episode key is impossible. */
    private fun flatTitle(
        key: String,
        personal: WebTitlePersonal,
        backup: WebBackup,
    ): PlannedUserMedia? {
        val ref = parseListItemKey(key)
        if (ref !is ListItemRef.Movie && ref !is ListItemRef.Series) return null
        return PlannedUserMedia(
            ref = ref,
            itemKey = key,
            rating = RatingScale.fromWeb(personal.rating, backup.ratingScale),
            isLiked = personal.liked,
            review = personal.review?.take(MAX_REVIEW_LENGTH),
            isWatched = personal.watched,
            watchedAt = WebDates.parseDay(personal.watchedDate),
            ratedAt = personal.ratedAt,
        )
    }

    private fun item(
        backup: WebBackup,
        listSourceId: String,
        key: String,
        ref: ListItemRef,
    ): PlannedItem {
        val personal = backup.personalFor(listSourceId, key)
        return PlannedItem(
            ref = ref,
            itemKey = key,
            position = 0, // renumbered by withPositions() at the call site
            personalRating = RatingScale.fromWeb(personal?.rating, backup.ratingScale),
            isLiked = personal?.liked ?: false,
            review = personal?.review?.take(MAX_REVIEW_LENGTH),
            watchedDate = personal?.watchedDate,
            reviewed = personal?.reviewed ?: false,
            primaryImageSource = backup.primaryImage(listSourceId, key),
            secondaryImageSource = backup.secondaryImage(listSourceId, key),
        )
    }

    /** The web's `details` object, or the app's default when the list predates it. */
    private fun fieldsOf(list: WebListRecord): Set<ListField> {
        val details = list.details ?: return ListField.DEFAULT
        // `ListFieldsCodec` speaks the web's object shape; reuse it so both directions agree.
        // The three app-only layout toggles have no web counterpart, so they are switched on:
        // the web always drew a poster column and a metadata line under the title.
        return ListFieldsCodec.fromWebObject(details) + APP_LAYOUT_FIELDS
    }

    /**
     * The list's description, which the web keeps inside `details` rather than in a column.
     *
     * The app's own single-list export writes it at the root and the reader moves it here, so this
     * is the one place both shapes converge; without it the export→import round trip lost the text.
     */
    private fun descriptionOf(list: WebListRecord): String? =
        (list.details?.get("summary") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    /** Re-numbers the surviving items so a dropped key never leaves a hole in the order. */
    private fun List<PlannedItem>.withPositions(): List<PlannedItem> =
        mapIndexed { index, item -> item.copy(position = index) }
}

/** One `personalRating_*` record, kept only when it carries a decision and names an episode. */
private fun addWebRecord(
    target: MutableMap<Triple<Long, Int, Int>, PlannedEpisode>,
    backup: WebBackup,
    key: String,
    personal: WebPersonalRecord?,
) {
    val record = personal?.takeIf { it.hasDecision } ?: return
    val ref = parseListItemKey(key) as? ListItemRef.Episode ?: return
    target[Triple(ref.showId, ref.seasonNumber, ref.episodeNumber)] = PlannedEpisode(
        showId = ref.showId,
        season = ref.seasonNumber,
        episode = ref.episodeNumber,
        userRating = RatingScale.fromWeb(record.rating, backup.ratingScale),
        isLiked = record.liked,
        review = record.review?.take(EPISODE_REVIEW_LIMIT),
        watchedAt = record.watchedDate,
        isWatched = record.watchedDate != null,
    )
}

/** The app's own record wins where both stores describe the same episode. */
private fun WebEpisodeRecord.mergedWith(previous: PlannedEpisode?): PlannedEpisode = PlannedEpisode(
    showId = showId,
    season = season,
    episode = episode,
    userRating = userRating ?: previous?.userRating,
    isLiked = isLiked || previous?.isLiked == true,
    review = review?.take(EPISODE_REVIEW_LIMIT) ?: previous?.review,
    watchedAt = watchedAt ?: previous?.watchedAt,
    isWatched = isWatched || watchedAt != null || previous?.isWatched == true,
    ratedAt = ratedAt ?: previous?.ratedAt,
    seasonTotal = seasonTotal ?: previous?.seasonTotal,
)

/** Same 500-character budget an episode review has everywhere else in the app. */
private const val EPISODE_REVIEW_LIMIT = 500
