package com.alfifi.tvtracker.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.TestNotificationResult
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Trakt's two controls: a master switch and a delivery time. Every change is written to the device
 * store and immediately reconciled with the scheduled work — there is no inbox to refresh.
 */
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val repository: NotificationRepository,
    private val schedule: NotificationSchedule,
    private val tester: NotificationTestSender,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        NotificationsUiState(exactAlarmsPermitted = schedule.exactAlarmsPermitted()),
    )
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<NotificationsMessage>(extraBufferCapacity = 1)
    val messages: SharedFlow<NotificationsMessage> = _messages.asSharedFlow()

    /**
     * The latest intended pair, updated synchronously by both controls: a tap that lands
     * while a write is still in flight builds on it instead of on the stale stored pair
     * (which used to resurrect `enabled=false` over the user's enable tap). Declared before
     * the collector below because init runs in textual order.
     */
    private val desired = MutableStateFlow<NotificationPreferences?>(null)
    private val writeMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * The last permission value the route actually reported, kept apart from [NotificationsUiState]
     * whose default is granted (so the banner never flashes before the first report). A first
     * report of granted therefore still counts as the false-to-true transition it is in practice:
     * permission may have been granted in system settings before this screen was ever opened.
     */
    private var lastPermissionGranted: Boolean? = null

    init {
        viewModelScope.launch {
            combine(
                repository.observePreferences(),
                repository.observeSubscriptions(),
            ) { preferences, follows -> preferences to follows.size }
                // A dead preferences stream must not strand the screen on its pre-load
                // defaults forever: settle on «loaded (defaults unreliable)» and say so.
                .catch { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _uiState.update { it.copy(loading = false) }
                    _messages.tryEmit(NotificationsMessage.PrefsFailed)
                    emit(NotificationPreferences() to 0)
                }
                .collect { (preferences, follows) ->
                    // Seed the write base from the first stored pair only: seeding from the
                    // pre-load defaults let a tap before the first emission overwrite the
                    // stored delivery time with ON_RELEASE.
                    if (desired.value == null) desired.value = preferences
                    _uiState.update {
                        it.copy(
                            loading = false,
                            enabled = preferences.enabled,
                            deliveryTime = preferences.deliveryTime,
                            follows = follows,
                        )
                    }
                }
        }
    }

    /**
     * Re-reads the exact-alarm permission. The route calls this on resume — the user may
     * have just granted it in system settings — so the reduced-precision notice tracks
     * the system instead of the value captured when this screen was created.
     */
    fun refreshExactAlarmState() {
        _uiState.update { it.copy(exactAlarmsPermitted = schedule.exactAlarmsPermitted()) }
    }

    fun onPermissionResult(granted: Boolean) {
        val wasGranted = lastPermissionGranted
        lastPermissionGranted = granted
        _uiState.update { it.copy(permissionGranted = granted) }
        if (granted && wasGranted != true) reconcileAfterPermissionGrant()
    }

    /**
     * Mirrors the one-per-process reconcile in TvTrackerApplication: re-sync the work and re-arm
     * the earliest pending delivery, so events left overdue while permission was denied fire now
     * instead of waiting for the periodic scan. Sync also runs while the master switch is off
     * (which cancels the work); only the arming is gated on it. Never crashes the screen.
     */
    private fun reconcileAfterPermissionGrant() {
        viewModelScope.launch {
            runCatchingCancellable {
                val preferences = desired.value ?: repository.observePreferences().first()
                schedule.sync(preferences)
                if (preferences.enabled) {
                    repository.pendingForDelivery()
                        .map { preferences.dueAt(it.event.occurredAt) }
                        .minOrNull()
                        ?.let(schedule::scheduleDelivery)
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (_uiState.value.loading) return
        desired.value = basePreferences().copy(enabled = enabled)
        _uiState.update { it.copy(enabled = enabled) }
        launchWrite()
    }

    fun setDeliveryTime(time: DeliveryTime) {
        if (_uiState.value.loading) return
        desired.value = basePreferences().copy(deliveryTime = time)
        _uiState.update { it.copy(deliveryTime = time) }
        launchWrite()
    }

    fun sendTest() {
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = try {
                tester.send()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            _messages.tryEmit(
                when (result) {
                    TestNotificationResult.Posted -> NotificationsMessage.TestPosted
                    TestNotificationResult.NotAllowed -> NotificationsMessage.TestDenied
                    else -> NotificationsMessage.TestFailed
                },
            )
            _uiState.update { it.copy(busy = false) }
        }
    }

    fun checkNow() {
        // The master switch gates a manual check too: while OFF (or still loading, when the
        // stored pair has not arrived yet) there is nothing to schedule. DiscoveryWorker
        // re-checks before scanning, so a queued run cannot bypass this either.
        if (_uiState.value.busy || _uiState.value.loading || !_uiState.value.enabled) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = try {
                schedule.runCheckNow()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            _messages.tryEmit(
                if (result is com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult.Success) {
                    NotificationsMessage.CheckDone
                } else {
                    NotificationsMessage.CheckFailed
                },
            )
            _uiState.update { it.copy(busy = false) }
        }
    }

    /** The latest intended pair, or the pair currently shown when no write has happened yet. */
    private fun basePreferences(): NotificationPreferences =
        desired.value ?: NotificationPreferences(
            enabled = _uiState.value.enabled,
            deliveryTime = _uiState.value.deliveryTime,
        )

    private fun launchWrite() {
        viewModelScope.launch {
            writeMutex.withLock {
                val target = desired.value ?: return@withLock
                try {
                    repository.updatePreferences(target)
                    schedule.sync(target)
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Announce and drop the optimistic pair: the stored flow re-emits and
                    // the controls snap back to what is actually saved.
                    desired.value = null
                    _messages.tryEmit(NotificationsMessage.PrefsFailed)
                }
            }
        }
    }
}
