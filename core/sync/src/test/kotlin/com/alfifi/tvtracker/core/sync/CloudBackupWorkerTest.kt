@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * The worker's verdict mapping: a done-or-nothing-to-do backup finishes the work, a transient
 * failure hands it back to WorkManager's backoff, and everything else fails for good. The worker is
 * built through `TestListenableWorkerBuilder` with a factory lambda, so no Hilt runtime is involved.
 */
class CloudBackupWorkerTest {

    @Test
    fun `a successful backup finishes the work`() = runTest {
        val result = worker(FakeBackups(CloudResult.Success(BackupReceipt(fileId = "file-1", byteSize = 2, syncedAt = 3))))
            .doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
    }

    @Test
    fun `having nothing to upload finishes the work`() = runTest {
        for (reason in listOf(
            CloudFailure.NOT_AUTHENTICATED,
            CloudFailure.NOT_CONFIGURED,
            CloudFailure.EMPTY_PAYLOAD,
            CloudFailure.NEEDS_RECONNECT,
        )) {
            val result = worker(FakeBackups(CloudResult.Failure(reason))).doWork()

            assertThat(result).isEqualTo(ListenableWorker.Result.success())
        }
    }

    @Test
    fun `a transient failure asks WorkManager for a retry`() = runTest {
        val transient = listOf(
            CloudFailure.RATE_LIMITED,
            CloudFailure.NETWORK,
            CloudFailure.SERVER,
            CloudFailure.RESTORE_IN_PROGRESS,
        )
        for (reason in transient) {
            val result = worker(FakeBackups(CloudResult.Failure(reason))).doWork()

            assertThat(result).isEqualTo(ListenableWorker.Result.retry())
        }
    }

    @Test
    fun `a terminal failure fails the work`() = runTest {
        for (reason in listOf(
            CloudFailure.NOT_FOUND,
            CloudFailure.CORRUPT_PAYLOAD,
            CloudFailure.QUOTA_EXCEEDED,
            CloudFailure.ACCOUNT_MISMATCH,
        )) {
            val result = worker(FakeBackups(CloudResult.Failure(reason))).doWork()

            assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        }
    }

    @Test
    fun `the worker runs exactly one backup`() = runTest {
        val backups = FakeBackups(CloudResult.Success(BackupReceipt(fileId = "file-1", byteSize = 2, syncedAt = 3)))

        worker(backups).doWork()

        assertThat(backups.backupCalls).isEqualTo(1)
    }

    private fun worker(backups: CloudBackupRepository): CloudBackupWorker =
        TestListenableWorkerBuilder<CloudBackupWorker>(FakeContext())
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker? = CloudBackupWorker(appContext, workerParameters, backups)
            })
            .build()

    private class FakeBackups(private val result: CloudResult<BackupReceipt>) : CloudBackupRepository {

        var backupCalls: Int = 0

        override val lastBackupAt: Flow<Long?> = flowOf(null)

        override suspend fun backupNow(): CloudResult<BackupReceipt> {
            backupCalls += 1
            return result
        }

        override suspend fun restore(): CloudResult<RestoreReceipt> = error("the worker never restores")

        override suspend fun publishProfileShare(
            scope: ProfileShareScope,
            rotate: Boolean,
        ): CloudResult<String> = error("the worker never shares")

        override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
            error("the worker never shares")

        override suspend fun publishListShare(
            listName: String,
            listId: String?,
            rotate: Boolean,
        ): CloudResult<String> = error("the worker never shares")

        override suspend fun revokeListShare(
            listName: String,
            listId: String?,
        ): CloudResult<Unit> = error("the worker never shares")

        override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
            error("the worker never shares")

        override suspend fun fetchPublicDocument(
            fileId: String,
            token: String,
        ): CloudResult<PublicProfileDocument> = error("the worker never shares")
    }
}
