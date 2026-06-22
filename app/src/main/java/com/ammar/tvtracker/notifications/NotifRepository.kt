package com.ammar.tvtracker.notifications

import com.ammar.tvtracker.core.database.dao.NotificationDao
import com.ammar.tvtracker.core.database.entity.NotificationEntity
import com.ammar.tvtracker.sync.SyncRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotifRepository @Inject constructor(
    private val notificationDao: NotificationDao,
    private val syncRepository: SyncRepository,
) {
    fun getAll(): Flow<List<NotificationEntity>> = notificationDao.getAll()

    fun getUnread(): Flow<List<NotificationEntity>> = notificationDao.getUnread()

    fun unreadCount(): Flow<Int> = notificationDao.unreadCount()

    suspend fun insert(notif: NotificationEntity) {
        notificationDao.insert(notif)
        syncRepository.requestBackup()
    }

    suspend fun markAsRead(id: Long) {
        notificationDao.markAsRead(id)
        syncRepository.requestBackup()
    }

    suspend fun markAllAsRead() {
        notificationDao.markAllAsRead()
        syncRepository.requestBackup()
    }

    suspend fun delete(id: Long) {
        notificationDao.deleteById(id)
        syncRepository.requestBackup()
    }

    suspend fun clearAll() {
        notificationDao.clearAll()
        syncRepository.requestBackup()
    }
}
