package com.example.offlineobjectdetection.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [ScanHistoryEntity::class], version = 1, exportSchema = false)
@TypeConverters(ScanHistoryConverters::class)
abstract class ScanHistoryDatabase : RoomDatabase() {

    abstract fun scanHistoryDao(): ScanHistoryDao

    companion object {
        private const val NAME = "scan_history.db"

        @Volatile
        private var instance: ScanHistoryDatabase? = null

        /** One database instance per process. */
        fun getInstance(context: Context): ScanHistoryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ScanHistoryDatabase::class.java,
                    NAME,
                ).build().also { instance = it }
            }
    }
}
