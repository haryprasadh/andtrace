package com.andtrace.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import com.andtrace.data.db.AndTraceDatabase
import com.andtrace.data.db.EventEntity
import com.andtrace.data.db.TimelineBlockEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class EventSource {
    USAGE_STATS,
    NOTIFICATIONS,
    ACCESSIBILITY
}

/**
 * Central place that collectors use to write events, and the UI uses to read
 * pre-grouped timeline blocks and detailed events.
 */
class EventsRepository private constructor(
    private val appContext: Context
) {

    private val db = AndTraceDatabase.getInstance(appContext)
    private val eventDao = db.eventDao()
    private val blockDao = db.timelineBlockDao()
    private val packageManager: PackageManager = appContext.packageManager
    private val zoneId: ZoneId = ZoneId.systemDefault()

    suspend fun recordUsageEvents(events: List<EventEntity>) = withContext(Dispatchers.IO) {
        if (events.isNotEmpty()) {
            eventDao.insertEvents(events)
        }
    }

    suspend fun recordNotificationEvent(event: EventEntity) = withContext(Dispatchers.IO) {
        eventDao.insertEvents(listOf(event))
    }

    suspend fun recordAccessibilityEvent(event: EventEntity) = withContext(Dispatchers.IO) {
        eventDao.insertEvents(listOf(event))
    }

    /**
     * Build / refresh timeline blocks for the given day.
     * For now we derive blocks purely from events table.
     */
    suspend fun buildBlocksForDate(date: LocalDate) = withContext(Dispatchers.IO) {
        val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val events = eventDao.eventsBetween(start, end)
        if (events.isEmpty()) return@withContext

        val eightHoursMillis = 8L * 60L * 60L * 1000L
        val blocks = mutableListOf<TimelineBlockEntity>()
        var blockStart = start
        while (blockStart < end) {
            val blockEnd = minOf(blockStart + eightHoursMillis, end)
            val inBlock = events.filter { it.timestamp in blockStart until blockEnd }
            if (inBlock.isNotEmpty()) {
                val screenOnDuration = 0L // can be derived later when we add SCREEN_ON events
                val unlockCount = inBlock.count { it.eventType == "UNLOCK" }
                val notificationCount = inBlock.count { it.eventType.startsWith("NOTIFICATION_") }
                val topApp = inBlock
                    .mapNotNull { it.appPackage to (it.appName ?: it.appPackage) }
                    .groupingBy { it.first }
                    .eachCount()
                    .maxByOrNull { it.value }

                blocks += TimelineBlockEntity(
                    dateKey = date.toString(),
                    startTimestamp = blockStart,
                    endTimestamp = blockEnd,
                    screenOnDurationMs = screenOnDuration,
                    unlockCount = unlockCount,
                    topAppPackage = topApp?.key,
                    topAppName = topApp?.let { resolveAppName(it.key) },
                    notificationCount = notificationCount
                )
            }
            blockStart = blockEnd
        }

        if (blocks.isNotEmpty()) {
            blockDao.upsertBlocks(blocks)
        }
    }

    suspend fun getBlocksForDate(date: LocalDate): List<TimelineBlockEntity> =
        withContext(Dispatchers.IO) {
            val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            blockDao.blocksBetween(start, end)
        }

    suspend fun getEventsForDate(date: LocalDate): List<EventEntity> =
        withContext(Dispatchers.IO) {
            val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            eventDao.eventsBetween(start, end)
        }

    fun getEventsForDateFlow(date: LocalDate): Flow<List<EventEntity>> {
        val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return eventDao.eventsBetweenFlow(start, end)
    }

    suspend fun getEventsBetween(start: Long, end: Long): List<EventEntity> =
        withContext(Dispatchers.IO) {
            eventDao.eventsBetween(start, end)
        }

    fun resolveAppName(packageName: String?): String? {
        if (packageName.isNullOrEmpty()) return null
        return try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(packageName, 0)
            ).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: EventsRepository? = null

        fun getInstance(context: Context): EventsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: EventsRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}

