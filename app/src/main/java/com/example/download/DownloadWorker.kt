package com.example.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.DownloadXApp

/**
 * WorkManager worker for deferrable / retryable background downloads
 * triggered after network recovery or app relaunch reconciliation.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DownloadXApp ?: return Result.failure()
        app.container.downloadCoordinator.reconcileAndPumpQueue()
        return Result.success()
    }
}
