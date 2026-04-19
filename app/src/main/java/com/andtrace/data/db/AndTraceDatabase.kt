package com.andtrace.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        EventEntity::class,
        SessionEntity::class,
        TimelineBlockEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AndTraceDatabase : RoomDatabase() {

    abstract fun eventDao(): EventDao
    abstract fun sessionDao(): SessionDao
    abstract fun timelineBlockDao(): TimelineBlockDao

    companion object {
        @Volatile
        private var INSTANCE: AndTraceDatabase? = null

        fun getInstance(context: Context): AndTraceDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AndTraceDatabase::class.java,
                    "andtrace.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

