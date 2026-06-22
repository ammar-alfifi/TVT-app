package com.ammar.tvtracker.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.core.database.entity.NotificationEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

enum class DateSection { TODAY, YESTERDAY, THIS_WEEK, THIS_MONTH, OLDER }

data class GroupedNotifications(
    val section: DateSection,
    val label: String,
    val items: List<NotificationEntity>,
)

@HiltViewModel
class NotifViewModel @Inject constructor(
    private val repository: NotifRepository,
) : ViewModel() {
    val notifications: StateFlow<List<NotificationEntity>> = repository.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadCount: StateFlow<Int> = repository.unreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val grouped: StateFlow<List<GroupedNotifications>> = notifications.map { list ->
        groupByDate(list)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun markAsRead(id: Long) {
        viewModelScope.launch { repository.markAsRead(id) }
    }

    fun markAllAsRead() {
        viewModelScope.launch { repository.markAllAsRead() }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    fun clearAll() {
        viewModelScope.launch { repository.clearAll() }
    }
}

private fun groupByDate(notifications: List<NotificationEntity>): List<GroupedNotifications> {
    val cal = Calendar.getInstance()
    val now = cal.timeInMillis
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val yesterdayStart = todayStart - 86400000L
    val weekStart = todayStart - 6 * 86400000L
    val monthStart = todayStart - 29 * 86400000L

    val groups = mutableMapOf<DateSection, MutableList<NotificationEntity>>()
    groups[DateSection.TODAY] = mutableListOf()
    groups[DateSection.YESTERDAY] = mutableListOf()
    groups[DateSection.THIS_WEEK] = mutableListOf()
    groups[DateSection.THIS_MONTH] = mutableListOf()
    groups[DateSection.OLDER] = mutableListOf()

    for (n in notifications) {
        val section = when {
            n.createdAt >= todayStart -> DateSection.TODAY
            n.createdAt >= yesterdayStart -> DateSection.YESTERDAY
            n.createdAt >= weekStart -> DateSection.THIS_WEEK
            n.createdAt >= monthStart -> DateSection.THIS_MONTH
            else -> DateSection.OLDER
        }
        groups[section]!!.add(n)
    }

    val labels = mapOf(
        DateSection.TODAY to "اليوم",
        DateSection.YESTERDAY to "أمس",
        DateSection.THIS_WEEK to "هذا الأسبوع",
        DateSection.THIS_MONTH to "هذا الشهر",
        DateSection.OLDER to "سابقاً",
    )

    return DateSection.entries.mapNotNull { section ->
        val items = groups[section] ?: emptyList()
        if (items.isEmpty()) null
        else GroupedNotifications(section, labels[section] ?: "", items)
    }
}
