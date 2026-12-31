package com.ldstudio.micarassistant.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface RawRecordDao {
    @Query("SELECT * FROM raw_records WHERE source = :source AND biz_key = :bizKey LIMIT 1")
    suspend fun byKey(source: String, bizKey: String): RawRecordEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: RawRecordEntity): Long

    @Update
    suspend fun update(entity: RawRecordEntity)

    @Transaction
    suspend fun upsert(entity: RawRecordEntity) {
        val old = byKey(entity.source, entity.bizKey)
        if (old == null) {
            insert(entity)
        } else {
            update(
                entity.copy(
                    id = old.id,
                    firstSeen = old.firstSeen,
                    vid = entity.vid ?: old.vid,
                    occurredOn = entity.occurredOn ?: old.occurredOn
                )
            )
        }
    }

    @Query("SELECT * FROM raw_records WHERE source = :source ORDER BY occurred_on DESC, id DESC LIMIT :limit")
    suspend fun bySource(source: String, limit: Int): List<RawRecordEntity>

    @Query("SELECT * FROM raw_records WHERE source = :source AND updated_at >= :since ORDER BY occurred_on DESC, id DESC LIMIT :limit")
    suspend fun bySourceUpdatedSince(source: String, since: Long, limit: Int): List<RawRecordEntity>

    @Query("SELECT * FROM raw_records WHERE source = :source ORDER BY occurred_on DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun bySourcePage(source: String, limit: Int, offset: Int): List<RawRecordEntity>

    @Query("SELECT * FROM raw_records ORDER BY id DESC LIMIT :limit OFFSET :offset")
    suspend fun page(limit: Int, offset: Int): List<RawRecordEntity>

    @Query("SELECT COUNT(*) FROM raw_records WHERE source = :source")
    suspend fun countBySource(source: String): Int

    @Query("SELECT source, COUNT(*) AS n FROM raw_records GROUP BY source ORDER BY n DESC")
    suspend fun countsBySource(): List<SourceCount>

    @Query("SELECT COUNT(*) FROM raw_records")
    suspend fun countAll(): Int

    @Query("DELETE FROM raw_records WHERE source = :source AND biz_key = :bizKey")
    suspend fun deleteByKey(source: String, bizKey: String)

    @Query("SELECT * FROM raw_records ORDER BY id ASC")
    suspend fun all(): List<RawRecordEntity>

    @Query("DELETE FROM raw_records")
    suspend fun clear()
}

@Dao
interface VehicleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VehicleEntity)

    @Query("SELECT * FROM vehicles ORDER BY updated_at DESC")
    suspend fun all(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles ORDER BY updated_at DESC LIMIT 1")
    suspend fun first(): VehicleEntity?

    @Query("DELETE FROM vehicles")
    suspend fun clear()
}

@Dao
interface SyncStateDao {
    @Query("SELECT value FROM sync_state WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: SyncStateEntity)

    @Query("DELETE FROM sync_state WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM sync_state")
    suspend fun clear()
}
