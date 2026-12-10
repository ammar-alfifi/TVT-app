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
@Suppress("TooGenericExceptionCaught") // the watcher logs and restarts; it never takes the screen down
class BadgeWatcherViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _unlocked = MutableSharedFlow<BadgeDefinition>(extraBufferCapacity = BADGE_BUFFER)
    val unlocked: SharedFlow<BadgeDefinition> = _unlocked.asSharedFlow()

    init {
        viewModelScope.launch {
            // Bounded restarts: one transient error must not kill badge watching for the
            // process, and an unbounded retry loop must not spin on a permanent failure.
            var restarts = 0
            while (restarts < MAX_RESTARTS) {
                restarts++
                try {
                    profiles.observeBadgeStats()
                        .distinctUntilChanged()
                        .catch { throwable ->
                            if (throwable is CancellationException) throw throwable
                            Timber.w(throwable, "could not watch badge stats")
                        }
                        .collect { stats ->
                            // A healthy emission clears the lifetime restart budget, so
                            // spaced-out transient errors cannot kill watching for good.
                            restarts = 0
                            try {
                                profiles.checkBadges().forEach { badge -> _unlocked.emit(badge) }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                Timber.w(error, "badge check failed")
                            }
                        }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.w(error, "badge watcher restarting")
                }
                kotlinx.coroutines.delay(RESTART_DELAY_MILLIS)
            }
        }
    }

    private companion object {
        const val BADGE_BUFFER = 16
        const val MAX_RESTARTS = 10
        const val RESTART_DELAY_MILLIS = 5_000L
    }
}
