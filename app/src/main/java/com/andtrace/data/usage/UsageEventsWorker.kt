package com.andtrace.data.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.andtrace.data.EventSource
import com.andtrace.data.EventsRepository
import com.andtrace.data.db.EventEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic worker that pulls UsageEvents from the system and converts them into
 * high-level EventEntity rows.
 */
class UsageEventsWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val repo = EventsRepository.getInstance(context)
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        val prefs = context.getSharedPreferences("usage_events_prefs", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        // On first run, go back up to 7 days to backfill, otherwise resume from lastProcessed
        val defaultStart = now - 7L * 24L * 60L * 60L * 1000L
        val start = prefs.getLong("last_processed", defaultStart)
        val end = now

        val usageEvents = usm.queryEvents(start, end)
        val events = mutableListOf<EventEntity>()

        val buffer = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(buffer)
            val mapped = mapUsageEvent(buffer, repo)
            if (mapped != null) {
                events += mapped
            }
        }

        if (events.isNotEmpty()) {
            repo.recordUsageEvents(events)
        }

        prefs.edit().putLong("last_processed", end).apply()

        Result.success()
    }

    private fun mapUsageEvent(
        e: UsageEvents.Event,
        repo: EventsRepository
    ): EventEntity? {
        val timestamp = e.timeStamp
        val packageName = e.packageName
        val appName = repo.resolveAppName(packageName)
        val source = EventSource.USAGE_STATS.name

        return when (e.eventType) {
            UsageEvents.Event.SCREEN_INTERACTIVE -> {
                EventEntity(
                    timestamp = timestamp,
                    eventType = "SCREEN_ON",
                    appPackage = null,
                    appName = null,
                    source = source,
                    confidence = 100,
                    summary = "Screen turned on",
                    rawPayload = null
                )
            }
            UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                EventEntity(
                    timestamp = timestamp,
                    eventType = "SCREEN_OFF",
                    appPackage = null,
                    appName = null,
                    source = source,
                    confidence = 100,
                    summary = "Screen turned off",
                    rawPayload = null
                )
            }
            UsageEvents.Event.KEYGUARD_HIDDEN -> {
                EventEntity(
                    timestamp = timestamp,
                    eventType = "UNLOCK",
                    appPackage = null,
                    appName = null,
                    source = source,
                    confidence = 100,
                    summary = "Unlocked phone",
                    rawPayload = null
                )
            }
            UsageEvents.Event.ACTIVITY_RESUMED -> {
                EventEntity(
                    timestamp = timestamp,
                    eventType = "APP_OPEN",
                    appPackage = packageName,
                    appName = appName,
                    source = source,
                    confidence = 90,
                    summary = "Opened ${appName ?: packageName}",
                    rawPayload = "class=${e.className}"
                )
            }
            UsageEvents.Event.ACTIVITY_PAUSED -> {
                EventEntity(
                    timestamp = timestamp,
                    eventType = "APP_PAUSE",
                    appPackage = packageName,
                    appName = appName,
                    source = source,
                    confidence = 80,
                    summary = "Paused ${appName ?: packageName}",
                    rawPayload = "class=${e.className}"
                )
            }
            else -> null
        }
    }
}

