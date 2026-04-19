package com.andtrace.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "events",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["app_package"])
    ]
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "timestamp") val timestamp: Long,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "app_package") val appPackage: String? = null,
    @ColumnInfo(name = "app_name") val appName: String? = null,
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "confidence") val confidence: Int,
    @ColumnInfo(name = "summary") val summary: String,
    @ColumnInfo(name = "raw_payload") val rawPayload: String? = null
)

@Entity(
    tableName = "sessions",
    indices = [
        Index(value = ["start_timestamp"]),
        Index(value = ["app_package"])
    ]
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "start_timestamp") val startTimestamp: Long,
    @ColumnInfo(name = "end_timestamp") val endTimestamp: Long,
    @ColumnInfo(name = "app_package") val appPackage: String?,
    @ColumnInfo(name = "app_name") val appName: String?,
    @ColumnInfo(name = "label") val label: String
)

@Entity(
    tableName = "timeline_blocks",
    indices = [
        Index(value = ["start_timestamp"]),
        Index(value = ["date_key"])
    ]
)
data class TimelineBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "date_key") val dateKey: String, // e.g. 2026-02-02
    @ColumnInfo(name = "start_timestamp") val startTimestamp: Long,
    @ColumnInfo(name = "end_timestamp") val endTimestamp: Long,
    @ColumnInfo(name = "screen_on_duration_ms") val screenOnDurationMs: Long,
    @ColumnInfo(name = "unlock_count") val unlockCount: Int,
    @ColumnInfo(name = "top_app_package") val topAppPackage: String? = null,
    @ColumnInfo(name = "top_app_name") val topAppName: String? = null,
    @ColumnInfo(name = "notification_count") val notificationCount: Int
)

