package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.webimport.WebBackup
import com.alfifi.tvtracker.core.data.webimport.WebListRecord
import com.alfifi.tvtracker.core.data.webimport.WebPayloadSupport
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.parseListItemKey

/** How many titles of each shelf a shared profile puts on screen. */
internal const val MAX_SHARED_LIKED_ITEMS = 18
internal const val MAX_SHARED_RATED_ITEMS = 12
internal const val MAX_SHARED_WATCHLIST_ITEMS = 12

/**
 * Turns another account's decoded backup into the read-only [SharedCloudProfile] the public
 * profile screen renders. Pure mapping over the scoped document the transport returned: no
 * database, no network, and no secret ever copied into the view.
 */
internal object SharedCloudProfileMapper {

    fun map(
        backup: WebBackup,
        document: PublicProfileDocument,
        displayName: String,
        text: String?,
    ): SharedCloudProfile = backup.toSharedCloudProfile(document, displayName, text)

    /**
     * The shared document as the recipient draws it. A list token reveals that one list and
     * nothing else: counters and shelves of the wider profile stay out of the view, exactly
     * as the token scopes them.
     */
    private fun WebBackup.toSharedCloudProfile(
        document: PublicProfileDocument,
        displayName: String,
        text: String?,
    ): SharedCloudProfile {
        val personalItems = personalItems()
        val listScoped = document.listName != null || document.listId != null
        val scopedListId = document.listId?.takeIf { it.isNotBlank() }
        return SharedCloudProfile(
            displayName = displayName,
            ratedCount = if (listScoped) 0 else countRated(),
            likedCount = if (listScoped) 0 else countLiked(),
            watchlistCount = if (listScoped) 0 else watchlistMovieIds.size + watchlistSeriesIds.size,
            lists = when {
                document.noLists -> emptyList()
                listScoped ->
                    lists
                        .filter { list ->
                            if (scopedListId != null) {
                                list.sourceId == scopedListId
                            } else {
                                list.name == document.listName
                            }
                        }
                        .map { list -> toSharedCloudList(list, personalItems) }
                else -> lists.map { list -> toSharedCloudList(list, personalItems) }
            },
            listsHidden = document.noLists,
            imageUrl = sanitizedCloudAvatar(
                text?.let { payload -> WebPayloadSupport.cloudProfile(payload)?.imageUrl },
            ),
            likedItems = if (listScoped) emptyList() else personalItems.likedItems,
            ratedItems = if (listScoped) emptyList() else personalItems.ratedItems,
            watchlistItems = if (listScoped) {
                emptyList()
            } else {
                watchlistItems(personalItems.ratings, personalItems.reviews, personalItems.likedKeys)
            },
            listScoped = listScoped,
        )
    }

    /** One shared list as the recipient draws it: the owner's items with artwork and personal state. */
    private fun WebBackup.toSharedCloudList(
        list: WebListRecord,
        personalItems: PersonalItemsResult,
    ): SharedCloudList = SharedCloudList(
        name = list.name,
        itemCount = list.itemKeys.size,
        items = list.itemKeys
            .filter { key -> parseListItemKey(key) != null }
            .distinct()
            .map { key -> sharedListItem(list, key, personalItems) },
        listId = list.sourceId,
    )

    private fun WebBackup.sharedListItem(
        list: WebListRecord,
        key: String,
        personalItems: PersonalItemsResult,
    ): SharedContentItem {
        val personal = personalFor(list.sourceId, key)
        return SharedContentItem(
            key = key,
            posterPath = sanitizedShareImage(primaryImage(list.sourceId, key)),
            rating = personal?.rating ?: personalItems.ratings[key],
            review = personal?.review ?: personalItems.reviews[key],
            secondaryPosterPath = sanitizedShareImage(secondaryImage(list.sourceId, key)),
            isLiked = personal?.liked
                ?: titlePersonal[key]?.liked
                ?: globalPersonal[key]?.liked
                ?: false,
        )
    }

    /** Distinct titles with a rating in either personal store (details page or lists). */
    private fun WebBackup.countRated(): Int {
        val keys = mutableSetOf<String>()
        titlePersonal.forEach { (itemKey, personal) -> if (personal.rating != null) keys += itemKey }
        listPersonal.forEach { (key, personal) -> if (personal.rating != null) keys += key.substringAfter("|") }
        globalPersonal.forEach { (itemKey, personal) -> if (personal.rating != null) keys += itemKey }
        return keys.size
    }

