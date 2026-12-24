package com.ldstudio.micarassistant.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "raw_records",
    indices = [
        Index(value = ["source", "biz_key"], unique = true),
        Index(value = ["source"]),
        Index(value = ["vid"]),
        Index(value = ["occurred_on"])
    ]
)
data class RawRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    @ColumnInfo(name = "biz_key") val bizKey: String,
    val vid: String? = null,
    @ColumnInfo(name = "occurred_on") val occurredOn: String? = null,
    @ColumnInfo(name = "raw_json") val rawJson: String,
    @ColumnInfo(name = "first_seen") val firstSeen: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey val vid: String,
    @ColumnInfo(name = "car_model") val carModel: String? = null,
    @ColumnInfo(name = "car_plate") val carPlate: String? = null,
    val vin: String? = null,
    @ColumnInfo(name = "raw_json") val rawJson: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: String,
    val value: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

data class SourceCount(
    val source: String,
    val n: Int
)
