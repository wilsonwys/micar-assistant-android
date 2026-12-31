package com.ldstudio.micarassistant.data.repo

import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.num
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import com.ldstudio.micarassistant.data.local.MicarDatabase
import com.ldstudio.micarassistant.data.local.RawRecordEntity
import com.ldstudio.micarassistant.data.local.SourceCount
import com.ldstudio.micarassistant.data.local.VehicleEntity
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.settings.BackupSanitizer
import com.ldstudio.micarassistant.data.sync.SyncEngine
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.ChargingData
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.domain.DataPageSummary
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.EfficiencyData
import com.ldstudio.micarassistant.domain.ExtremesCalculator
import com.ldstudio.micarassistant.domain.ImportResult
import com.ldstudio.micarassistant.domain.MileageCalculator
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.domain.CoordTransform
import com.ldstudio.micarassistant.domain.ParkingPosition
import com.ldstudio.micarassistant.domain.RecentEnergyCalculator
import com.ldstudio.micarassistant.domain.StatusCalculator
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TripDetail
import com.ldstudio.micarassistant.domain.TripDetailData
import com.ldstudio.micarassistant.domain.TripSummary
import com.ldstudio.micarassistant.domain.TripsData
import com.ldstudio.micarassistant.domain.VehicleInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

class DataRepository(
    private val db: MicarDatabase,
    private val client: XiaomiClient,
    private val syncEngine: SyncEngine
) {
    private val rawDao = db.rawRecordDao()
    private val vehicleDao = db.vehicleDao()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun parseObj(raw: String): JsonObject? =
        runCatching { client.parseElement(raw) as? JsonObject }.getOrNull()

    suspend fun sourceCounts(): List<SourceCount> = rawDao.countsBySource()
    suspend fun countAll(): Int = rawDao.countAll()

    suspend fun loadVehicle(): VehicleInfo? {
        val v = vehicleDao.first() ?: return null
        val raw = parseObj(v.rawJson)
        return VehicleInfo(
            vid = v.vid,
            carName = raw?.str("carName") ?: v.carModel ?: "",
            carModel = v.carModel ?: "",
            carPlate = v.carPlate ?: "",
            vin = v.vin ?: "",
            rawJson = v.rawJson
        )
    }

    suspend fun loadStatusRaw(): JsonObject? =
        rawDao.bySource(Sources.STATUS, 1).firstOrNull()?.let { parseObj(it.rawJson) }

    suspend fun loadStatus(): StatusInfo {
        val obj = loadStatusRaw() ?: return StatusInfo()
        return StatusCalculator.parse(obj)
    }

    suspend fun loadMonths(limit: Int = 60): List<MonthStats> {
        return rawDao.bySource(Sources.MONTH_STATS, limit).mapNotNull { row ->
            val obj = parseObj(row.rawJson) ?: return@mapNotNull null
            val parsed = DataParsers.parseMonthStats(obj)
            if (parsed.month.isBlank()) parsed.copy(month = row.bizKey) else parsed
        }.sortedBy { it.month }.distinctBy { it.month }
    }

    suspend fun loadCharges(limit: Int = 400): List<ChargeRecord> {
        return rawDao.bySource(Sources.CHARGE_RECORD, limit).mapNotNull { row ->
            val obj = parseObj(row.rawJson) ?: return@mapNotNull null
            DataParsers.parseChargeRecord(obj, row.occurredOn)
        }.sortedByDescending { it.startTime ?: 0L }
            .distinctBy { if (it.chargeId.isNotBlank()) it.chargeId else "${it.startTime}_${it.energy}" }
    }

    suspend fun loadTripSummaries(limit: Int = 60): List<TripSummary> {
        val out = mutableListOf<TripSummary>()
        for (row in rawDao.bySource(Sources.TRIP_LIST, limit)) {
            val obj = parseObj(row.rawJson) ?: continue
            val dayStr = obj.str("dayStr") ?: row.bizKey
            for (e in obj.arr("carTripList")) {
                val t = e as? JsonObject ?: continue
                out.add(DataParsers.parseTripSummary(t, dayStr))
            }
        }
        return out.sortedByDescending { it.tripStartTime ?: 0L }
    }

    suspend fun loadDetails(limit: Int = 2000): List<TripDetail> {
        return sortTripDetails(rawDao.bySource(Sources.TRIP_DETAIL, limit).mapNotNull { row ->
            val obj = parseObj(row.rawJson) ?: return@mapNotNull null
            val parsed = DataParsers.parseTripDetail(obj)
            if (parsed.tripId.isBlank()) parsed.copy(tripId = row.bizKey) else parsed
        })
    }

    private suspend fun loadSlimTracks(limit: Int = 2000): Map<String, List<TrackPoint>> {
        val map = LinkedHashMap<String, List<TrackPoint>>()
        for (row in rawDao.bySource(Sources.TRIP_TRACK, limit)) {
            val obj = parseObj(row.rawJson) ?: continue
            val tripId = obj.str("tripId") ?: row.bizKey
            val pts = DataParsers.parseTrackPoints(obj)
            map[tripId] = DataParsers.slimTrack(pts)
        }
        return map
    }

    suspend fun loadDashboard(): DashboardData {
        val vehicle = loadVehicle()
        val status = loadStatus()
        val months = loadMonths(60)
        val charges = loadCharges(400)
        val trips = loadTripSummaries(60)
        val cursor = syncEngine.loadCursor()
        val counts = sourceCounts().map { it.source to it.n }

        val dataPageRow = rawDao.bySource(Sources.DATA_PAGE, 1).firstOrNull()
        val dp = dataPageRow?.let { parseObj(it.rawJson) }
        val stat = dp?.obj("stat")
        val energy = dp?.obj("energyStat")
        val noa = dp?.obj("noaStat")
        val summary = DataPageSummary(
            totalMileage = stat?.num("totalMileage"),
            carBindDays = stat?.num("carBindDays"),
            avgEnergyConsumption = energy?.num("avyEnergyConsumption") ?: energy?.num("avgEnergyConsumption"),
            bestEnergyConsumption = energy?.num("bestEnergyConsumption"),
            energyTitle = energy?.str("title") ?: "",
            energyRank = energy?.str("rank") ?: "",
            adMileagePercent = noa?.str("adMileagePercent") ?: "",
            adMileage = noa?.num("adMileage")
        )
        val parkingRow = rawDao.bySource(Sources.PARKING, 1).firstOrNull()
        val parking = parkingRow?.let { parseObj(it.rawJson)?.str("parkingSpotNumber") } ?: ""
        // 停车位置使用 refreshResults 的实时位置（iid 13.1.8/13.1.9/13.1.10），不再依赖行程结束位置
        val parkingPosition = parkingPositionOf(status)
        val latestDetail = trips.firstOrNull()?.tripId?.takeIf { it.isNotBlank() }
            ?.let { rawDao.byKey(Sources.TRIP_DETAIL, it) }
            ?.let { parseObj(it.rawJson) }
            ?.let { DataParsers.parseTripDetail(it) }
        val lastTripScore = latestDetail?.drivingPerformance
            ?.mapNotNull { it.score.toDoubleOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.average()
        val totalMileage = status.totalMileage ?: summary.totalMileage
        val mileage = MileageCalculator.compute(months, totalMileage)
        // 近 30 天能耗：只读取窗口内行程的详情，避免每次刷新都解析全部历史详情
        val now = System.currentTimeMillis()
        val recentTripDetails = trips
            .filter { (it.tripStartTime ?: 0L) >= now - 30L * 86_400_000L }
            .mapNotNull { s ->
                rawDao.byKey(Sources.TRIP_DETAIL, s.tripId)
                    ?.let { row -> parseObj(row.rawJson) }
                    ?.let { DataParsers.parseTripDetail(it) }
            }
        val recentEnergy = RecentEnergyCalculator.compute(
            details = recentTripDetails,
            nowMs = now,
            overallAvg = summary.avgEnergyConsumption
        )

        return DashboardData(
            vehicle = vehicle,
            status = status,
            summary = summary,
            months = months,
            charges = charges,
            trips = trips,
            parking = parking,
            parkingPosition = parkingPosition,
            lastTripScore = lastTripScore,
            recentEnergy = recentEnergy,
            mileage = mileage,
            counts = counts,
            cursor = cursor
        )
    }

    /** 实时位置转停车位置：坐标为 GCJ-02，时间取 GPS iid 自身的时间戳；无有效定位时返回 null（不回退行程终点） */
    fun parkingPositionOf(status: StatusInfo): ParkingPosition? {
        val lat = status.vehicleLat ?: return null
        val lng = status.vehicleLng ?: return null
        return ParkingPosition(lat = lat, lng = lng, address = "", time = status.gpsTime)
    }

    suspend fun loadTripsData(): TripsData {
        val details = loadDetails(2000)
        val tracks = loadSlimTracks(2000)
        return TripsData(details = details, tracks = tracks)
    }

    suspend fun loadTripDetail(tripId: String): TripDetailData {
        val detailRow = rawDao.byKey(Sources.TRIP_DETAIL, tripId)
        val detailObj = detailRow?.let { parseObj(it.rawJson) }
        // 排查 NOA 里程恒为 0：记录当前行程详情实际返回的字段名与 NOA 相关原始值（脱敏后进入调试信息）
        if (detailObj != null) {
            val noaKeys = detailObj.keys.filter {
                it.contains("noa", ignoreCase = true) ||
                    it.contains("pilot", ignoreCase = true) ||
                    it.contains("adMileage", ignoreCase = true)
            }
            Diag.log(
                "TRIP",
                "detail noa=[${noaKeys.joinToString(",") { "$it=${detailObj.str(it)}" }}] " +
                    "keys=[${detailObj.keys.joinToString(",")}]"
            )
        }
        val detail = detailObj?.let { o ->
            val d = DataParsers.parseTripDetail(o)
            if (d.tripId.isBlank()) d.copy(tripId = tripId) else d
        }
        val trackRow = rawDao.byKey(Sources.TRIP_TRACK, tripId)
        val pts = trackRow?.let { parseObj(it.rawJson)?.let { o -> DataParsers.parseTrackPoints(o) } } ?: emptyList()
        return TripDetailData(detail = detail, fullTrack = pts)
    }

    suspend fun loadCharging(): ChargingData = ChargingData(records = loadCharges(400))

    suspend fun loadEfficiency(): EfficiencyData {
        val months = loadMonths(60)
        val details = loadDetails(2000)
        return EfficiencyData(months = months, extremes = ExtremesCalculator.compute(details))
    }

    suspend fun rawRecords(source: String, limit: Int, offset: Int): List<RawRecordEntity> {
        return if (source.isBlank()) rawDao.page(limit, offset) else rawDao.bySourcePage(source, limit, offset)
    }

    suspend fun countBySource(source: String): Int =
        if (source.isBlank()) rawDao.countAll() else rawDao.countBySource(source)

    suspend fun exportJson(settings: JsonObject? = null): String {
        val rows = rawDao.all()
        val root = buildJsonObject {
            put("exportedAt", Instant.now().toString())
            put("app", "米车助手 Android")
            put("records", buildJsonArray {
                for (r in rows) {
                    add(buildJsonObject {
                        put("source", r.source)
                        put("biz_key", r.bizKey)
                        put("vid", r.vid)
                        put("occurred_on", r.occurredOn)
                        put("raw_json", r.rawJson)
                        put("first_seen", Instant.ofEpochMilli(r.firstSeen).toString())
                        put("updated_at", Instant.ofEpochMilli(r.updatedAt).toString())
                    })
                }
            })
            if (settings != null) put("settings", settings)
        }
        return root.toString()
    }

    suspend fun importJson(text: String): ImportResult {
        val root = runCatching { client.parseElement(text) }.getOrNull()
            ?: return ImportResult(message = "文件不是有效的 JSON")
        if (root is JsonObject && BackupSanitizer.isSanitized(root)) {
            return ImportResult(message = "这是脱敏分析备份，不能导入恢复，请使用未脱敏的完整备份")
        }
        val records: List<JsonElement> = when (root) {
            is JsonObject -> root.arr("records")
            is JsonArray -> root.toList()
            else -> emptyList()
        }
        val hasSettings = root is JsonObject && root["settings"] is JsonObject
        if (records.isEmpty() && !hasSettings) return ImportResult(message = "未找到 records 记录数组")
        var imported = 0
        var failed = 0
        val now = System.currentTimeMillis()
        for (e in records) {
            val o = e as? JsonObject
            if (o == null) {
                failed++
                continue
            }
            val source = o.str("source")
            val bizKey = o.str("biz_key") ?: o.str("bizKey")
            val rawEl = o["raw_json"] ?: o["rawJson"]
            val rawStr = when (rawEl) {
                null -> null
                is JsonPrimitive -> rawEl.content
                else -> rawEl.toString()
            }
            if (source.isNullOrBlank() || bizKey.isNullOrBlank() || rawStr.isNullOrBlank()) {
                failed++
                continue
            }
            val occurred = o.str("occurred_on") ?: o.str("occurredOn")
            rawDao.upsert(
                RawRecordEntity(
                    source = source,
                    bizKey = bizKey,
                    vid = o.str("vid"),
                    occurredOn = occurred,
                    rawJson = rawStr,
                    firstSeen = now,
                    updatedAt = now
                )
            )
            imported++
        }
        // 从导入的车辆列表重建 vehicles 快照
        runCatching {
            for (row in rawDao.bySource(Sources.CARS, 100)) {
                val o = parseObj(row.rawJson) ?: continue
                val vid = client.decodeVid(o)
                if (vid.isBlank()) continue
                vehicleDao.upsert(
                    VehicleEntity(
                        vid = vid,
                        carModel = o.str("carModel") ?: "",
                        carPlate = o.str("carPlate") ?: "",
                        vin = o.str("vin") ?: "",
                        rawJson = row.rawJson,
                        updatedAt = now
                    )
                )
            }
        }
        return ImportResult(
            total = records.size,
            imported = imported,
            failed = failed,
            message = "导入 $imported 条" + if (failed > 0) "，跳过 $failed 条" else ""
        )
    }

    suspend fun clearData() {
        rawDao.clear()
        vehicleDao.clear()
        db.syncStateDao().clear()
    }
}

/** 行程详情按出发时间倒序（缺开始时间时回退结束时间，仍缺失排最后）；同刻按结束时间、tripId 稳定排序并去重 */
internal fun sortTripDetails(list: List<TripDetail>): List<TripDetail> =
    list.sortedWith(
        compareByDescending<TripDetail> { it.startTime ?: it.endTime ?: Long.MIN_VALUE }
            .thenByDescending { it.endTime ?: Long.MIN_VALUE }
            .thenByDescending { it.tripId }
    ).distinctBy { it.tripId }
