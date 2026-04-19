package com.andtrace.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.andtrace.data.db.AndTraceDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Simple retention worker that deletes events older than a configurable number of days.
 * We keep the last 30 days.
 */
class RetentionWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val daysToKeep = 30
        val cutoffMillis = System.currentTimeMillis() - daysToKeep * 24L * 60L * 60L * 1000L

        val db = AndTraceDatabase.getInstance(applicationContext)
        db.eventDao().deleteOlderThan(cutoffMillis)
        db.sessionDao().deleteOlderThan(cutoffMillis)
        db.timelineBlockDao().deleteOlderThan(cutoffMillis)

        Result.success()
    }
}

