package com.alfifi.tvtracker.feature.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State of the public-profile screen («ملف عامّ»): someone else's profile, opened read-only
 * from the link they shared. One state for both link kinds — the frozen snapshot card a
 * `…/profile?data=` link carries, and the live cloud profile behind
 * `?cloudProfile=…&token=…` — because the screen is one surface; only [PublicProfileView]
 * differs, in its numbers and its shelves.
 *
 * The cloud credentials that opened the link are kept in the ViewModel only and never enter
 * the state, so no composable, semantics tree or saved state can leak the token. Likewise
 * [Retryable] says only that a retry may heal the failure: terminal failures (a refused
 * token, a missing account) stay in [Invalid] and never distinguish themselves in the UI,
 * so the screen cannot be used to probe whether an account exists.
 */
sealed interface PublicProfileUiState {

    /** Nothing lawful to show yet: a fetch in flight, or a load not started. */
    data object Loading : PublicProfileUiState

    /** The link is broken, revoked or refused — the honest dead end, with a way back. */
    data object Invalid : PublicProfileUiState

    /** The fetch failed for a reason that can heal on its own (network, server, rate limit). */
    data object Retryable : PublicProfileUiState

    /**
     * The profile, mapped to what the screen draws. [refreshing] is a pull-to-refresh already
     * in flight over a profile that stays on screen — the loaded rows never blank out to reload.
     */
    data class Loaded(
        val profile: PublicProfileView,
        val refreshing: Boolean = false,
        /** Set when a list was just copied into the local library (or failed to copy). */
        val importNotice: PublicProfileImportNotice? = null,
    ) : PublicProfileUiState
}

/** The outcome of copying one shared list into the local library, shown once as a snackbar. */
sealed interface PublicProfileImportNotice {

    /** The list named [listName] now lives in the recipient's own library. */
    data class Imported(val listName: String) : PublicProfileImportNotice

    /** The copy failed; the shared list itself is untouched either way. */
    data object Failed : PublicProfileImportNotice
}

/** What the frozen snapshot knows about its age; the live profile simply says it is live. */
sealed interface PublicProfileProvenance {
    /** A snapshot card, taken at [createdAtMillis] (zero for links written before snapshots were dated). */
    data class Snapshot(val createdAtMillis: Long) : PublicProfileProvenance

    /** The owner's live document, fetched behind the link's token. */
    data object Live : PublicProfileProvenance
}

/**
 * One number in the profile's stats card: a value and the caption that names it.
 * [sectionKey] names the shelf the number counts, when the profile has one — tapping the
 * stat opens that shelf on its own screen; a stat without a shelf (watched on a snapshot,
 * or lists a token hides) is inert.
 */
data class PublicProfileStat(
    @param:StringRes val labelRes: Int,
    val value: Int,
    val sectionKey: String? = null,
)

/**
 * One part of the profile below the stats card. A shelf exists only when the owner has
 * something in it — an absent shelf is no shelf at all, never an empty box — so the screen
 * reads top to bottom as identity, numbers, then whatever there is to open.
 */
sealed interface PublicProfileSection {

    /** A shelf of openable titles under one heading (the snapshot's highlights, a cloud shelf). */
    data class Titles(
        /** Stable identity within the screen; also prefixes every item key in the shared grid. */
        val key: String,
        @param:StringRes val headingRes: Int,
        val items: List<SharedContentItem>,
    ) : PublicProfileSection

    /** The badges the snapshot had unlocked, drawn as the achievements rail draws them. */
    data class Badges(val badgeIds: List<String>) : PublicProfileSection

    /** The owner's own lists, each under its name with its titles. */
    data class Lists(val lists: List<SharedCloudList>) : PublicProfileSection

    /** The link's token hides the lists: one quiet line says so instead of a void. */
    data object ListsHidden : PublicProfileSection
}

/**
 * The display form of a public profile: identity, provenance, counters and shelves, already
 * in the order the screen shows them. [levelId]/[points] are the snapshot's own subtitle
 * data (points derived from its badges at decode time); a live profile carries neither.
 */
