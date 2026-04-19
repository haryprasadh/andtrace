package com.andtrace.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvents(events: List<EventEntity>)

    @Query("SELECT * FROM events WHERE timestamp BETWEEN :start AND :end ORDER BY timestamp DESC")
    suspend fun eventsBetween(start: Long, end: Long): List<EventEntity>

    @Query("SELECT * FROM events WHERE timestamp BETWEEN :start AND :end ORDER BY timestamp DESC")
    fun eventsBetweenFlow(start: Long, end: Long): Flow<List<EventEntity>>

    @Query("DELETE FROM events WHERE timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

@Dao
interface SessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessions(sessions: List<SessionEntity>)

    @Query("SELECT * FROM sessions WHERE start_timestamp BETWEEN :start AND :end ORDER BY start_timestamp ASC")
    suspend fun sessionsBetween(start: Long, end: Long): List<SessionEntity>

    @Query("DELETE FROM sessions WHERE start_timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

@Dao
interface TimelineBlockDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlocks(blocks: List<TimelineBlockEntity>)

    @Query("SELECT * FROM timeline_blocks WHERE start_timestamp BETWEEN :start AND :end ORDER BY start_timestamp ASC")
    suspend fun blocksBetween(start: Long, end: Long): List<TimelineBlockEntity>

    @Query("DELETE FROM timeline_blocks WHERE start_timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

@Dao
interface MaintenanceDao {

    @Transaction
    suspend fun pruneAll(cutoff: Long, eventDao: EventDao, sessionDao: SessionDao, blockDao: TimelineBlockDao) {
        eventDao.deleteOlderThan(cutoff)
        sessionDao.deleteOlderThan(cutoff)
        blockDao.deleteOlderThan(cutoff)
    }
}

