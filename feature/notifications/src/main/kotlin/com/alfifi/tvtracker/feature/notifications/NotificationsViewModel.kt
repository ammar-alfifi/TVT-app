package com.alfifi.tvtracker.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

    private val _uiState = MutableStateFlow(NotificationsUiState())
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<NotificationsMessage>(extraBufferCapacity = 1)
    val messages: SharedFlow<NotificationsMessage> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.observePreferences(),
                repository.observeSubscriptions(),
            ) { preferences, follows -> preferences to follows.size }
                .collect { (preferences, follows) ->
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

    fun onPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(permissionGranted = granted) }
    }

    fun setEnabled(enabled: Boolean) {
        update(NotificationPreferences(enabled = enabled, deliveryTime = _uiState.value.deliveryTime))
    }

    fun setDeliveryTime(time: DeliveryTime) {
        update(NotificationPreferences(enabled = _uiState.value.enabled, deliveryTime = time))
    }

    fun sendTest() {
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = runCatching { tester.send() }.getOrNull()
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
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = runCatching { schedule.runCheckNow() }.getOrNull()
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

    private fun update(preferences: NotificationPreferences) {
        viewModelScope.launch {
            runCatching {
                repository.updatePreferences(preferences)
                schedule.sync(preferences)
            }
        }
    }
}
