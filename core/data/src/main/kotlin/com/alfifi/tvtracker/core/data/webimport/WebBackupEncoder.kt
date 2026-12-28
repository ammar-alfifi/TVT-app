package com.alfifi.tvtracker.core.data.webimport

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Re-encodes a decoded [WebBackup] into a payload the web's `restore()` accepts.
 *
 * This is the half that makes the codec bidirectional: every typed record becomes the exact key the
 * web wrote it under, and every key the app does not model comes back untouched from
 * [WebBackup.raw]. Encoding a payload that was just decoded is therefore stable — the property the
 * round-trip tests pin, and the reason a restore followed by a backup cannot lose a key.
 *
 * The export path ([WebBackupWriter]) writes the same shape from database rows; both share
 * [WebWire], so the two encoders cannot drift apart.
 */
internal object WebBackupEncoder {

    fun encode(backup: WebBackup): String {
        val generated = mutableMapOf<String, String>()
        generated[WebPayloadRules.KEY_TABS] = tabsJson(backup)
        generated[WebPayloadRules.KEY_INDEX_SCALE] = backup.ratingScale.toString()
        generated[WebPayloadRules.KEY_WATCHLIST_MOVIES] = WebWire.arrayOfStrings(
            backup.watchlistMovieIds.sorted().map(Long::toString),
        )
        generated[WebPayloadRules.KEY_WATCHLIST_SERIES] = WebWire.arrayOfStrings(
            backup.watchlistSeriesIds.sorted().map(Long::toString),
        )

        backup.lists.forEach { list ->
            generated[WebPayloadRules.KEY_ITEMS_PREFIX + list.sourceId] = WebWire.arrayOfStrings(list.itemKeys)
        }
        backup.listPersonal.forEach { (scoped, record) ->
            val separator = scoped.indexOf('|')
            if (separator <= 0) return@forEach
            val listId = scoped.substring(0, separator)
            val itemKey = scoped.substring(separator + 1)
            generated["${WebPayloadRules.KEY_PERSONAL_PREFIX}${listId}_$itemKey"] = personalJson(record)
        }
        backup.globalPersonal.forEach { (itemKey, record) ->
            generated[WebPayloadRules.KEY_PERSONAL_PREFIX + itemKey] = personalJson(record)
        }
        generated.putAll(backup.images)
        writeTitlePersonal(backup, generated)
        if (backup.favoritePeople.isNotEmpty()) {
            generated[WebPayloadRules.KEY_FAVORITE_PEOPLE] = WebWire.favoritePeopleJson(
                backup.favoritePeople.map { person ->
                    WebFavoritePersonRow(
                        personId = person.personId,
                        name = person.name,
                        profilePath = person.profilePath,
                        lastCheckedWorkIds = person.lastCheckedWorkIds,
                    )
                },
            ).toString()
        }
        if (backup.subscriptions.isNotEmpty()) {
            generated[WebPayloadRules.KEY_SUBSCRIPTIONS] = subscriptionsJson(backup)
        }
        if (backup.episodes.isNotEmpty()) {
            generated[WebPayloadRules.KEY_EPISODE_PROGRESS] = WebWire.episodeProgressJson(backup.episodes)
        }
        if (backup.smartLists.isNotEmpty()) {
            generated[WebPayloadRules.KEY_SMART_LISTS] = WebWire.smartListsJson(
                backup.smartLists.map { record ->
                    WebWire.WebSmartListRow(
                        sourceId = record.sourceId,
                        payload = record.payload,
                        hidden = record.hidden,
                    )
                },
            )
        }

        return buildJsonObject {
            backup.raw.filterKeys { key -> !WebPayloadRules.isModelled(key) }
                .forEach { (key, value) -> put(key, value) }
            generated.forEach { (key, value) -> put(key, value) }
        }.toString()
    }

    /** `customTabs` rebuilt from the decoded folders and lists, folders first. */
    private fun tabsJson(backup: WebBackup): String {
        val tabs = buildList {
            backup.folders.forEach { folder ->
                add(
                    buildJsonObject {
                        put("id", folder.sourceId)
                        put("type", "folder")
                        put("tabName", folder.name)
                        folder.parentSourceId?.let { put("parentId", it) }
                        put("createdAt", folder.createdAt)
                    },
                )
            }
            backup.lists.forEach { list ->
                add(
                    buildJsonObject {
                        put("id", list.sourceId)
                        put("type", "list")
                        put("tabName", list.name)
                        list.parentSourceId?.let { put("parentId", it) }
                        put("viewType", list.viewType)
                        list.contentType?.let { put("contentType", it) }
                        list.details?.let { put("details", it) }
                        put("createdAt", list.createdAt)
                    },
                )
            }
        }
        return JsonArray(tabs).toString()
    }

    /** The flat title keys plus the app-owned rating-date block for the same titles. */
    private fun writeTitlePersonal(backup: WebBackup, target: MutableMap<String, String>) {
        backup.titlePersonal.forEach { (itemKey, title) -> writeFlatTitle(itemKey, title, target) }
        val ratingDates = backup.titlePersonal.mapNotNull { (itemKey, title) ->
            title.ratedAt?.takeIf { it > 0L && (title.rating ?: 0.0) > 0.0 }
                ?.let { stamp -> itemKey to stamp }
        }.toMap()
        if (ratingDates.isNotEmpty()) {
            target[WebPayloadRules.KEY_TITLE_RATING_DATES] = WebWire.titleRatingDatesJson(ratingDates)
        }
    }

    private fun personalJson(record: WebPersonalRecord): String = WebWire.personalJson(
        rating = record.rating,
        reviewed = record.reviewed,
        liked = record.liked,
        review = record.review,
        watchedDate = record.watchedDate,
    ).toString()

    /** The details pages' flat keys for one title (`tv:1396` → `rating_tv_1396`). */
    private fun writeFlatTitle(
        itemKey: String,
        title: WebTitlePersonal,
        target: MutableMap<String, String>,
    ) {
        val separator = itemKey.indexOf(':')
        if (separator <= 0) return
        val series = itemKey.substring(0, separator) == "tv"
        val mediaId = itemKey.substring(separator + 1)
        fun flat(base: String) = if (series) "${base}_tv_$mediaId" else "${base}_$mediaId"

        title.rating?.takeIf { it > 0.0 }?.let { target[flat("rating")] = WebWire.formatRating(it) }
        if (title.liked) target[flat("like")] = "true"
        title.review?.takeIf { it.isNotBlank() }?.let { target[flat("review")] = it }
        if (title.watched) target[flat("watched")] = "true"
        title.watchedDate?.takeIf { it.isNotBlank() }?.let { day ->
            target[if (series) "watched_date_tv_$mediaId" else "watch_date_$mediaId"] = day
        }
    }

    private fun subscriptionsJson(backup: WebBackup): String = JsonObject(
        backup.subscriptions.associate { subscription ->
            "${subscription.mediaType}_${subscription.mediaId}" to WebWire.subscriptionJson(
                mediaId = subscription.mediaId,
                mediaType = subscription.mediaType,
                title = subscription.title,
                posterPath = subscription.posterPath,
                lastKnownSeason = subscription.lastKnownSeason,
                lastKnownEpisode = subscription.lastKnownEpisode,
                lastAnnouncedSeason = subscription.lastAnnouncedSeason,
                subscribedAt = subscription.subscribedAt,
                notifyNewSeason = subscription.notifyNewSeason,
                notifyNewEpisodes = subscription.notifyNewEpisodes,
            )
        },
    ).toString()
}
