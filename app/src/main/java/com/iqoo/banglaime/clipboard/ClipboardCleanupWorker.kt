package com.iqoo.banglaime.clipboard

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iqoo.banglaime.prefs.KeyboardPreferences
import java.util.concurrent.TimeUnit

class ClipboardCleanupWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val prefs = KeyboardPreferences(applicationContext)
            val dao = ClipboardDatabase.getInstance(applicationContext).clipboardDao()
            val cutoffMillis = System.currentTimeMillis() - prefs.clipboardTtlMinutes.toLong() * 60_000L
            dao.deleteExpiredUnpinned(cutoffMillis)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "iqoo_bangla_ime_clipboard_cleanup"

        fun schedulePeriodicCleanup(context: Context) {
            val request = PeriodicWorkRequestBuilder<ClipboardCleanupWorker>(
                repeatInterval = 15,
                repeatIntervalTimeUnit = TimeUnit.MINUTES,
            ).build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun runImmediateCleanup(context: Context) {
            val request = OneTimeWorkRequestBuilder<ClipboardCleanupWorker>().build()
            WorkManager.getInstance(context.applicationContext).enqueue(request)
        }
    }
}
