package com.alfifi.tvtracker.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_SNOOZE_HOURS
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import com.alfifi.tvtracker.core.notifications.NotificationTray
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface NotificationsEvent {
    data class CheckFinished(val result: NotificationCheckResult) : NotificationsEvent
    data class TestFinished(val result: TestNotificationResult) : NotificationsEvent
}

@Suppress("TooManyFunctions") // one action per row/settings control keeps the screen declarative.
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val repository: NotificationRepository,
    private val details: DetailsRepository,
    private val scheduler: NotificationSchedule,
    private val tester: NotificationTestSender,
    private val tray: NotificationTray,
) : ViewModel() {

    private val filter = MutableStateFlow(NotificationFilter.ALL)
    private val reloadInbox = MutableStateFlow(0)
    private val checking = MutableStateFlow(false)
    private val sendingTest = MutableStateFlow(false)
    private var checkJob: Job? = null
    private var testJob: Job? = null

    private val _events = MutableSharedFlow<NotificationsEvent>(extraBufferCapacity = EVENT_BUFFER)
    val events: SharedFlow<NotificationsEvent> = _events.asSharedFlow()

    private data class Controls(
        val filter: NotificationFilter,
        val checking: Boolean,
        val sendingTest: Boolean,
    )

    private data class Inbox(
        val items: List<InboxNotification> = emptyList(),
        val failed: Boolean = false,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<NotificationsUiState> = combine(
        combine(filter, checking, sendingTest, ::Controls),
        reloadInbox.flatMapLatest {
            repository.observeInbox()
                .map { rows -> Inbox(items = rows) }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(Inbox(failed = true))
                }
        },
        repository.observePreferences(),
        repository.observeSubscriptions(),
    ) { controls, inbox, preferences, subscriptions ->
        NotificationsUiState(
            filter = controls.filter,
            items = inbox.items,
            preferences = preferences,
            subscriptions = subscriptions,
            checking = controls.checking,
            sendingTest = controls.sendingTest,
            failed = inbox.failed,
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = NotificationsUiState(),
    )

    fun onRetry() {
        reloadInbox.value += 1
    }

    fun onFilterSelect(value: NotificationFilter) {
        filter.value = value
    }

    fun onCheckNow() {
        if (checking.value) return
        checking.value = true
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            _events.emit(NotificationsEvent.CheckFinished(scheduler.runCheckNow()))
            checking.value = false
        }
    }

    fun onSendTest() {
        if (sendingTest.value) return
        sendingTest.value = true
        testJob?.cancel()
        testJob = viewModelScope.launch {
            _events.emit(NotificationsEvent.TestFinished(tester.send()))
            sendingTest.value = false
        }
    }

    fun onOpen(notification: InboxNotification) {
        tray.cancel(notification.id)
        if (notification.isRead) return
        viewModelScope.launch { repository.markRead(notification.id) }
    }

    fun onClearUnread() {
        viewModelScope.launch { repository.markAllRead() }
    }

    fun onClearInbox() {
        tray.cancelAll()
        viewModelScope.launch { repository.clearInbox() }
    }

    fun onDelete(id: Long) {
        tray.cancel(id)
        viewModelScope.launch { repository.delete(id) }
    }

    fun onSnooze(notification: InboxNotification) {
        tray.cancel(notification.id)
        viewModelScope.launch {
            repository.snooze(
                id = notification.id,
                until = repository.nowMillis() + DEFAULT_SNOOZE_HOURS * HOUR_MILLIS,
            )
        }
    }

    fun onAction(notification: InboxNotification, action: NotificationAction) {
        when (action) {
            NotificationAction.MARK_WATCHED -> viewModelScope.launch {
                tray.cancel(notification.id)
                val episode = notification.episode
                val mediaId = notification.mediaId
                if (notification.canMarkWatched && episode != null && mediaId != null) {
                    details.setEpisodeWatched(
                        showId = mediaId,
                        mediaType = TV,
                        seasonNumber = episode.season,
                        episodeNumber = episode.number,
                        episodeId = episode.id,
                        title = episode.title,
                        watched = true,
                        seasonTotal = episode.seasonTotal,
                    )
                    repository.markRead(notification.id)
                }
            }

            NotificationAction.SNOOZE -> onSnooze(notification)
        }
    }

    fun onEnabledChange(enabled: Boolean) = updatePreferences { it.copy(enabled = enabled) }

    fun onToggleKind(kind: NotificationKind, enabled: Boolean) = updatePreferences {
        it.copy(kinds = it.kinds + (kind to enabled))
    }

    fun onQuietToggle(enabled: Boolean) = updatePreferences {
        it.copy(quietHours = it.quietHours.copy(enabled = enabled))
    }

    fun onQuietStartHour(hour: Int) = updatePreferences {
        it.copy(quietHours = it.quietHours.copy(startMinute = hour.coerceIn(0, 23) * 60))
    }

    fun onQuietEndHour(hour: Int) = updatePreferences {
        it.copy(quietHours = it.quietHours.copy(endMinute = hour.coerceIn(0, 23) * 60))
    }

    fun onDailyLimitChange(limit: Int) = updatePreferences { it.copy(dailyLimit = limit) }

    fun onScanIntervalChange(hours: Int) = updatePreferences { it.copy(scanIntervalHours = hours) }

    private fun updatePreferences(transform: (NotificationPreferences) -> NotificationPreferences) {
        viewModelScope.launch {
            repository.updatePreferences(transform(repository.observePreferences().first()))
        }
    }

    private companion object {
        const val TV = "tv"
        const val HOUR_MILLIS = 60 * 60 * 1000L
        const val EVENT_BUFFER = 4
        const val SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
    }
}
