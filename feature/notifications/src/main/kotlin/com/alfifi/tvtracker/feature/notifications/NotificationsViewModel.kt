package com.alfifi.tvtracker.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_SNOOZE_HOURS
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import com.alfifi.tvtracker.core.notifications.NotificationTray
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface NotificationsEvent {
    data class CheckFinished(val result: NotificationCheckResult) : NotificationsEvent
    data class TestFinished(val result: TestNotificationResult) : NotificationsEvent

    /** A row was removed optimistically; the snackbar can still undo it. */
    data class DeletePending(val id: Long) : NotificationsEvent

    /** The history was cleared optimistically; the snackbar can still undo it. */
    data object ClearPending : NotificationsEvent
}

@Suppress("TooManyFunctions") // one action per row/settings control keeps the screen declarative.
@OptIn(FlowPreview::class) // debounce is still a preview operator in kotlinx.coroutines.
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val repository: NotificationRepository,
    private val details: DetailsRepository,
    private val scheduler: NotificationSchedule,
    private val tester: NotificationTestSender,
    private val tray: NotificationTray,
) : ViewModel() {

    private val filter = MutableStateFlow(NotificationFilter.ALL)
    private val query = MutableStateFlow("")
    private val activeQuery = MutableStateFlow("")
    private val windowSize = MutableStateFlow(FEED_PAGE_SIZE)
    private val reloadInbox = MutableStateFlow(0)
    private val pendingDeletes = MutableStateFlow<Set<Long>>(emptySet())
    private val pendingClear = MutableStateFlow(false)
    private val expanding = MutableStateFlow(false)
    private val checking = MutableStateFlow(false)
    private val sendingTest = MutableStateFlow(false)
    private var checkJob: Job? = null
    private var testJob: Job? = null
    private val deleteJobs = mutableMapOf<Long, Job>()
    private var clearJob: Job? = null

    private val _events = MutableSharedFlow<NotificationsEvent>(extraBufferCapacity = EVENT_BUFFER)
    val events: SharedFlow<NotificationsEvent> = _events.asSharedFlow()

    private data class Controls(
        val filter: NotificationFilter,
        val query: String,
        val windowSize: Int,
        val checking: Boolean,
        val sendingTest: Boolean,
    )

    private data class Flags(
        val pendingDeletes: Set<Long>,
        val pendingClear: Boolean,
        val expanding: Boolean,
        val unreadCounts: NotificationUnreadCounts,
    )

    private data class Inbox(
        val items: List<InboxNotification> = emptyList(),
        val failed: Boolean = false,
    )

    /**
     * One page at a time: the window size is the repository limit, so changing a chip filters the
     * rows already in memory instead of re-querying the database.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val inbox: Flow<Inbox> = combine(activeQuery, windowSize, reloadInbox) { query, window, _ ->
        query to window
    }.flatMapLatest { (search, window) ->
        val limit = window.coerceAtMost(pageCapFor(search))
        val source = if (search.isEmpty()) {
            repository.observeInbox(now = repository.nowMillis(), limit = limit)
        } else {
            repository.searchInbox(pattern = search, now = repository.nowMillis(), limit = limit)
        }
        source
            .map { rows -> Inbox(items = rows) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(Inbox(failed = true))
            }
            .onEach { expanding.value = false }
    }

    private val unreadCounts: Flow<NotificationUnreadCounts> = repository.observeUnreadCounts(repository.nowMillis())
        .catch { error ->
            if (error is CancellationException) throw error
            emit(NotificationUnreadCounts.EMPTY)
        }

    val uiState: StateFlow<NotificationsUiState> = combine(
        combine(filter, query, windowSize, checking, sendingTest, ::Controls),
        combine(pendingDeletes, pendingClear, expanding, unreadCounts, ::Flags),
        inbox,
        repository.observePreferences(),
        repository.observeSubscriptions(),
    ) { controls, flags, page, preferences, subscriptions ->
        NotificationsUiState(
            filter = controls.filter,
            searchQuery = controls.query,
            items = page.items,
            unreadCounts = flags.unreadCounts,
            pendingDeletes = flags.pendingDeletes,
            pendingClear = flags.pendingClear,
            windowSize = controls.windowSize,
            pageCap = pageCapFor(activeQuery.value),
            expanding = flags.expanding,
            preferences = preferences,
            subscriptions = subscriptions,
            checking = controls.checking,
            sendingTest = controls.sendingTest,
            failed = page.failed,
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = NotificationsUiState(),
    )

    init {
        viewModelScope.launch {
            query
                .debounce(SEARCH_DEBOUNCE_MILLIS)
                .map { it.trim() }
                .distinctUntilChanged()
                .collect { trimmed ->
                    windowSize.value = FEED_PAGE_SIZE
                    activeQuery.value = trimmed
                }
        }
        // A chip or a search that leaves the screen half empty grows the window on its own.
        viewModelScope.launch {
            uiState.collect { state -> if (state.needsAutoExtend) extendWindow() }
        }
    }

    fun onRetry() {
        reloadInbox.value += 1
    }

    fun onFilterSelect(value: NotificationFilter) {
        filter.value = value
    }

    fun onSearchQueryChange(value: String) {
        query.value = value
    }

    fun onClearSearch() {
        query.value = ""
        activeQuery.value = ""
        windowSize.value = FEED_PAGE_SIZE
    }

    fun onLoadMore() {
        if (!uiState.value.canLoadMore) return
        extendWindow()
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
        tray.cancel(notification.androidId)
        if (notification.isRead) return
        viewModelScope.launch { repository.markRead(notification.id) }
    }

    /** Swipe start→end and the overflow menu share this symmetric toggle. */
    fun onToggleRead(notification: InboxNotification) {
        viewModelScope.launch {
            if (notification.isRead) {
                repository.markUnread(notification.id)
            } else {
                tray.cancel(notification.androidId)
                repository.markRead(notification.id)
            }
        }
    }

    fun onClearUnread() {
        viewModelScope.launch { repository.markAllRead() }
    }

    /**
     * The row disappears at once but the delete is committed only after [UNDO_WINDOW_MILLIS], so
     * the snackbar's "تراجع" can still cancel it.
     */
    fun onDelete(id: Long) {
        viewModelScope.launch { repository.get(id)?.androidId?.let(tray::cancel) }
        if (id in pendingDeletes.value) return
        pendingDeletes.value = pendingDeletes.value + id
        deleteJobs.remove(id)?.cancel()
        deleteJobs[id] = viewModelScope.launch {
            _events.emit(NotificationsEvent.DeletePending(id))
            delay(UNDO_WINDOW_MILLIS)
            repository.softDelete(id)
            pendingDeletes.value = pendingDeletes.value - id
            deleteJobs.remove(id)
        }
    }

    fun onUndoDelete(id: Long) {
        deleteJobs.remove(id)?.cancel()
        pendingDeletes.value = pendingDeletes.value - id
        viewModelScope.launch { repository.restore(id) }
    }

    /** Whole-history clear with the same deferred, undoable contract as a single row. */
    fun onClearInbox() {
        if (pendingClear.value) return
        tray.cancelAll()
        pendingClear.value = true
        clearJob?.cancel()
        clearJob = viewModelScope.launch {
            _events.emit(NotificationsEvent.ClearPending)
            delay(UNDO_WINDOW_MILLIS)
            repository.softDeleteAll()
            pendingClear.value = false
            clearJob = null
        }
    }

    fun onUndoClear() {
        clearJob?.cancel()
        clearJob = null
        pendingClear.value = false
        viewModelScope.launch { repository.restoreAll() }
    }

    fun onSnooze(notification: InboxNotification) {
        tray.cancel(notification.androidId)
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
                tray.cancel(notification.androidId)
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
                    repository.reconcile()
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

    fun onQuietStartMinute(minuteOfDay: Int) = updatePreferences {
        it.copy(quietHours = it.quietHours.copy(startMinute = minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)))
    }

    fun onQuietEndMinute(minuteOfDay: Int) = updatePreferences {
        it.copy(quietHours = it.quietHours.copy(endMinute = minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)))
    }

    fun onDailyLimitChange(limit: Int) = updatePreferences { it.copy(dailyLimit = limit) }

    fun onScanIntervalChange(hours: Int) = updatePreferences { it.copy(scanIntervalHours = hours) }

    /** Silencing keeps the subscription (and its history); the row survives an app restart. */
    fun onSubscriptionMute(subscription: FollowedTitle, muted: Boolean) {
        viewModelScope.launch {
            repository.setSubscriptionEnabled(
                mediaId = subscription.mediaId,
                mediaType = subscription.mediaType,
                enabled = !muted,
            )
        }
    }

    fun onUnfollow(subscription: FollowedTitle) {
        viewModelScope.launch {
            repository.unfollow(subscription.mediaId, subscription.mediaType)
        }
    }

    /** Undo of [onUnfollow]: re-inserts the same title from the row the user just removed. */
    fun onRestoreSubscription(subscription: FollowedTitle) {
        viewModelScope.launch {
            repository.setSubscribed(subscription.toMediaSummary(), subscribed = true)
        }
    }

    private fun extendWindow() {
        val cap = pageCapFor(activeQuery.value)
        if (windowSize.value >= cap) return
        expanding.value = true
        windowSize.value = (windowSize.value + FEED_PAGE_SIZE).coerceAtMost(cap)
    }

    private fun pageCapFor(@Suppress("UNUSED_PARAMETER") search: String): Int = Int.MAX_VALUE

    private fun updatePreferences(transform: (NotificationPreferences) -> NotificationPreferences) {
        viewModelScope.launch {
            repository.updatePreferences(transform(repository.observePreferences().first()))
        }
    }

    private fun FollowedTitle.toMediaSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = null,
        overview = null,
        releaseDate = null,
    )

    private companion object {
        const val TV = "tv"
        const val HOUR_MILLIS = 60 * 60 * 1000L
        const val LAST_MINUTE_OF_DAY = 24 * 60 - 1
        const val EVENT_BUFFER = 8
    }
}
