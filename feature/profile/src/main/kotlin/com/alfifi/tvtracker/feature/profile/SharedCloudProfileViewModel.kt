package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** State of the read-only shared-cloud-profile screen (fetched behind a share token). */
data class SharedCloudProfileUiState(
    val profile: SharedCloudProfile? = null,
    val loading: Boolean = true,
    val invalid: Boolean = false,
    /**
     * The fetch failed for a reason that can heal on its own (network, server, rate limit):
     * the screen offers a retry instead of calling the link broken. Terminal failures —
     * a refused token, a missing account — stay in [invalid] and never distinguish themselves
     * in the UI, so the screen cannot be used to probe whether an account exists.
     */
    val retryable: Boolean = false,
)

/**
 * Fetches the live profile a `?cloudProfile=…&token=…` link points at, then fills its
 * shelves with display data: the document carries item keys only, so each title's name,
 * poster and year come from TMDB through the details repository — one by one, in the
 * background, each landing on screen as it arrives. A fetch that fails leaves the key
 * card standing (still openable); nothing here can fail the profile itself.
 */
@HiltViewModel
class SharedCloudProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val details: DetailsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SharedCloudProfileUiState())
    val uiState: StateFlow<SharedCloudProfileUiState> = _uiState.asStateFlow()

    // Kept inside the ViewModel only: the token that opened the link is never put in the
    // UiState, so no composable, semantics tree or saved state can leak it.
    private var lastUsername: String? = null
    private var lastToken: String? = null

    fun load(username: String, token: String) {
        lastUsername = username
        lastToken = token
        _uiState.value = SharedCloudProfileUiState()
        viewModelScope.launch {
            val result = try {
                profiles.fetchSharedCloudProfile(username, token)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.value = SharedCloudProfileUiState(loading = false, retryable = true)
                return@launch
            }
            when (result) {
                is CloudResult.Success -> {
                    _uiState.value = SharedCloudProfileUiState(
                        profile = result.value,
                        loading = false,
                    )
                    enrich(result.value)
                }
                is CloudResult.Failure -> _uiState.value = if (result.reason.isRetryable) {
                    SharedCloudProfileUiState(loading = false, retryable = true)
                } else {
                    SharedCloudProfileUiState(loading = false, invalid = true)
                }
            }
        }
    }

    /** Re-runs the last fetch with the same credentials — the remedy for a healed network. */
    fun retry() {
        val username = lastUsername ?: return
        val token = lastToken ?: return
        load(username, token)
    }

    /** Fills in title/poster/year for every shelf item, one TMDB fetch at a time. */
    private suspend fun enrich(profile: SharedCloudProfile) {
        val shelves = profile.likedItems + profile.ratedItems + profile.watchlistItems +
            profile.lists.flatMap { list ->
                list.items
            }
        val targets = shelves
            .mapNotNull { item ->
                parseListItemKey(item.key)?.workRef()?.let { work ->
                    item.key to work
                }
            }
            .distinctBy { (key, _) ->
                key
            }
            .take(MAX_ENRICHED_ITEMS)
        for ((key, work) in targets) {
            val fetched = try {
                details.refreshDetails(mediaType = work.first, mediaId = work.second)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            if (fetched != null) {
                applyEnrichment(
                    key = key,
                    title = fetched.title,
                    posterPath = fetched.posterPath,
                    year = fetched.releaseDate?.take(4)?.toIntOrNull(),
                )
            }
        }
    }

    private fun applyEnrichment(key: String, title: String, posterPath: String?, year: Int?) {
        _uiState.update { state ->
            val current = state.profile ?: return@update state
            state.copy(
                profile = current.copy(
                    likedItems = current.likedItems.enriched(key, title, posterPath, year),
                    ratedItems = current.ratedItems.enriched(key, title, posterPath, year),
                    watchlistItems = current.watchlistItems.enriched(key, title, posterPath, year),
                    lists = current.lists.map { list ->
                        list.copy(items = list.items.enriched(key, title, posterPath, year))
                    },
                ),
            )
        }
    }

    private fun List<SharedContentItem>.enriched(
        key: String,
        title: String,
        posterPath: String?,
        year: Int?,
    ): List<SharedContentItem> = map { item ->
        if (item.key == key) {
            item.copy(
                title = title.takeIf { it.isNotBlank() } ?: item.title,
                posterPath = posterPath ?: item.posterPath,
                year = year ?: item.year,
            )
        } else {
            item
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
}

private val CloudFailure.isRetryable: Boolean
    get() = this in RETRYABLE_FAILURES

private val RETRYABLE_FAILURES = setOf(
    CloudFailure.NETWORK,
    CloudFailure.SERVER,
    CloudFailure.RATE_LIMITED,
    CloudFailure.RESTORE_IN_PROGRESS,
)

private const val MAX_ENRICHED_ITEMS = 48
