package com.ahmadajjaka.sahheh.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.Data
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persistent, user-visible download task. WorkManager keeps the task across Activity
 * destruction and process death, while the model manager preserves the partial file.
 */
class LocalAiModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        createNotificationChannel()
        setForeground(createForegroundInfo(0L, -1L))
        return try {
            var lastProgressUpdate = 0L
            withContext(Dispatchers.IO) {
                LocalAiModelManager(applicationContext).install(
                    onProgress = { downloaded, total ->
                        if (downloaded - lastProgressUpdate >= 1024L * 1024L || (total > 0L && downloaded >= total)) {
                            lastProgressUpdate = downloaded
                            setProgressAsync(
                            Data.Builder()
                                .putLong(KEY_DOWNLOADED, downloaded)
                                .putLong(KEY_TOTAL, total)
                                .build()
                        )
                            notificationManager().notify(
                                NOTIFICATION_ID,
                                buildNotification(downloaded, total)
                            )
                        }
                    },
                    shouldStop = { isStopped }
                )
            }
            Result.success(
                Data.Builder().putBoolean(KEY_INSTALLED, true).build()
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            if (runAttemptCount < MAX_NETWORK_RETRIES) Result.retry()
            else Result.failure(errorData(error))
        } catch (error: Exception) {
            Result.failure(errorData(error))
        }
    }

    private fun errorData(error: Exception): Data =
        Data.Builder().putString(KEY_ERROR, error.message ?: "فشل تنزيل النموذج").build()

    private fun createForegroundInfo(downloaded: Long, total: Long): ForegroundInfo {
        val notification = buildNotification(downloaded, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(downloaded: Long, total: Long) =
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("صَحّح — تنزيل الذكاء الاصطناعي")
            .setContentText(
                if (total > 0L) {
                    val percent = (downloaded * 100L / total).coerceIn(0L, 100L)
                    "تم تنزيل $percent% من نموذج Qwen3"
                } else {
                    "جارٍ تنزيل نموذج Qwen3 في الخلفية"
                }
            )
            .setProgress(
                if (total > 0L) 100 else 0,
                if (total > 0L) (downloaded * 100L / total).toInt().coerceIn(0, 100) else 0,
                total <= 0L
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تنزيل نموذج الذكاء الاصطناعي",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "إظهار تقدم تنزيل نموذج صَحّح المحلي" }
            notificationManager().createNotificationChannel(channel)
        }
    }

    private fun notificationManager() =
        applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        const val UNIQUE_WORK_NAME = "sahheh_local_ai_model_download"
        const val KEY_DOWNLOADED = "downloaded_bytes"
        const val KEY_TOTAL = "total_bytes"
        const val KEY_ERROR = "download_error"
        const val KEY_INSTALLED = "model_installed"
        private const val CHANNEL_ID = "sahheh_ai_download"
        private const val NOTIFICATION_ID = 6140
        private const val MAX_NETWORK_RETRIES = 8
    }
}
