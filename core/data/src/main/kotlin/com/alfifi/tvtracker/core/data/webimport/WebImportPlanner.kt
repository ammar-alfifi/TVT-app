package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.domain.model.parseListItemKey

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

/** The whole payload, translated into app terms and counted, before anything is written. */
internal data class WebImportPlan(
    val folders: List<PlannedFolder>,
    val lists: List<PlannedList>,
    val userMedia: List<PlannedUserMedia>,
    val favoritePeople: List<PlannedFavoritePerson>,
    val subscriptions: List<PlannedSubscription>,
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
 */
internal object WebImportPlanner {

    private const val MAX_REVIEW_LENGTH = 500

    /** App-only toggles a web list always implies (a poster column and a metadata line). */
    private val APP_LAYOUT_FIELDS = setOf(ListField.IMAGE, ListField.SUBTITLE, ListField.WORK_TITLE)

    fun plan(backup: WebBackup): WebImportPlan {
        val warnings = backup.warnings.toMutableList()
        val folders = backup.folders.mapIndexed { index, folder ->
            PlannedFolder(
                sourceId = folder.sourceId,
                name = folder.name.ifBlank { "مجلد" },
                parentSourceId = folder.parentSourceId,
                sortOrder = index,
                createdAt = folder.createdAt,
            )
        }
        val foldersById = backup.folders.associateBy { it.sourceId }
        val lists = backup.lists.mapIndexed { index, list ->
            val items = list.itemKeys.mapNotNull { key ->
                val ref = parseListItemKey(key)
                if (ref == null) {
                    warnings += "مفتاح غير مفهوم: $key"
                    return@mapNotNull null
                }
                item(
                    backup = backup,
                    listSourceId = list.sourceId,
                    key = key,
                    ref = ref,
                    position = 0,
                )
            }.withPositions()
            PlannedList(
                sourceId = list.sourceId,
                name = list.name,
                viewMode = ListViewMode.fromRaw(list.viewType),
                contentType = list.contentType?.takeIf { it.isNotBlank() },
                fields = fieldsOf(list),
                parentSourceId = list.parentSourceId?.takeIf { it in foldersById },
                sortOrder = index,
                createdAt = list.createdAt,
                items = items,
            )
        }
        // A list whose folder never made it into the payload is promoted to the root instead of
        // being dropped by a missing foreign key.
        return WebImportPlan(
            folders = folders,
            lists = lists,
            userMedia = backup.titlePersonal.mapNotNull { (key, personal) -> userMedia(key, personal, backup) },
            favoritePeople = backup.favoritePeople.map { person ->
                PlannedFavoritePerson(
                    personId = person.personId,
                    name = person.name,
                    profilePath = person.profilePath,
                    lastCheckedWorkIds = person.lastCheckedWorkIds,
                )
            },
            subscriptions = backup.subscriptions.map { subscription ->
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
                    createdAt = WebDates.parseDay(subscription.subscribedAt),
                )
            },
            warnings = warnings.distinct(),
        )
    }

    /** A flat-key record only addresses a whole title, so a season or episode key is impossible. */
    private fun userMedia(
        key: String,
        personal: WebTitlePersonal,
        backup: WebBackup,
    ): PlannedUserMedia? {
        val ref = parseListItemKey(key) ?: return null
        if (ref !is ListItemRef.Movie && ref !is ListItemRef.Series) return null
        return PlannedUserMedia(
            ref = ref,
            itemKey = key,
            rating = RatingScale.fromWeb(personal.rating, backup.ratingScale),
            isLiked = personal.liked,
            review = personal.review?.take(MAX_REVIEW_LENGTH),
            isWatched = personal.watched,
            watchedAt = WebDates.parseDay(personal.watchedDate),
        )
    }

    private fun item(
        backup: WebBackup,
        listSourceId: String,
        key: String,
        ref: ListItemRef,
        position: Int,
    ): PlannedItem {
        val personal = backup.personalFor(listSourceId, key)
        return PlannedItem(
            ref = ref,
            itemKey = key,
            position = position,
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

    /** Re-numbers the surviving items so a dropped key never leaves a hole in the order. */
    private fun List<PlannedItem>.withPositions(): List<PlannedItem> =
        mapIndexed { index, item -> item.copy(position = index) }
}
