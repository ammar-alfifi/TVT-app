package com.alfifi.tvtracker.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.MAX_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.MIN_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.NotificationAction
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.alfifi.tvtracker.core.domain.model.SNOOZE_HOURS
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Notification centre state holder: the log, its tabs, the settings and the "check now" run.
 *
 * "Check now" enqueues the same worker the schedule uses (forced past the interval) and reports its
 * state, so a manual check and a scheduled one go through exactly one code path.
 */
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val repository: NotificationRepository,
    private val details: DetailsRepository,
    private val scheduler: NotificationSchedule,
    private val clock: java.time.Clock,
) : ViewModel() {

    private val filter = MutableStateFlow(NotificationFilter.ALL)
    private val checking = MutableStateFlow(false)
    private var checkJob: Job? = null

    private val _checkResults = MutableSharedFlow<Int>(extraBufferCapacity = CHECK_RESULT_BUFFER)

    /** One-shot results of a manual check (how many notifications were newly posted). */
    val checkResults: SharedFlow<Int> = _checkResults.asSharedFlow()

    val uiState: StateFlow<NotificationsUiState> = combine(
        filter,
        repository.observeHistory(),
        repository.observeUnreadCount(),
        repository.observeSettings(),
        checking,
    ) { currentFilter, history, unread, settings, isChecking ->
        NotificationsUiState(
            filter = currentFilter,
            history = history,
            unreadCount = unread,
            settings = settings,
            checking = isChecking,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
        initialValue = NotificationsUiState(),
    )

    fun onFilterSelect(value: NotificationFilter) {
        filter.value = value
    }

    /** Forces an immediate check and reports how many notifications it produced. */
    fun onCheckNow() {
        if (checking.value) return
        checking.value = true
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            _checkResults.emit(scheduler.runCheckNow())
            checking.value = false
        }
    }

    /** Opening a notification marks it read (the web does the same before navigating). */
    fun onOpen(notification: AppNotification) {
        if (notification.isRead) return
        viewModelScope.launch { repository.markRead(notification.id) }
    }

    fun onClearUnread() {
        viewModelScope.launch { repository.markAllRead() }
    }

    /**
     * One-tap row actions (MODIFICATIONS §7.4): "علّم كمشاهد" writes the title's watched flag and
     * marks the row read; "ذكّرني لاحقًا" hides it for [SNOOZE_HOURS] and it returns by itself.
     */
    fun onAction(notification: AppNotification, action: NotificationAction) {
        viewModelScope.launch {
            when (action) {
                NotificationAction.MARK_WATCHED -> {
                    val mediaId = notification.mediaId
                    val mediaType = notification.mediaType
                    if (mediaId != null && mediaType != null) {
                        details.setWatched(notification.toSummary(mediaId, mediaType), true)
                    }
                    repository.markRead(notification.id)
                }

                NotificationAction.REMIND_LATER -> repository.snooze(
                    id = notification.id,
                    until = clock.millis() + SNOOZE_HOURS * HOUR_MILLIS,
                )
            }
        }
    }

    fun onDelete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    fun onClearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun onEnableChange(enabled: Boolean) = updateSettings { it.copy(enabled = enabled) }

    fun onToggleType(type: NotificationType, enabled: Boolean) = updateSettings { settings ->
        settings.copy(types = settings.types + (type to enabled))
    }

    fun onIntervalChange(hours: Int) = updateSettings {
        it.copy(checkIntervalHours = hours.coerceIn(MIN_CHECK_INTERVAL_HOURS, MAX_CHECK_INTERVAL_HOURS))
    }

    private fun updateSettings(transform: (NotificationSettings) -> NotificationSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform(repository.observeSettings().first()))
        }
    }

    private companion object {
        const val CHECK_RESULT_BUFFER = 4
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
        const val HOUR_MILLIS = 3_600_000L
    }
}

/** Detached snapshot of the notified title, so the action can write the watched flag. */
private fun AppNotification.toSummary(mediaId: Long, mediaType: String): MediaSummary = MediaSummary(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    originalTitle = null,
    posterPath = posterPath,
    backdropPath = null,
    overview = null,
    voteAverage = null,
    releaseDate = null,
)