    /**
     * The titles a recipient can open, gathered from all three personal stores at once:
     * liked first (best rated on top), then the rest of what carries a rating. Keys are
     * held to the item grammar here so a hand-cooked document cannot put unopenable rows
     * on the shared page; display data (title, poster, year) is the caller's enrichment,
     * not the document's — the web document stores keys, and titles live on TMDB.
     */
    private fun WebBackup.personalItems(): PersonalItemsResult {
        val ratings = mutableMapOf<String, Double>()
        val reviews = mutableMapOf<String, String>()
        val liked = mutableSetOf<String>()
        fun offer(key: String, rating: Double?, isLiked: Boolean, review: String?) {
            if (parseListItemKey(key) == null) return
            rating?.let { ratings[key] = maxOf(ratings[key] ?: it, it) }
            if (isLiked) liked += key
            if (!review.isNullOrBlank() && reviews[key].isNullOrBlank()) reviews[key] = review
        }
        titlePersonal.forEach { (key, personal) ->
            offer(key, personal.rating, personal.liked, personal.review)
        }
        globalPersonal.forEach { (key, personal) ->
            offer(key, personal.rating, personal.liked, personal.review)
        }
        listPersonal.forEach { (compound, personal) ->
            offer(compound.substringAfter("|"), personal.rating, personal.liked, personal.review)
        }
        val likedItems = liked
            .sortedByDescending { key -> ratings[key] ?: -1.0 }
            .take(MAX_SHARED_LIKED_ITEMS)
            .map { key ->
                SharedContentItem(
                    key = key,
                    rating = ratings[key],
                    review = reviews[key],
                    isLiked = true,
                )
            }
        val ratedItems = ratings.keys
            .filter { key -> key !in liked }
            .sortedByDescending { key -> ratings[key] }
            .take(MAX_SHARED_RATED_ITEMS)
            .map { key -> SharedContentItem(key = key, rating = ratings[key], review = reviews[key]) }
        return PersonalItemsResult(likedItems, ratedItems, ratings, reviews, liked)
    }

    private fun WebBackup.watchlistItems(
        ratings: Map<String, Double>,
        reviews: Map<String, String>,
        likedKeys: Set<String>,
    ): List<SharedContentItem> =
        (watchlistMovieIds.map { id -> "movie:$id" } + watchlistSeriesIds.map { id -> "tv:$id" })
            .filter { key -> parseListItemKey(key) != null }
            .take(MAX_SHARED_WATCHLIST_ITEMS)
            .map { key ->
                SharedContentItem(
                    key = key,
                    rating = ratings[key],
                    review = reviews[key],
                    isLiked = key in likedKeys,
                )
            }

    /** Distinct titles liked in either personal store. */
    private fun WebBackup.countLiked(): Int {
        val keys = mutableSetOf<String>()
        titlePersonal.forEach { (itemKey, personal) -> if (personal.liked) keys += itemKey }
        listPersonal.forEach { (key, personal) -> if (personal.liked) keys += key.substringAfter("|") }
        globalPersonal.forEach { (itemKey, personal) -> if (personal.liked) keys += itemKey }
        return keys.size
    }

    /**
     * The avatar a cloud document may show on the recipient's device, in the web's own
     * forms: a picked picture as a data URI (the same value the account tab mirrors
     * into the header store), an ImgBB-style https portrait as itself — the owner
     * published this link knowing their portrait is on it — and a TMDB path as a path.
     * Local schemes never travel: they name the owner's device, not an image.
     */
    private fun sanitizedCloudAvatar(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        return when {
            value.isEmpty() -> null
            value.startsWith("data:image/") -> value.takeIf { it.length <= MAX_CLOUD_AVATAR_CHARS }
            value.startsWith("https://") -> value
            else -> sanitizedShareImage(value)
        }
    }

    /** What the three personal stores merge into: the two shelves plus both lookup maps. */
    private data class PersonalItemsResult(
        val likedItems: List<SharedContentItem>,
        val ratedItems: List<SharedContentItem>,
        val ratings: Map<String, Double>,
        val reviews: Map<String, String>,
        val likedKeys: Set<String>,
    )

    private const val MAX_CLOUD_AVATAR_CHARS = 3_000_000
}
