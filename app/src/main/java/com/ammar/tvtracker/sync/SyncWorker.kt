package com.ammar.tvtracker.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ammar.tvtracker.core.notification.NotificationHelper
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncRepository: SyncRepository,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!syncRepository.isAuthenticated()) {
            return Result.success()
        }
        val success = syncRepository.backup()
        val username = syncRepository.getUsername() ?: ""

        if (success) {
            notificationHelper.showBackupNotification(
                title = "تم النسخ الاحتياطي",
                body = "تم حفظ بيانات ${username} في السحابة بنجاح"
            )
            return Result.success()
        } else {
            notificationHelper.showBackupNotification(
                title = "فشل النسخ الاحتياطي",
                body = "تعذر رفع البيانات إلى السحابة. سيتم إعادة المحاولة لاحقاً."
            )
            return Result.retry()
        }
    }
}
