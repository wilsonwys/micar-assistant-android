package com.ldstudio.micarassistant.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [RawRecordEntity::class, VehicleEntity::class, SyncStateEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MicarDatabase : RoomDatabase() {
    abstract fun rawRecordDao(): RawRecordDao
    abstract fun vehicleDao(): VehicleDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        fun build(context: Context): MicarDatabase =
            Room.databaseBuilder(context.applicationContext, MicarDatabase::class.java, "micar.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