data class PublicProfileView(
    val name: String,
    val imageUrl: String?,
    val levelId: String?,
    val points: Int,
    val provenance: PublicProfileProvenance,
    val stats: List<PublicProfileStat>,
    val sections: List<PublicProfileSection>,
    /**
     * True while the live profile's TMDB enrichment is still landing: rows whose display data
     * has not arrived yet draw a shimmer instead of an empty placeholder. Always false for a
     * snapshot, which arrives complete.
     */
    val pendingEnrichment: Boolean = false,
)

/**
 * Loads the public profile a share link points at — snapshot or live — and, for the live
 * kind, fills its shelves with display data: the document carries item keys only, so each
 * title's name, poster and year come from TMDB through the details repository — one by one,
 * in the background, each landing on screen as it arrives. A fetch that fails leaves the
 * key card standing (still openable); nothing here can fail the profile itself.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // load/refresh/retry plus link import share one screen state
class PublicProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val details: DetailsRepository,
    private val browse: BrowseRepository,
    private val resolver: ListItemResolver,
) : ViewModel() {

    /**
     * The source the current state was loaded (or is loading) from. One ViewModel instance
     * backs the overview and every section screen (the app creates it once, above the tabs),
     * and navigation re-enters a route's `LaunchedEffect` on every return — so a load for the
     * source already on screen is a no-op instead of a fresh skeleton over loaded rows.
     */
    private var activeSnapshotPayload: String? = null
    private var activeLiveLink: Pair<String, String>? = null

    private val _uiState = MutableStateFlow<PublicProfileUiState>(PublicProfileUiState.Loading)
    val uiState: StateFlow<PublicProfileUiState> = _uiState.asStateFlow()

    // Kept inside the ViewModel only: the token that opened the link is never put in the
    // UiState, so no composable, semantics tree or saved state can leak it.
    private var lastUsername: String? = null
    private var lastToken: String? = null

    private var liveJob: Job? = null

    /** Opens the frozen snapshot a `…/profile?data=` link carries. Decoding is synchronous. */
    fun loadSnapshot(payload: String) {
        if (payload == activeSnapshotPayload && _uiState.value is PublicProfileUiState.Loaded) return
        activeSnapshotPayload = payload
        activeLiveLink = null
        cancelLive()
        val share = profiles.decodeShareLink(payload)
        _uiState.value = if (share == null) {
            PublicProfileUiState.Invalid
        } else {
            PublicProfileUiState.Loaded(share.toPublicView())
        }
    }

    /** Fetches the live profile a `?cloudProfile=…&token=…` link points at. */
    fun loadLive(username: String, token: String) {
        val link = username to token
        val standing = _uiState.value
        if (link == activeLiveLink &&
            (standing is PublicProfileUiState.Loaded || standing is PublicProfileUiState.Loading)
        ) {
            return
        }
        activeLiveLink = link
        activeSnapshotPayload = null
        lastUsername = username
        lastToken = token
        cancelLive()
        _uiState.value = PublicProfileUiState.Loading
        liveJob = viewModelScope.launch {
            val result = try {
                profiles.fetchSharedCloudProfile(username, token)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.value = PublicProfileUiState.Retryable
                return@launch
            }
            when (result) {
                is CloudResult.Success -> {
                    _uiState.value = PublicProfileUiState.Loaded(
                        result.value.toPublicView(pendingEnrichment = true),
                    )
                    enrich(result.value)
                }
                is CloudResult.Failure ->
                    _uiState.value = if (result.reason.isRetryable) {
                        PublicProfileUiState.Retryable
                    } else {
                        PublicProfileUiState.Invalid
                    }
            }
        }
    }

    /**
     * Pull-to-refresh over a profile already on screen: the loaded rows stay put behind the
     * refreshing indicator, and a failed re-fetch quietly keeps them — the remedy for a stale
     * live document, never a blank screen. A snapshot has no credentials to refresh with and
     * ignores this, as does any state that is not already loaded.
     */
    fun refreshLive() {
        val current = _uiState.value as? PublicProfileUiState.Loaded
        val link = lastUsername?.let { username -> lastToken?.let { token -> username to token } }
        if (current == null || current.refreshing || link == null) return
        _uiState.value = current.copy(refreshing = true)
        cancelLive()
        liveJob = viewModelScope.launch {
            val result = try {
                profiles.fetchSharedCloudProfile(link.first, link.second)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            val fresh = (result as? CloudResult.Success)?.value
            if (fresh != null) {
                _uiState.value = PublicProfileUiState.Loaded(
                    fresh.toPublicView(pendingEnrichment = true),
                )
                enrich(fresh)
            } else {
                val standing = _uiState.value as? PublicProfileUiState.Loaded
                _uiState.value = (standing ?: current).copy(refreshing = false)
            }
        }
    }

    /** Re-runs the last live fetch with the same credentials — the remedy for a healed network. */
    fun retry() {
        val username = lastUsername ?: return
        val token = lastToken ?: return
        activeLiveLink = null
        loadLive(username, token)
    }

    /**
     * Copies the shared list named [listName] into the local library through the link it was
     * opened from. Only a live profile can import (a frozen snapshot carries no document to
     * re-fetch behind its token); the outcome lands as a one-shot notice on the loaded state.
     */
    fun importSharedList(list: SharedCloudList) {
        val standing = _uiState.value as? PublicProfileUiState.Loaded
        val link = lastUsername?.let { username -> lastToken?.let { token -> username to token } }
        val liveStanding = standing?.takeIf { it.profile.provenance is PublicProfileProvenance.Live }
        if (link == null || liveStanding == null) return
        viewModelScope.launch {
            val report = try {
                profiles.importSharedCloudList(link.first, link.second, list.name, list.listId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            val current = _uiState.value as? PublicProfileUiState.Loaded ?: return@launch
            _uiState.value = current.copy(
                importNotice = if (report != null) {
                    PublicProfileImportNotice.Imported(list.name)
                } else {
                    PublicProfileImportNotice.Failed
                },
            )
        }
    }

    /** Clears the import notice once the screen has shown it. */
    fun consumeImportNotice() {
        val standing = _uiState.value as? PublicProfileUiState.Loaded ?: return
        if (standing.importNotice != null) _uiState.value = standing.copy(importNotice = null)
    }

    private fun cancelLive() {
        liveJob?.cancel()
        liveJob = null
    }

    /**
     * Fills in the display data of every shelf item from TMDB, landing on screen chunk by chunk:
     * works first (their shared fields — IMDb, genres and, for a season or episode, the work's
     * title its subtitle carries), then each season once for its own name, poster and its
     * episodes' titles and stills, then people, then the works behind characters for their
     * context line. Fetching works and seasons once each keeps a whole series near one fetch
     * per season instead of one per item key, behind the same small cap.
     */
    private suspend fun enrich(profile: SharedCloudProfile) {
        val workTargets = enrichmentTargets(profile)
        val seasonTargets = enrichmentSeasonTargets(profile)
        val personIds = enrichmentPersonIds(profile)
        val characterWorks = enrichmentCharacterWorks(profile)
        val worksEmpty = workTargets.isEmpty() && seasonTargets.isEmpty()
        val peopleEmpty = personIds.isEmpty() && characterWorks.isEmpty()
        if (worksEmpty && peopleEmpty) {
            _uiState.value = PublicProfileUiState.Loaded(profile.toPublicView())
            return
        }
        var current = profile
        current = enrichPhase(
            targets = workTargets,
            fetch = { target -> fetchWork(target)?.let { target to it } },
            apply = { acc, pair -> acc.enriched(pair.first, pair.second) },
            current = current,
            moreComingAfter =
            seasonTargets.isNotEmpty() || personIds.isNotEmpty() || characterWorks.isNotEmpty(),
        )
        current = enrichPhase(
            targets = seasonTargets,
            fetch = { target -> fetchSeason(target)?.let { target to it } },
            apply = { acc, pair ->
                acc.enriched(pair.first, pair.second.season, pair.second.episodeRatings)
            },
            current = current,
            moreComingAfter = personIds.isNotEmpty() || characterWorks.isNotEmpty(),
        )
        current = enrichPhase(
            targets = personIds,
            fetch = { target -> fetchPerson(target)?.let { target to it } },
            apply = { acc, pair -> acc.enriched(pair.first, pair.second) },
            current = current,
            moreComingAfter = characterWorks.isNotEmpty(),
        )
        enrichPhase(
            targets = characterWorks,
            fetch = { target -> fetchCharacterWork(target)?.let { target to it } },
            apply = { acc, pair -> acc.enrichedCharacterWork(pair.first.first, pair.second) },
            current = current,
            moreComingAfter = false,
        )
    }

    /** One enrichment phase: fetch a handful at a time, apply, and publish after each chunk. */
    private suspend fun <Target, Result> enrichPhase(
        targets: List<Target>,
        fetch: suspend (Target) -> Pair<Target, Result>?,
        apply: (SharedCloudProfile, Pair<Target, Result>) -> SharedCloudProfile,
        current: SharedCloudProfile,
        moreComingAfter: Boolean,
    ): SharedCloudProfile {
        var result = current
        val chunks = targets.chunked(ENRICH_CONCURRENCY)
        chunks.forEachIndexed { index, chunk ->
            val fetched = coroutineScope {
                chunk.map { target -> async { fetch(target) } }.awaitAll()
            }
            fetched.forEach { pair -> if (pair != null) result = apply(result, pair) }
            _uiState.value = PublicProfileUiState.Loaded(
                result.toPublicView(
                    pendingEnrichment = index < chunks.lastIndex || moreComingAfter,
                ),
            )
        }
        return result
    }

    private suspend fun fetchSeason(pair: Pair<Long, Int>): SeasonEnrichment? = try {
        val season = details.season(pair.first, pair.second)
        // One season-wide lookup through the same resolver the library rows use, so a shared row
        // and a shelved row can never disagree about an episode and a long season is not fetched
        // once per episode.
        val episodeRatings =
            if (season.ratingsUnavailable) {
                emptyMap()
            } else {
                resolver.episodeRatings(pair.first, pair.second)
            }
        SeasonEnrichment(season = season, episodeRatings = episodeRatings)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    /** The work behind a character item: its key's kind when known, else TV first, then movie. */
    private suspend fun fetchCharacterWork(target: Pair<Long, Boolean>): MediaDetails? =
        if (target.second) {
            fetchWork("movie" to target.first)
        } else {
            fetchWork("tv" to target.first) ?: fetchWork("movie" to target.first)
        }

    private suspend fun fetchPerson(personId: Long): PersonSummary? = try {
        browse.personDetail(personId).person
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchWork(work: Pair<String, Long>): MediaDetails? = try {
        details.refreshDetails(mediaType = work.first, mediaId = work.second)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

/** One season's own fields plus its episodes' IMDb scores, keyed by episode number. */
private data class SeasonEnrichment(
    val season: SeasonDetails,
    val episodeRatings: Map<Int, Double>,
)

private fun SharedCloudProfile.enriched(
    work: Pair<String, Long>,
    fetched: MediaDetails,
): SharedCloudProfile = copy(
    likedItems = likedItems.enriched(work, fetched),
    ratedItems = ratedItems.enriched(work, fetched),
    watchlistItems = watchlistItems.enriched(work, fetched),
    lists = lists.map { list ->
        list.copy(items = list.items.enriched(work, fetched))
    },
)

private fun List<SharedContentItem>.enriched(
    work: Pair<String, Long>,
    fetched: MediaDetails,
): List<SharedContentItem> {
    val year = fetched.releaseDate?.take(4)?.toIntOrNull()
    return map { item -> item.enrichedByWork(work, fetched, year) }
}

/**
 * One row's fields from its work's details. A title takes the work whole; a season keeps its own
 * identity (the season phase fills it) but borrows the work's backdrop behind the row, exactly as
 * the library draws a season; an episode's backdrop is its own still, painted by the season phase.
 */
private fun SharedContentItem.enrichedByWork(
    work: Pair<String, Long>,
    fetched: MediaDetails,
    year: Int?,
): SharedContentItem {
    val ref = parseListItemKey(key)
    return when {
        ref?.workRef() != work -> this
        ref is ListItemRef.Season -> contextFilledByWork(fetched).copy(
            backdropPath = fetched.backdropPath ?: backdropPath,
        )
        ref is ListItemRef.Episode -> contextFilledByWork(fetched, includeSeriesImdb = false)
        else -> filledByWork(fetched, year)
    }
}

/** The (type, id) a work row opens on TMDB; season/episode rows open their series. */
private fun ListItemRef.workRef(): Pair<String, Long>? = when (this) {
    is ListItemRef.Movie -> "movie" to mediaId
    is ListItemRef.Series -> "tv" to mediaId
    is ListItemRef.Season -> "tv" to showId
    is ListItemRef.Episode -> "tv" to showId
    else -> null
}

/** The distinct people behind every person/character item, in shelf order. */
private fun enrichmentPersonIds(profile: SharedCloudProfile): List<Long> {
    val shelves = profile.likedItems + profile.ratedItems + profile.watchlistItems +
        profile.lists.flatMap { list -> list.items }
    return shelves
        .mapNotNull { item ->
            when (val ref = parseListItemKey(item.key)) {
                is ListItemRef.Person -> ref.personId
                is ListItemRef.Character -> ref.personId
                else -> null
            }
        }
        .distinct()
}

private fun SharedCloudProfile.enriched(
    personId: Long,
    fetched: PersonSummary,
): SharedCloudProfile = copy(
    likedItems = likedItems.enrichedPerson(personId, fetched),
    ratedItems = ratedItems.enrichedPerson(personId, fetched),
    watchlistItems = watchlistItems.enrichedPerson(personId, fetched),
    lists = lists.map { list ->
        list.copy(items = list.items.enrichedPerson(personId, fetched))
    },
)

private fun List<SharedContentItem>.enrichedPerson(
    personId: Long,
    fetched: PersonSummary,
): List<SharedContentItem> = map { item ->
    val refPersonId = when (val ref = parseListItemKey(item.key)) {
        is ListItemRef.Person -> ref.personId
        is ListItemRef.Character -> ref.personId
        else -> null
    }
    if (refPersonId == personId) {
        item.copy(
            title = fetched.name.takeIf { it.isNotBlank() } ?: item.title,
            // A list item's stored artwork (its character poster) outranks the portrait:
            // the lists draw that poster, so the shared row keeps it too.
            posterPath = item.posterPath ?: fetched.profilePath,
        )
    } else {
        item
    }
}

/** The distinct works behind every shelf and list item, in shelf order. */
private fun enrichmentTargets(profile: SharedCloudProfile): List<Pair<String, Long>> {
    val shelves = profile.likedItems + profile.ratedItems + profile.watchlistItems +
        profile.lists.flatMap { list -> list.items }
    return shelves
        .mapNotNull { item -> parseListItemKey(item.key)?.workRef() }
        .distinct()
}

/** The frozen card as the screen shows it: its counters in the account header's order. */
private fun ProfileShare.toPublicView(): PublicProfileView = PublicProfileView(
    name = name,
    imageUrl = imageUrl,
    levelId = level,
    points = points,
    provenance = PublicProfileProvenance.Snapshot(createdAtMillis),
    stats = listOf(
        PublicProfileStat(R.string.profile_stat_watched, stats.watched),
        PublicProfileStat(
            R.string.profile_stat_rated,
            stats.rated,
            SECTION_HIGHLIGHTS.takeIf { highlights.isNotEmpty() },
        ),
        PublicProfileStat(R.string.profile_stat_watchlist, stats.watchlist),
        PublicProfileStat(
            R.string.profile_stat_liked,
            stats.liked,
            SECTION_HIGHLIGHTS.takeIf { highlights.isNotEmpty() },
        ),
        PublicProfileStat(
            R.string.profile_stat_badges,
            stats.badges,
            SECTION_BADGES.takeIf { badgeIds.isNotEmpty() },
        ),
    ),
    sections = buildList {
        if (highlights.isNotEmpty()) {
            add(
                PublicProfileSection.Titles(
                    key = SECTION_HIGHLIGHTS,
                    headingRes = R.string.public_profile_highlights,
                    items = highlights,
                ),
            )
        }
        if (badgeIds.isNotEmpty()) {
            add(PublicProfileSection.Badges(badgeIds))
        }
    },
)

/** The live document as the screen shows it: one shelf per non-empty shelf of the owner. */
private fun SharedCloudProfile.toPublicView(
    pendingEnrichment: Boolean = false,
): PublicProfileView {
    val sections = LiveProfileProjection.sections(this)
    return PublicProfileView(
        name = username,
        imageUrl = imageUrl,
        levelId = null,
        points = 0,
        provenance = PublicProfileProvenance.Live,
        pendingEnrichment = pendingEnrichment,
        stats = LiveProfileProjection.stats(this, sections),
        sections = sections,
    )
}

private object LiveProfileProjection {

    fun sections(profile: SharedCloudProfile): List<PublicProfileSection> = with(profile) {
        buildList {
            if (likedItems.isNotEmpty()) {
                add(
                    PublicProfileSection.Titles(
                        key = SECTION_LIKED,
                        headingRes = R.string.profile_stat_liked,
                        items = likedItems,
                    ),
                )
            }
            if (ratedItems.isNotEmpty()) {
                add(
                    PublicProfileSection.Titles(
                        key = SECTION_RATED,
                        headingRes = R.string.profile_stat_rated,
                        items = ratedItems,
                    ),
                )
            }
            if (watchlistItems.isNotEmpty()) {
                add(
                    PublicProfileSection.Titles(
                        key = SECTION_WATCHLIST,
                        headingRes = R.string.profile_stat_watchlist,
                        items = watchlistItems,
                    ),
                )
            }
            when {
                listsHidden -> add(PublicProfileSection.ListsHidden)
                lists.isNotEmpty() -> add(PublicProfileSection.Lists(lists))
            }
        }
    }

    fun stats(
        profile: SharedCloudProfile,
        sections: List<PublicProfileSection>,
    ): List<PublicProfileStat> = with(profile) {
        fun sectionKeyIfPresent(sectionKey: String): String? =
            sectionKey.takeIf { key -> sections.any { section -> LiveProfileProjection.sectionKeyOf(section) == key } }
        buildList {
            // A list-scoped link grants one list and nothing of the wider profile: showing
            // «مقيّمة 0 / أعجبني 0 / قائمة الانتظار 0» there would state numbers the token never revealed.
            if (!listScoped) {
                add(
                    PublicProfileStat(
                        labelRes = R.string.profile_stat_rated,
                        value = ratedCount,
                        sectionKey = sectionKeyIfPresent(SECTION_RATED),
                    ),
                )
                add(
                    PublicProfileStat(
                        labelRes = R.string.profile_stat_liked,
                        value = likedCount,
                        sectionKey = sectionKeyIfPresent(SECTION_LIKED),
                    ),
                )
                add(
                    PublicProfileStat(
                        labelRes = R.string.profile_stat_watchlist,
                        value = watchlistCount,
                        sectionKey = sectionKeyIfPresent(SECTION_WATCHLIST),
                    ),
                )
            }
            if (listScoped || !listsHidden) {
                add(
                    PublicProfileStat(
                        labelRes = R.string.public_profile_lists,
                        value = lists.size,
                        sectionKey = sectionKeyIfPresent(SECTION_LISTS),
                    ),
                )
            }
        }
    }

    fun sectionKeyOf(section: PublicProfileSection): String = when (section) {
        is PublicProfileSection.Titles -> section.key
        is PublicProfileSection.Badges -> SECTION_BADGES
        is PublicProfileSection.Lists -> SECTION_LISTS
        PublicProfileSection.ListsHidden -> SECTION_LISTS
    }
}

private val CloudFailure.isRetryable: Boolean
    get() = this in RETRYABLE_FAILURES

private val RETRYABLE_FAILURES = setOf(
    CloudFailure.NETWORK,
    CloudFailure.SERVER,
    CloudFailure.RATE_LIMITED,
    CloudFailure.RESTORE_IN_PROGRESS,
)

private const val SECTION_HIGHLIGHTS = "highlights"
private const val SECTION_BADGES = "badges"
private const val SECTION_LISTS = "lists"
private const val SECTION_LIKED = "liked"
private const val SECTION_RATED = "rated"
private const val SECTION_WATCHLIST = "watchlist"

private const val ENRICH_CONCURRENCY = 6
