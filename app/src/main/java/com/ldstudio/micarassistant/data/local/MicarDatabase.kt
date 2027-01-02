package com.ldstudio.micarassistant.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [RawRecordEntity::class, VehicleEntity::class, SyncStateEntity::class],
    version = 2,
    exportSchema = false
)
abstract class MicarDatabase : RoomDatabase() {
    abstract fun rawRecordDao(): RawRecordDao
    abstract fun vehicleDao(): VehicleDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        /**
         * v1 -> v2：原始记录唯一键从 (source, biz_key) 改为 (source, vid, biz_key)，
         * 让同一账号下多辆车的同名业务键（summary/catalog/月度统计等）可以各存一份；
         * 旧数据 vid 为空的行回填为出现次数最多的车辆（即旧版唯一同步过的那辆车），避免升级后不可见。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `raw_records_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `source` TEXT NOT NULL,
                        `biz_key` TEXT NOT NULL,
                        `vid` TEXT NOT NULL,
                        `occurred_on` TEXT,
                        `raw_json` TEXT NOT NULL,
                        `first_seen` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "UPDATE raw_records SET vid = IFNULL((SELECT vid FROM raw_records " +
                        "WHERE vid IS NOT NULL AND vid != '' GROUP BY vid ORDER BY COUNT(*) DESC LIMIT 1), '') " +
                        "WHERE vid IS NULL OR vid = ''"
                )
                db.execSQL(
                    "INSERT INTO raw_records_new (id, source, biz_key, vid, occurred_on, raw_json, first_seen, updated_at) " +
                        "SELECT id, source, biz_key, vid, occurred_on, raw_json, first_seen, updated_at FROM raw_records"
                )
                db.execSQL("DROP TABLE raw_records")
                db.execSQL("ALTER TABLE raw_records_new RENAME TO raw_records")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_raw_records_source_vid_biz_key` ON `raw_records` (`source`, `vid`, `biz_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_records_source` ON `raw_records` (`source`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_records_vid` ON `raw_records` (`vid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_records_occurred_on` ON `raw_records` (`occurred_on`)")
            }
        }

        fun build(context: Context): MicarDatabase =
            Room.databaseBuilder(context.applicationContext, MicarDatabase::class.java, "micar.db")
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
    }
}
