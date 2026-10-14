package com.alfifi.tvtracker.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * App-level notification concerns that outlive the notification screen: the unread badge on the
 * bottom bar and marking a tapped notification read (the `notif_id` of a system notification's
 * deep link, exactly like the web's `checkUrlForNotifId`).
 */
@HiltViewModel
class AppNotificationViewModel @Inject constructor(
    private val repository: NotificationRepository,
) : ViewModel() {

    val unreadCount: StateFlow<Int> = repository.observeUnreadCount()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(BADGE_TIMEOUT_MS),
            initialValue = 0,
        )

    fun markRead(id: Long) {
        viewModelScope.launch { repository.markRead(id) }
    }

    private companion object {
        const val BADGE_TIMEOUT_MS = 5_000L
    }
}
