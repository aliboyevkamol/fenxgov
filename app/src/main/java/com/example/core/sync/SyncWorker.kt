package com.example.core.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.PulDaftarApplication
import com.example.core.domain.RepoResult
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.TimeUnit

/**
 * Durable offline-first background sync worker.
 * - Requires active network connectivity.
 * - Uses exponential backoff on transient failures.
 * - Safely skips upload if the user is in offline-only mode (no server JWT).
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PulDaftarApplication ?: return Result.failure()
        val repo = app.container.repository
        val prefs = app.container.sessionPreferences.prefs.firstOrNull() ?: return Result.success()

        // Recover any operations left in PROCESSING after a crash or process kill.
        repo.resetStuckSyncOperations()

        if (!prefs.isServerAuthenticated || prefs.sessionToken.isNullOrBlank()) {
            return Result.success()
        }

        val outcome = repo.attemptServerSync(
            baseUrl = prefs.backendBaseUrl,
            bearerToken = prefs.sessionToken,
            activeBusinessId = prefs.activeBusinessId,
            isServerAuthenticated = prefs.isServerAuthenticated
        )
        return when (outcome) {
            is RepoResult.Ok -> Result.success()
            is RepoResult.Err -> {
                if (runAttemptCount < 5 && outcome.message.contains("aloqa", ignoreCase = true)) {
                    Result.retry()
                } else {
                    Result.success()
                }
            }
        }
    }
}

object SyncScheduler {
    private const val PERIODIC_WORK_NAME = "puldaftar_periodic_sync"
    private const val IMMEDIATE_WORK_NAME = "puldaftar_immediate_sync"

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedulePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            req
        )
    }

    fun enqueueNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            req
        )
    }

    fun cancelAll(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }
}
