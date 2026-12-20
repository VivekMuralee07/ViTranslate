package com.vitranslate.models

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** Downloads one model pack in the background, so it survives the app being closed. */
class ModelDownloadWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val spec = inputData.getString(KEY_ID)?.let(ModelCatalog::byId) ?: return Result.failure()
        val store = ModelStore(applicationContext)
        if (store.isInstalled(spec)) return Result.success()

        runCatching { setForeground(foregroundInfo(spec, 0f)) }
        return withContext(Dispatchers.IO) {
            try {
                var last = -1
                ModelDownloader().install(spec, store.dirFor(spec)) { fraction ->
                    val pct = (fraction * 100).toInt()
                    if (pct != last) {
                        last = pct
                        runBlocking { setProgress(workDataOf(KEY_PROGRESS to fraction)) }
                    }
                }
                store.markInstalled(spec)
                Result.success()
            } catch (e: Exception) {
                if (runAttemptCount < 3) Result.retry()
                else Result.failure(workDataOf(KEY_ERROR to (e.message ?: e.javaClass.simpleName)))
            }
        }
    }

    private fun foregroundInfo(spec: ModelSpec, fraction: Float): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Model downloads", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${spec.displayName}")
            .setProgress(100, (fraction * 100).toInt(), fraction < 0)
            .setOngoing(true)
            .build()
        val id = spec.id.hashCode()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    companion object {
        private const val CHANNEL = "downloads"
        const val KEY_ID = "id"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"

        private fun workName(spec: ModelSpec) = "model-${spec.id}"

        fun enqueue(context: Context, spec: ModelSpec) {
            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_ID to spec.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(workName(spec), ExistingWorkPolicy.KEEP, request)
        }

        fun observe(context: Context, spec: ModelSpec): Flow<WorkInfo?> =
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkFlow(workName(spec))
                .map { it.firstOrNull() }
    }
}
