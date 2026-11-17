package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * App-scoped badge watcher.
 *
 * The web patches `localStorage.setItem` and re-checks after every relevant write; here the stats
 * snapshot is a Room flow, so collecting it *is* the "check on every write" trigger. Newly earned
 * badges are persisted by the repository and re-emitted on [unlocked] for the host to announce.
 */
@HiltViewModel
class BadgeWatcherViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _unlocked = MutableSharedFlow<BadgeDefinition>(extraBufferCapacity = BADGE_BUFFER)
    val unlocked: SharedFlow<BadgeDefinition> = _unlocked.asSharedFlow()

    init {
        viewModelScope.launch {
            profiles.observeBadgeStats()
                .distinctUntilChanged()
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Timber.w(throwable, "تعذّر مراقبة إحصاءات الشارات")
                }
                .collect { profiles.checkBadges().forEach { badge -> _unlocked.emit(badge) } }
        }
    }

    private companion object {
        const val BADGE_BUFFER = 16
    }
}
